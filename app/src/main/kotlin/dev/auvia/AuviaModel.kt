package dev.auvia

import android.app.Application
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.text.DateFormat
import java.util.Date

class AuviaModel(application: Application) : AndroidViewModel(application) {
    private val store = WorkspaceStore(application)
    private val engines = Engines()
    private val saves = Channel<Workspace>(Channel.CONFLATED)
    private var work: Job? = null
    private var epoch = 0L
    private var tts: TextToSpeech? = null
    var state by mutableStateOf(Workspace())
        private set
    var loaded by mutableStateOf(false)
        private set
    var storage by mutableStateOf("Opening workspace…")
        private set
    val noteDraft = mutableStateOf("")
    val searchQuery = mutableStateOf("")
    private var speechId = 0L
    var draft by mutableStateOf("")
    var origin by mutableStateOf("")
    var model by mutableStateOf("")
    var localOnly by mutableStateOf(true)
    var busy by mutableStateOf(false)
        private set
    var notice by mutableStateOf("")
    var pending by mutableStateOf<Request?>(null)
        private set

    init {
        viewModelScope.launch {
            try {
                state = store.load()
                storage = ""
                loaded = true
            } catch (_: Exception) {
                storage = "Unable to open your encrypted workspace. No data was overwritten. Unlock this device and reopen Auvia."
                return@launch
            }
            for (snapshot in saves) {
                try {
                    store.save(snapshot)
                    if (state == snapshot) storage = ""
                } catch (_: Exception) {
                    storage = "Changes could not be saved. Keep the app open and retry."
                }
            }
        }
    }

    var availability by mutableStateOf("Not checked")
        private set
    var probing by mutableStateOf(false)
        private set
    fun checkDevice(download: Boolean) {
        if (probing || busy) return
        probing = true
        availability = if (download) "Requesting model download…" else "Checking…"
        viewModelScope.launch {
            try {
                if (download) engines.install()
                availability = engines.availability()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                availability = "Could not verify model availability"
            } finally {
                probing = false
            }
        }
    }

    fun update(snapshot: Workspace) {
        if (!loaded) return
        state = snapshot
        storage = "Saving locally…"
        saves.trySend(snapshot)
    }

    private fun record(label: String) {
        val entry = DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date()) + "  ·  " + label
        update(state.copy(events = (listOf(entry) + state.events).take(60)))
    }

    private fun request() = if (localOnly) Request(Route.DEVICE, "", "Gemini Nano", safePrompt(draft))
        else Request(Route.OLLAMA, origin.trim().trimEnd('/'), model.trim(), safePrompt(draft))

    fun prepare() {
        if (busy || !loaded) return
        val req = request()
        if (!req.authorized(localOnly, req)) {
            notice = "Check your text, HTTPS origin and model name. Use 1–12,000 characters."
            return
        }
        if (localOnly) dispatch(null) else pending = req
    }

    fun dismiss() { pending = null }
    fun confirm() {
        val approved = pending ?: return
        pending = null
        if (!busy && approved == request()) dispatch(approved)
    }

    private fun dispatch(approval: Request?) {
        val req = request()
        if (!req.authorized(localOnly, approval)) return
        val id = ++epoch
        val label = if (localOnly) "Gemini Nano · device" else req.model + " · " + req.origin
        busy = true
        notice = ""
        record(if (localOnly) "Device request" else "Approved HTTPS request")
        work = viewModelScope.launch {
            try {
                val output = engines.infer(req, localOnly, approval)
                ensureActive()
                if (epoch == id) {
                    update(state.copy(turns = (listOf(Turn(req.prompt, output, label)) + state.turns).take(20)))
                    draft = ""
                    record("Response received")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (epoch == id) {
                    notice = if (req.route == Route.DEVICE)
                        "Gemini Nano couldn’t answer. Check device support, model availability and prompt length. Your draft stayed here."
                    else "No complete answer received. Check your Ollama server, connection and model. The server may have received the prompt."
                    record("No complete response")
                }
            } finally {
                if (id == epoch) busy = false
            }
        }
    }

    fun stop() {
        stopVoice()
        dismiss()
        if (!busy) return
        epoch++
        work?.cancel()
        engines.stop()
        busy = false
        notice = "Stopped waiting. A request already sent may still finish on the server."
        record("Stopped locally")
    }

    fun read(text: String) {
        stopVoice()
        val expected = ++speechId
        val engine = TextToSpeech(getApplication<Application>()) { status ->
            viewModelScope.launch {
                if (speechId != expected) return@launch
                val speaker = tts ?: return@launch
                val voice = speaker.voices?.firstOrNull {
                    !it.isNetworkConnectionRequired && it.locale.language == java.util.Locale.getDefault().language
                }
                if (status != TextToSpeech.SUCCESS || voice == null ||
                    speaker.setVoice(voice) != TextToSpeech.SUCCESS ||
                    speaker.speak(text.take(TextToSpeech.getMaxSpeechInputLength()),TextToSpeech.QUEUE_FLUSH,null,"preview") == TextToSpeech.ERROR
                ) notice = "No compatible offline voice is ready."
            }
        }
        tts = engine
    }
    fun stopVoice() {
        speechId++
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    override fun onCleared() {
        engines.stop()
        stopVoice()
        saves.close()
    }
}
