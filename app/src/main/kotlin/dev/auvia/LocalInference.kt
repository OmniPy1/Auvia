package dev.auvia

import android.app.Service
import android.content.*
import android.os.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private const val START = 1
private const val CANCEL = 2
private const val TOKEN = 3
private const val DONE = 4

internal class LocalRunner(private val reply: Messenger) {
    val cancelled = AtomicBoolean()
    private var pending = byteArrayOf()
    fun running() = !cancelled.get()
    fun piece(bytes: ByteArray): Boolean = runCatching {
        // Byte-level tokenizers can split a UTF-8 code point across several tokens.
        pending += bytes
        if (pending.size > 32768) return@runCatching false
        val text = pending.decodeToString()
        if (!text.endsWith('\uFFFD') || pending.size > 8192) {
            reply.send(Message.obtain(null, TOKEN).apply { data = Bundle().apply { putString("delta", text) } })
            pending = byteArrayOf()
        }
        running()
    }.getOrDefault(false)
    external fun generate(fd: Int, prompt: ByteArray, limit: Int, threads: Int): Int
}

// No storage, Internet or app identity. Only the supplied read-only FD is needed.
class LocalInferenceService : Service() {
    private val executor = Executors.newSingleThreadExecutor()
    private var active: LocalRunner? = null
    private val inbox = Messenger(Handler(Looper.getMainLooper()) { msg ->
        when (msg.what) {
            CANCEL -> active?.cancelled?.set(true)
            START -> {
                @Suppress("DEPRECATION")
                val file = msg.data.getParcelable<ParcelFileDescriptor>("file") ?: return@Handler true
                val reply = msg.replyTo
                val prompt = msg.data.getString("text").orEmpty()
                val limit = msg.arg1
                val threads = msg.arg2.coerceIn(1, 8)
                active?.cancelled?.set(true)
                val runner = LocalRunner(reply)
                active = runner
                executor.execute {
                    val code = file.use {
                        runCatching {
                            System.loadLibrary("auvia_local")
                            runner.generate(it.fd, prompt.toByteArray(), limit, threads)
                        }.getOrDefault(-1)
                    }
                    runCatching { reply.send(Message.obtain(null, DONE, code, 0)) }
                }
            }
        }
        true
    })
    override fun onBind(intent: Intent) = inbox.binder
    override fun onDestroy() {
        active?.cancelled?.set(true)
        executor.shutdown()
        super.onDestroy()
    }
}

internal class LocalFailure(val reason: String) : Exception(reason)

internal suspend fun runGguf(context: Context, file: File, prompt: String, limit: Int = 512, threads: Int = 3,
                             append: suspend (String) -> Unit = {}) {
    require(limit in 0..512 && threads in 1..8 && prompt.length <= 12000 && file.isFile)
    val app = context.applicationContext
    val stream = callbackFlow<String> {
        val closed = AtomicBoolean()
        var remote: Messenger? = null
        fun failed() = close(LocalFailure("Cannot run this model. Try a smaller, supported text GGUF and close other apps."))
        val listener = Messenger(Handler(Looper.getMainLooper()) { msg ->
            when (msg.what) {
                TOKEN -> if (trySend(msg.data.getString("delta").orEmpty()).isFailure) failed()
                DONE -> when (msg.arg1) {
                    0 -> close()
                    1 -> { trySend("\n\n[Stopped at the local token limit]"); close() }
                    -2 -> close(LocalFailure("The chat is too long for this model. Shorten it or turn off history."))
                    -3 -> close(LocalFailure("This chat template is unsupported. Choose another instruct model."))
                    else -> failed()
                }
            }
            true
        })
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                if (closed.get()) return
                try {
                    val server = Messenger(binder)
                    remote = server
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                        server.send(Message.obtain(null, START, limit, threads.coerceIn(1, 8)).apply {
                            replyTo = listener
                            data = Bundle().apply { putParcelable("file", fd); putString("text", prompt) }
                        })
                    }
                } catch (_: Exception) { failed() }
            }
            override fun onServiceDisconnected(name: ComponentName) { failed() }
            override fun onBindingDied(name: ComponentName) { failed() }
            override fun onNullBinding(name: ComponentName) { failed() }
        }
        val bound = app.bindService(Intent(app, LocalInferenceService::class.java), connection, Context.BIND_AUTO_CREATE)
        if (!bound) failed()
        awaitClose {
            closed.set(true)
            runCatching { remote?.send(Message.obtain(null, CANCEL)) }
            if (bound) app.unbindService(connection)
        }
    }.buffer(520).flowOn(Dispatchers.Main.immediate)
    withTimeoutOrNull(10 * 60_000L) { stream.collect { append(it) } }
        ?: throw LocalFailure("Local generation timed out. Try a smaller model.")
}
