package dev.auvia

import android.app.Application
import java.io.IOException
import okhttp3.Call
import okhttp3.Dns
import okhttp3.EventListener
import okhttp3.OkHttpClient

internal const val OFFLINE_NOTICE = "Strict offline mode is on. Turn it off in Privacy to use online services."

/** Covers all app-owned HTTP clients, including redirects and requests already running. */
internal class NetworkPolicy(initiallyOffline: Boolean = true) {
    @Volatile var offline = initiallyOffline
        private set
    private val monitor = Any()
    private val running = mutableSetOf<Call>()
    private val sessions = mutableSetOf<java.io.Closeable>()

    fun registerSession(session: java.io.Closeable) = synchronized(monitor) {
        requireOnline()
        sessions.add(session)
    }
    fun unregisterSession(session: java.io.Closeable) = synchronized(monitor) { sessions.remove(session) }

    fun requireOnline() {
        if (offline) throw IOException(OFFLINE_NOTICE)
    }

    fun setOffline(value: Boolean) {
        val (cancel, closeSessions) = synchronized(monitor) {
            offline = value
            if (value) running.toList() to sessions.toList() else emptyList<Call>() to emptyList<java.io.Closeable>()
        }
        // Cancel outside the lock: callbacks may reenter the listener.
        cancel.forEach { it.cancel() }
        closeSessions.forEach { runCatching { it.close() } }
    }

    fun builder() = OkHttpClient.Builder()
        .eventListenerFactory {
            object : EventListener() {
                override fun callStart(call: Call) {
                    val blocked = synchronized(monitor) {
                        if (offline) true else {
                            running.add(call)
                            false
                        }
                    }
                    if (blocked) call.cancel()
                }
                override fun callEnd(call: Call) { synchronized(monitor) { running.remove(call) } }
                override fun callFailed(call: Call, ioe: IOException) { synchronized(monitor) { running.remove(call) } }
            }
        }
        .dns(object : Dns {
            override fun lookup(hostname: String): List<java.net.InetAddress> {
                if (offline) throw java.net.UnknownHostException(OFFLINE_NOTICE)
                return Dns.SYSTEM.lookup(hostname)
            }
        })
        .addInterceptor { chain ->
            requireOnline()
            chain.proceed(chain.request())
        }
        .addNetworkInterceptor { chain ->
            requireOnline()
            chain.proceed(chain.request())
        }
}

internal val networkPolicy = NetworkPolicy()

/** Shared initialization is deliberately fail-closed until preferences can be read. */
class AuviaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        networkPolicy.setOffline(runCatching { PrivacySettings.strictOffline(this) }.getOrDefault(true))
    }
}

internal fun openOnline(action: () -> Unit) {
    networkPolicy.requireOnline()
    action()
}
