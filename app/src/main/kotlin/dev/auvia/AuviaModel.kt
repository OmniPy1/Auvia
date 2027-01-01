package dev.auvia

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.text.DateFormat
import java.util.Date

class AuviaModel(application: Application) : AndroidViewModel(application) {
    private val store = WorkspaceStore(application)
    private val ledger = DeviceLedger(application)
    private val engines = Engines(application)
    internal val deviceModels = DeviceModels(application, viewModelScope)
    private fun localModelName(id: String) = if (id.isEmpty() || id == "Gemini Nano") "Gemini Nano"
        else deviceModels.installed.find { it.id == id }?.name ?: "Missing model"
    internal fun autoLocalChoice(question: String): LocalRecommendation? =
        chooseLocalModel(routingQuestion(question, chat.turns.lastOrNull(), useHistory), state.weightId, availability == "Ready", deviceModels.installed)
    val localName get() = if (state.autoLocalModel) "Auto · on device" else localModelName(state.weightId)
    val localStatus get() = if (state.autoLocalModel) {
        if (autoLocalChoice(draft) != null) "Ready" else availability.takeUnless { it == "Ready" } ?: "No model ready"
    } else if (state.weightId.isEmpty()) availability
        else if (deviceModels.installed.any { it.id == state.weightId }) "Ready" else "Import again"
    private fun deviceRequest(text: String, question: String = draft): Request {
        val id = if (state.autoLocalModel) autoLocalChoice(question)?.id ?: "" else state.weightId
        // If no model is known ready yet, the existing Nano inference path probes AICore.
        return Request(Route.DEVICE, "", id.ifEmpty { "Gemini Nano" }, text)
    }
    fun useAutoDevice(on: Boolean) {
        clearContinuity()
        if (busy || listing || keyBusy || !loaded || importing || pictureBusy || deviceModels.installing) return
        dismiss()
        attachment = null
        benchmark.clear()
        update(state.copy(localOnly = true, autoLocalModel = on))
        notice = ""
        if (on && availability == "Not checked") checkDevice(false)
    }
    fun useDevice(id: String) {
        clearContinuity()
        if (busy || listing || !loaded || importing || pictureBusy) return
        if (id.isNotEmpty() && deviceModels.installed.none { it.id == id }) return
        dismiss()
        attachment = null
        if (state.weightId != id || state.autoLocalModel) benchmark.clear()
        update(state.copy(localOnly = true, weightId = id, autoLocalModel = false))
        notice = ""
        deviceModels.status = ""
    }
    internal fun installDevice(item: DownloadModel?, file: android.net.Uri?) {
        if (item != null && networkPolicy.offline) { notice = OFFLINE_NOTICE; return }
        if (busy || listing || !localOnly || importing) return
        deviceModels.install(item, file) { id ->
            if (localOnly && !busy && !listing && !importing) {
                useDevice(id)
                deviceModels.status = localName + " is ready for offline chat."
            } else deviceModels.status = "Installed. Select it under Models."
        }
    }
    private val providerKeys = ProviderKeys(application)
    internal val google = GoogleSession(application, viewModelScope)
    internal val brave = BraveSession(application, viewModelScope)
    internal var attachment by mutableStateOf<WholeFile?>(null)
    private var sessionKey by mutableStateOf("")
    private var keyHost by mutableStateOf("")
    internal val serverHost get() = origin.trim().trimEnd('/').let {
        if (state.provider == Route.CUSTOM) it.removeSuffix("/v1") else it
    }
    internal val webReady get() = state.provider == Route.WEBUI && sessionKey.isNotBlank() && keyHost == serverHost
    internal val nativeSearchReady get() = !localOnly && !networkPolicy.offline && state.provider.canSearch &&
        hasKey && !keyBusy && !state.freeOnly && model.isNotBlank() &&
        Request(state.provider, serverHost, model.trim(), "Search").let { it.authorized(false, it) }
    internal val canAttach get() = !localOnly && webReady && !temporary
    internal fun bindWebKey(key: String) {
        clearContinuity()
        if (busy || listing || state.provider != Route.WEBUI) return
        if (key.isNotEmpty() && (!validOrigin(serverHost) || !key.all { it.code in 33..126 })) {
            notice = "Check the key and HTTPS server address."
            return
        }
        dismiss()
        attachment = null
        descriptions = emptyMap()
        models = emptyList()
        sessionKey = key
        keyHost = serverHost
    }
    internal var hasKey by mutableStateOf(false)
        private set
    internal var keyBusy by mutableStateOf(false)
        private set

    private fun refreshKey() {
        clearContinuity()
        val route = state.provider
        val host = serverHost
        hasKey = false
        if (!route.direct || !route.accepts(host)) return
        keyBusy = true
        viewModelScope.launch {
            try {
                val saved = providerKeys.read(route, host)
                hasKey = route == state.provider && host == serverHost && saved != null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                notice = "Could not unlock this provider key. Unlock the phone or replace the key."
            } finally { keyBusy = false }
        }
    }

    internal fun saveKey(value: String) {
        clearContinuity()
        val route = state.provider
        val host = serverHost
        if (busy || keyBusy || listing || localOnly || importing || pictureBusy || !route.direct) return
        if (!route.accepts(host) || (value.isNotEmpty() && !validRouteKey(route, value))) {
            notice = "Check the HTTPS address and enter the API key issued by this provider."
            return
        }
        keyBusy = true
        dismiss()
        viewModelScope.launch {
            try {
                providerKeys.save(route, host, value)
                hasKey = value.isNotEmpty()
                models = emptyList()
                descriptions = emptyMap()
                if (route == Route.CUSTOM) {
                    val changed = state.customHost != host
                    if (changed) model = ""
                    update(state.copy(origin = host, customHost = host, model = model,
                        directModels = if (changed) state.directModels - route.name else state.directModels))
                }
                notice = if (hasKey) "Key saved on this phone. No request sent." else "Key removed from this phone."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                notice = "Could not change this key. Check your device lock."
            } finally { keyBusy = false }
        }
    }
    internal val imageReady get() = !localOnly && state.provider == Route.OPENAI && hasKey &&
        !keyBusy && !state.freeOnly && !busy && !listing
    internal var picture by mutableStateOf<PictureJob?>(null)
    internal var pictureBusy by mutableStateOf(false)
        private set
    internal var captureRequest by mutableStateOf("")
    internal var androidShare by mutableStateOf<AndroidShare?>(null)
    internal fun reviewPicture(model: String, prompt: String) {
        if (pictureBusy) return
        if (!imageReady) {
            notice = "Select OpenAI, save a key and allow paid requests in Models."
            return
        }
        val ready = runCatching { imageRequest(model.trim(), prompt.trim()) }
        if (ready.isFailure) {
            notice = "Use a model id and a prompt of 1 to 1,000 characters."
            return
        }
        picture = PictureJob(model.trim(), prompt.trim())
    }
    internal fun makePicture() {
        val job = picture ?: return
        if (!foreground || !imageReady || pictureBusy || job.path.isNotBlank()) return
        val original = chat.id
        val privateImage = temporary
        pictureBusy = true
        viewModelScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    fetchImage(requireNotNull(providerKeys.read(Route.OPENAI, Route.OPENAI.fixedOrigin)), job.model, job.prompt)
                }
                val name = java.util.UUID.randomUUID().toString() + ".png"
                val dir = java.io.File(getApplication<android.app.Application>().filesDir, "pictures")
                dir.mkdirs()
                val file = java.io.File(dir, name)
                file.writeBytes(bytes)
                if (!privateImage && original == chat.id) replace(chat.copy(turns = chat.turns + Turn(job.prompt.take(12000), "Saved on this phone: " + name, "On this phone")))
                picture = job.copy(path = file.absolutePath, status = "Saved on this phone. Check OpenAI for any charges.")
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                picture = job.copy(status = "Image was not created. The model, key, or price may have been rejected. Nothing was saved.")
            } finally {
                pictureBusy = false
            }
        }
    }
    internal val scans = ScanSession(application)
    internal val profile = LocalProfile(application, viewModelScope)
    internal var foreground by mutableStateOf(false)
    val github = GitHubAccounts(application, viewModelScope)
    internal val connectorRegistry = ConnectorRegistry(application)
    val benchmark = BenchmarkSession()
    fun startBenchmark() {
        if (!loaded || busy || importing || listing || probing || benchmark.running ||
            voice.capturing || !localOnly || state.autoLocalModel || localStatus != "Ready") return
        val id = ++epoch
        stopVoice()
        busy = true
        work = viewModelScope.launch {
            try {
                withTimeout(180000L) {
                    benchmark.run { input ->
                        ensureActive()
                        check(epoch == id && localOnly)
                        engines.infer(deviceRequest(input), true, null)
                    }
                }
                record("Device benchmark finished")
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                if (epoch == id) notice = "Benchmark stopped without a complete score. Check device support."
            } finally {
                if (epoch == id) busy = false
            }
        }
    }
    private val saves = Channel<Workspace>(Channel.CONFLATED)
    private val widgetUpdates = Channel<List<Conversation>>(Channel.CONFLATED)
    private var work: Job? = null
    private var epoch = 0L
    val voice = VoiceController(application)
    var state by mutableStateOf(Workspace())
        private set
    var loaded by mutableStateOf(false)
        private set
    var storage by mutableStateOf("Opening workspace…")
        private set
    val summaryDraft = mutableStateOf<String?>(null)
    val profileName = mutableStateOf("")
    val profileGreeting = mutableStateOf("")
    val profileStyle = mutableStateOf("")
    val noteDraft = mutableStateOf("")
    val searchQuery = mutableStateOf("")
    private var ephemeral by mutableStateOf<Conversation?>(null)
    private var blank by mutableStateOf(Conversation())
    private var saveDraft: Job? = null
    val temporary get() = ephemeral != null
    val chat: Conversation get() = ephemeral ?: state.chats.find { it.id == state.active } ?: blank
    var draft: String
        get() = chat.draft
        set(value) { if (!busy && value.length <= 12000) replace(chat.copy(draft = value), true) }
    val localOnly get() = state.localOnly
    var origin by mutableStateOf("")
        private set
    var model by mutableStateOf("")
    internal var descriptions by mutableStateOf(emptyMap<String,String>())
        private set
    var models by mutableStateOf(emptyList<String>())
        private set
    var listing by mutableStateOf(false)
        private set
    var partial by mutableStateOf("")
    internal var liveLabel by mutableStateOf("")
        private set
    internal var liveAsk by mutableStateOf("")
        private set
    var useHistory by mutableStateOf(true)
    var finding by mutableStateOf("")
    var searchChats by mutableStateOf("")
    var importing by mutableStateOf(false)
    var exportBuffer: String? = null
    var busy by mutableStateOf(false)
        private set
    var notice by mutableStateOf("")
    var pending by mutableStateOf<Request?>(null)
        private set
    var introduced by mutableStateOf(true)
        private set
    /** Skips a second empty-chat bloom when setup reveals the assistant. */
    internal var openedFromSetup by mutableStateOf(false)
    var approvedSends by mutableIntStateOf(0)
        private set
    // Persist the completion before revealing Home. A killed process must not
    // reopen setup after the user has already seen the completed destination.
    internal suspend fun finishIntroAndPersist(): Boolean {
        if (introduced) return true
        try {
            ledger.markIntroduced()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            notice = "Setup could not be saved. Keep Auvia open and try Open Auvia again."
            return false
        }
        notice = ""
        openedFromSetup = true
        introduced = true
        return true
    }

    fun finishIntro() {
        if (!introduced) viewModelScope.launch { finishIntroAndPersist() }
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { ForecastBoard.retireLegacy(getApplication()) }
            runCatching { scans.removeAbandoned() }
            runCatching { getApplication<Application>().deleteFile("auvia-last.txt") }
        }
        // Widget publication must never stall or invalidate a durable workspace write.
        viewModelScope.launch(Dispatchers.IO) {
            for (chats in widgetUpdates) {
                try { ShortcutWidget.publish(getApplication(), chats) }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { android.util.Log.w("Auvia", "Widget refresh failed: " + e.javaClass.simpleName) }
            }
        }
        viewModelScope.launch {
            try {
                state = store.load()
                if (networkPolicy.offline && !state.localOnly) state = state.copy(localOnly = true)
                runCatching { deviceModels.scan() }
                origin = state.provider.fixedOrigin.ifEmpty { state.origin }
                model = state.model
                introduced = ledger.introduced()
                approvedSends = ledger.sends()
                storage = ""
                loaded = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("Auvia", "Workspace open failed: " + e.javaClass.simpleName)
                storage = "Unable to open your encrypted workspace. No data was overwritten. Unlock this device and reopen Auvia."
                return@launch
            }
            // Optional startup integrations cannot terminate the encrypted save consumer.
            runCatching { refreshKey() }.onFailure { notice = "Could not initialize the provider connection. Reopen Models to retry." }
            launch {
                runCatching { SealedRecord(getApplication(), "router_key_v1", "auvia.router.v1").write("") }
                    .onFailure { notice = "Could not erase the retired provider credential. It cannot be used." }
            }
            runCatching { writeBrief(getApplication(), state) }
                .onFailure { android.util.Log.w("Auvia", "Brief refresh failed: " + it.javaClass.simpleName) }
            runCatching { restoreAlarms(getApplication()) }
                .onFailure { android.util.Log.w("Auvia", "Reminder refresh failed: " + it.javaClass.simpleName) }
            for (snapshot in saves) {
                try {
                    store.save(snapshot)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.w("Auvia", "Workspace save failed: " + e.javaClass.simpleName)
                    if (state == snapshot) storage = "Changes could not be saved. Keep the app open and retry."
                    continue
                }
                if (state == snapshot) storage = ""
                widgetUpdates.trySend(snapshot.chats)
            }
        }
    }

    var availability by mutableStateOf("Not checked")
        private set
    var probing by mutableStateOf(false)
        private set
    fun checkDevice(download: Boolean) {
        if (download && networkPolicy.offline) { notice = OFFLINE_NOTICE; return }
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
        saveDraft?.cancel()
        val current = snapshot.knowledgeProjectNames()
        state = snapshot.copy(interrupted = snapshot.interrupted.filter { item -> snapshot.chats.any { it.id == item.thread } },
            localOnly = snapshot.localOnly || networkPolicy.offline,
            projectBriefs = snapshot.projectBriefs.filterKeys { it in current })
        storage = "Saving locally…"
        saves.trySend(state)
        runCatching { writeBrief(getApplication(), state) }
    }

    fun flush() {
        if (saveDraft?.isActive == true) update(state)
    }

    /** Do not report imported copies as durable until the exact queued workspace has saved. */
    internal suspend fun awaitWorkspaceSaved(expected: Workspace): Boolean = withTimeoutOrNull(15_000L) {
        while (state == expected && storage == "Saving locally…") delay(50)
        state == expected && storage.isEmpty()
    } ?: false

    internal var livePanel by mutableStateOf(false)
    internal var liveEntry by mutableStateOf(LiveSource.VOICE)
    internal fun openLive(source: LiveSource) {
        if (livePanel || LiveCall.ticket != null) return
        stopVoice()
        liveEntry = source
        livePanel = true
    }
    internal var liveCommand by mutableStateOf<PhoneDraft?>(null)
    internal fun reviewLiveCommand(words: String) {
        if (busy || importing || !foreground || temporary || draft.isNotBlank() || attachment != null) return
        val command = livePhoneCommand(words) ?: return
        clearContinuity()
        liveCommand = command
    }

    internal fun enforceOfflineMode() {
        if (!networkPolicy.offline) return
        LiveCall.end()
        stop()
        voice.cancelPack()
        deviceModels.cancel()
        dismiss()
        requestPicture = false
        attachment = null
        if (loaded && !state.localOnly) update(state.copy(localOnly = true))
        notice = OFFLINE_NOTICE
    }

    fun setLocal(on: Boolean) {
        if (!on && networkPolicy.offline) { notice = OFFLINE_NOTICE; return }
        if (!loaded || busy || listing || keyBusy || importing || pictureBusy) return
        dismiss()
        if (on) attachment = null
        update(state.copy(localOnly = on))
        if (!on && state.provider == Route.OLLAMA && origin.isBlank() && model.isBlank()) {
            switchProtocol(Route.OPENAI)
        }
    }

    fun switchProtocol(route: Route) {
        if (route == Route.DEVICE || route == state.provider || busy || listing || localOnly || keyBusy || importing || pictureBusy) return
        val host = if (route == Route.CUSTOM) state.customHost else route.fixedOrigin
        resetConnection(host)
        model = state.directModels[route.name].orEmpty()
        update(state.copy(provider = route, model = model, origin = origin))
        refreshKey()
    }

    fun changeOrigin(text: String) {
        clearContinuity()
        if (busy || listing || keyBusy || state.provider.fixedOrigin.isNotEmpty()) return
        resetConnection(text)
        if (state.provider == Route.CUSTOM && serverHost == state.customHost) {
            model = state.directModels[Route.CUSTOM.name].orEmpty()
            refreshKey()
        }
    }

    private fun resetConnection(text: String) {
        attachment = null
        sessionKey = ""
        keyHost = ""
        hasKey = false
        origin = text
        model = ""
        descriptions = emptyMap()
        models = emptyList()
        notice = ""
        dismiss()
    }

    internal fun chooseModel(name: String) {
        clearContinuity()
        if (busy || listing || keyBusy || localOnly || importing) return
        dismiss()
        model = name.take(128)
        val route = state.provider
        if (route.direct && !temporary && (route != Route.CUSTOM || state.customHost == serverHost)) {
            val choices = if (model.isBlank()) state.directModels - route.name
                else state.directModels + (route.name to model)
            update(state.copy(model = model, origin = serverHost, directModels = choices))
        }
    }

    internal suspend fun checkProvider(request: Request): Boolean {
        fun permitted() = loaded && foreground && !temporary && !localOnly && !networkPolicy.offline &&
            !busy && !importing && !keyBusy && !pictureBusy && LiveCall.ticket == null &&
            request == probeRequest(state.provider, serverHost, model.trim()) &&
            request.authorized(false, request) && (!request.route.direct || (hasKey && !state.freeOnly)) &&
            (request.route != Route.WEBUI || webReady)
        check(!listing && permitted())
        listing = true
        try {
            val token = when {
                request.route.direct -> requireNotNull(providerKeys.read(request.route, request.origin))
                request.route == Route.WEBUI -> sessionKey
                else -> null
            }
            currentCoroutineContext().ensureActive()
            check(permitted())
            return engines.infer(request, false, request, token).trim().equals("OK", ignoreCase = true)
        } finally { listing = false }
    }

    internal fun discover(approvedRoute: Route, approvedHost: String) {
        val route = state.provider
        val host = serverHost
        if (busy || listing || localOnly || keyBusy || !foreground || approvedRoute != route || approvedHost != host) return
        if (route == Route.WEBUI && !webReady) { notice = "Enter the Open WebUI session key."; return }
        if (route.direct && !hasKey) { notice = "Save this provider’s API key first."; return }
        if (!route.accepts(host)) { notice = "Enter a trusted HTTPS origin without a path or credentials."; return }
        dismiss()
        listing = true
        descriptions = emptyMap()
        models = emptyList()
        notice = ""
        viewModelScope.launch {
            try {
                val token = when {
                    route.direct -> requireNotNull(providerKeys.read(route, host))
                    webReady -> sessionKey
                    else -> null
                }
                if (!foreground || host != serverHost || route != state.provider || localOnly) return@launch
                val (found, metadata) = engines.models(host, route, token)
                if (host == serverHost && route == state.provider) {
                    descriptions = metadata
                    models = found
                    notice = if (found.isEmpty()) "No models listed. Enter a text model ID manually." else ""
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: HttpFailure) {
                notice = when (error.code) {
                    401, 403 -> "Access denied. Check the key and account permissions."
                    429 -> "Rate limit reached. No automatic retry."
                    else -> "Model list returned HTTP " + error.code + ". You can enter a model ID manually."
                }
            } catch (_: Exception) {
                notice = "Couldn’t load models. Check the connection or enter a model ID manually."
            } finally { listing = false }
        }
    }

    private fun replace(next: Conversation, typing: Boolean = false) {
        if (temporary) { ephemeral = next; return }
        val updated = state.copy(chats = state.chats.upsert(next), active = next.id)
        if (!typing) { update(updated); return }
        saveDraft?.cancel()
        state = updated
        saveDraft = viewModelScope.launch {
            delay(450)
            saves.trySend(state)
        }
    }

    fun open(next: Conversation? = null, privateChat: Boolean = false) {
        clearContinuity()
        if (busy || importing) return
        dismiss()
        stopVoice()
        clearTeam()
        flush()
        partial = ""
        finding = ""
        notice = ""
        useHistory = true
        attachment = null
        ephemeral = if (privateChat) Conversation() else null
        if (privateChat) return
        if (next == null) {
            blank = Conversation()
            update(state.copy(active = ""))
        } else replace(next)
    }

    fun openSaved(id: String) {
        val found = state.chats.find { it.id == id } ?: return
        open(found)
    }

    fun remove(c: Conversation) {
        if (busy || importing) return
        val isCurrent = state.active == c.id
        if (isCurrent) {
            attachment = null
            clearTeam()
            stopVoice()
            partial = ""
            finding = ""
            blank = Conversation()
        }
        update(state.copy(active = if (isCurrent) "" else state.active, chats = state.chats.filterNot { it.id == c.id }))
    }

    fun forgetTurn(index: Int) {
        if (busy) return
        stopVoice()
        replace(chat.copy(turns = chat.turns.filterIndexed { i, _ -> i != index }))
        partial = ""
    }

    fun fork(index: Int, regenerate: Boolean) {
        if (busy || temporary || importing) return
        open(chat.branch(index, edit = true))
        if (regenerate) prepare()
    }

    fun savePersona(profile: Persona) {
        if (profile.name.isBlank() || busy) return
        update(state.copy(personas = listOf(profile) + state.personas.filterNot { it.name == profile.name },
            chosen = profile.name))
    }

    private fun record(label: String) {
        if (temporary) return
        val entry = DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date()) + "  ·  " + label
        update(state.copy(events = (listOf(entry) + state.events).take(60)))
    }

    private var sharedThread = ""
    private var sharedTarget: VoiceDestination? = null
    private var sharedTurns = emptyList<Turn>()
    internal var voiceGrant by mutableStateOf<VoiceDestination?>(null)
        private set

    internal fun clearContinuity() {
        sharedThread = ""
        sharedTarget = null
        sharedTurns = emptyList()
        voiceGrant = null
    }

    private fun onlineTarget() = VoiceDestination(state.provider, model.trim(), serverHost)
    internal fun allowVoiceContext(enabled: Boolean) {
        voiceGrant = if (enabled && foreground && !localOnly && !temporary && useHistory &&
            voice.sessionVisible && state.voice.voiceAutoSend && !networkPolicy.offline) onlineTarget() else null
    }

    internal fun liveLocalChoice(question: String) =
        chooseLocalModel(question, state.weightId, false, deviceModels.installed)

    internal suspend fun describeLiveFrame(bytes: ByteArray): String {
        if (!networkPolicy.offline) {
            try { return withContext(Dispatchers.IO) { recognizeImage(bytes) } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { /* No readable text. */ }
        }
        return "No readable text. Tell the user that image details are unavailable."
    }

    internal fun liveDestinationValid(target: LiveTarget, original: LiveTarget): Boolean =
        liveTarget() == original && (target == original || (!localOnly && !state.freeOnly &&
            target.route != Route.GEMINI && target.route != Route.OPENROUTER && target.route.fixedOrigin.isNotEmpty() &&
            target.host == target.route.fixedOrigin && state.directModels[target.route.name] == target.model))

    internal suspend fun savedLiveTargets(): List<LiveTarget> {
        if (localOnly || networkPolicy.offline || state.freeOnly || temporary) return emptyList()
        val saved = state.directModels
        return Route.entries.mapNotNull { route ->
            val name = saved[route.name] ?: return@mapNotNull null
            if (route == Route.GEMINI || route == Route.OPENROUTER || route.fixedOrigin.isEmpty()) return@mapNotNull null
            val key = try { providerKeys.read(route, route.fixedOrigin) }
                catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { null }
            if (key.isNullOrBlank()) null else LiveTarget(route, route.fixedOrigin, name)
        }
    }

    internal suspend fun answerLive(target: LiveTarget, original: LiveTarget, prompt: String, question: String,
                                    jpeg: ByteArray?, active: () -> Boolean): String {
        check(active() && liveDestinationValid(target, original))
        val req = if (target.local) {
            val selected = if (state.autoLocalModel) requireNotNull(liveLocalChoice(question)).id else state.weightId
            require(selected.isNotBlank())
            Request(Route.DEVICE, "", selected, prompt)
        } else Request(target.route, target.host, target.model, prompt, reasoning = if (target == original) chatReasoning else ReasoningLevel.DEFAULT)
        val token = when {
            target.route.direct -> requireNotNull(providerKeys.read(target.route, target.host))
            target.route == Route.WEBUI -> sessionKey
            else -> null
        }
        currentCoroutineContext().ensureActive()
        check(active() && liveDestinationValid(target, original))
        if (jpeg != null) {
            check(!target.local && req.authorized(false, req) && target.route.photoRequestSupported)
            return engines.look(jpeg, target.model, requireNotNull(token), target.route, target.host, prompt)
        }
        return engines.infer(req, target.local, if (target.local) null else req, token)
    }

    private fun voiceRequest(): Request {
        val prompt = sharedVoicePrompt(chat, onlineTarget(), voiceGrant,
            useHistory && sharedThread == chat.id && sharedTarget == onlineTarget() && voice.sessionVisible, sharedTurns)
        val guidance = responseDepthStyle(replyPreset.instruction, chatReasoning, state.provider, model.trim())
        val message = if (guidance.isBlank()) prompt else guidance + "\n\n" + prompt
        return Request(state.provider, serverHost, model.trim(), message, reasoning = chatReasoning)
    }

    internal fun currentBudget() = if (localOnly) chatBudget(Route.DEVICE, deviceRequest("").model)
        else chatBudget(state.provider, model.trim())

    internal val chatReasoningKey get() = if (localOnly) reasoningPreferenceKey(Route.DEVICE, "",
        if (state.autoLocalModel) "@auto" else state.weightId.ifBlank { "Gemini Nano" })
        else reasoningPreferenceKey(state.provider, serverHost, model)

    internal val supportsThinkingEffort get() = !localOnly && nativeReasoning(state.provider, model.trim())
    internal val chatReasoningLevels get() = if (localOnly) reasoningLevels(Route.DEVICE, "")
        else reasoningLevels(state.provider, model.trim())
    internal val chatReasoning get() = state.reasoningFor(chatReasoningKey, chatReasoningLevels)
    internal val chatReasoningLabel get() = reasoningLabel(chatReasoning, supportsThinkingEffort)

    internal fun chooseSavedProvider(route: Route) {
        if (!loaded || networkPolicy.offline || state.freeOnly || busy || listing || keyBusy ||
            importing || pictureBusy || voice.capturing || deviceModels.installing ||
            !route.direct || state.directModels[route.name].isNullOrBlank() || state.provider == route) return
        clearContinuity()
        dismiss()
        if (localOnly) update(state.copy(localOnly = false))
        switchProtocol(route)
    }

    internal val replyPreset get() = state.replyPresets[chatReasoningKey] ?: ReplyPreset.DEFAULT

    internal fun chooseReplyPreset(preset: ReplyPreset) {
        if (!loaded || busy || listing || importing || temporary || voice.capturing) return
        dismiss()
        val settings = state.replyPresets.toMutableMap()
        settings.remove(chatReasoningKey)
        if (preset != ReplyPreset.DEFAULT) settings[chatReasoningKey] = preset
        update(state.copy(replyPresets = settings.entries.toList().takeLast(256).associate { it.key to it.value }))
    }

    internal fun setReasoning(level: ReasoningLevel, expectedKey: String = chatReasoningKey) {
        if (!loaded || busy || listing || keyBusy || importing || pictureBusy || voice.capturing ||
            expectedKey != chatReasoningKey || level !in chatReasoningLevels || level == chatReasoning) return
        dismiss()
        update(state.withReasoning(expectedKey, level))
    }

    fun window(): ContextWindow? = runCatching {
        val route = if (localOnly) Route.DEVICE else state.provider
        val name = if (localOnly) deviceRequest("").model else model.trim()
        contextWindow(chat, responseDepthStyle(listOf(chatStyle(), replyPreset.instruction).filter(String::isNotBlank).joinToString("\n"), chatReasoning, route, name), useHistory, currentBudget())
    }.getOrNull()

    private fun request(): Request? {
        val prompt = window()?.prompt ?: return null
        val req = if (localOnly) deviceRequest(prompt)
            else Request(state.provider, serverHost, model.trim(), prompt, attachment?.nonce)
        return req.copy(reasoning = chatReasoning)
    }

    val agentName = mutableStateOf("")
    val agentInstructions = mutableStateOf("")
    val agentSelection = mutableStateOf(emptySet<String>())
    var teamStatus by mutableStateOf("")
        private set
    var findings by mutableStateOf(emptyList<Finding>())
        private set
    var teamBusy by mutableStateOf(false)
        private set

    internal suspend fun selectConnectorTools(goal: String, choices: List<ToolChoice>): List<String> {
        val prompt = requireNotNull(connectorPlanningPrompt(goal,choices))
        check(loaded && foreground && localOnly && localStatus == "Ready" && !busy && !temporary &&
            !importing && !probing && !voice.capturing && attachment == null)
        val target = deviceRequest("",goal)
        val id = ++epoch
        stopVoice()
        busy = true
        work = currentCoroutineContext()[Job]
        try {
            val answer = withTimeout(90000L) { engines.infer(target.copy(prompt = prompt),true,null) }
            check(epoch == id && foreground && localOnly && !temporary && deviceRequest("",goal) == target)
            return requireNotNull(parseConnectorProposal(answer,choices))
        } finally {
            if (epoch == id) { busy = false; work = null }
        }
    }

    fun clearTeam() {
        if (!teamBusy) {
            teamStatus = ""
            findings = emptyList()
        }
    }

    fun runSpecialists(members: List<Specialist>) {
        if (!loaded || !foreground || busy || temporary || importing || probing || voice.capturing || attachment != null ||
            !state.agents.containsAll(members) ||
            !teamReady(localOnly,localStatus,draft,members.size,state.synthesize,state.callLimit)) return
        val plan = TeamPlan(draft, members.toList(), state.synthesize, state.callLimit)
        val target = deviceRequest("", plan.goal)
        val thread = chat.id
        fun stillTeam() = foreground && localOnly && !temporary && chat.id == thread && draft == plan.goal && attachment == null && deviceRequest("", plan.goal) == target
        stopVoice()
        clearTeam()
        val id = ++epoch
        teamBusy = true
        busy = true
        record("Approved on-device role analysis")
        work = viewModelScope.launch {
            try {
                val output = withTimeout(180000L) {
                    runTeam(plan, { prompt ->
                        ensureActive()
                        check(epoch == id && stillTeam())
                        engines.infer(target.copy(prompt = prompt),true,null)
                    }, { label -> if (epoch == id) teamStatus = label })
                }
                if (id == epoch && stillTeam()) {
                    findings = output
                    teamStatus = "Run finished · model outputs require review"
                    record("Team results available for review")
                }
            } catch (e: TimeoutCancellationException) {
                if (id == epoch) teamStatus = "Time limit reached. Draft preserved."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (id == epoch) {
                    teamStatus = "Run incomplete. Check model availability, distinct role names and the 2,000-character answer limit. Draft preserved."
                    record("Team run incomplete")
                }
            } finally {
                if (id == epoch) { busy = false; teamBusy = false }
            }
        }
    }

    internal var lookup by mutableStateOf<Lookup?>(null)
        private set
    internal var pendingPhone by mutableStateOf<PhoneDraft?>(null)
        private set
    internal var pendingFacts by mutableStateOf<List<String>>(emptyList())
    internal var pendingFactsProject by mutableStateOf("")
        private set
    internal var pendingFactsPersona by mutableStateOf("")
        private set
    internal var pendingReminder by mutableStateOf<ReminderDraft?>(null)
    internal var requestPicture by mutableStateOf(false)
    internal var pictureSeed by mutableStateOf("")
    private var speakPending = false

    internal fun currentLookup(item: Lookup) = lookup === item && chat.id == item.thread &&
        sameAsk(draft, item.question) &&
        foreground && !busy && attachment == null && !importing

    internal fun askWithoutLookup(item: Lookup) {
        if (!currentLookup(item)) return
        dismiss()
        prepare(item.spoken, skipLookup = true)
    }

    internal val groundedSearchReady get() = brave.ready && !brave.busy && !networkPolicy.offline &&
        !keyBusy && !state.freeOnly && (if (localOnly) localStatus == "Ready" else
            state.provider.direct && hasKey && model.isNotBlank() &&
                Request(state.provider, serverHost, model.trim(), "Search").let { it.authorized(false, it) })

    internal fun searchGrounded(item: Lookup, city: String, plan: List<String> = emptyList()) {
        if (!currentLookup(item) || !groundedSearchReady) return
        val researching = plan.isNotEmpty()
        val queries = plan.toList()
        if (researching && (!validResearchQueries(queries) || item.weather != null || item.score != null || item.nearby != null)) return
        val weather = item.weather
        val searchCity = weather?.city?.ifBlank { city.trim() }
        val question = when {
            item.nearby != null -> {
                if (!validCity(city.trim())) return
                item.question + " in " + city.trim()
            }
            weather != null -> {
                if (searchCity == null || !validCity(searchCity)) return
                explicitWeatherSearch(item.question, weather.copy(city = searchCity))
            }
            else -> item.question
        }
        if (question.length > 512) { notice = "Shorten the search question."; return }
        val local = localOnly
        fun selected() = if (localOnly) deviceRequest("Search", item.question)
            else Request(state.provider, serverHost, model.trim(), "Search")
        val destination = selected()
        val starting = chat
        dismiss()
        stopVoice()
        val id = ++epoch
        busy = true
        partial = ""
        notice = ""
        liveAsk = starting.draft
        liveLabel = if (researching) "Research" else "Web search"
        fun stillAllowed() = epoch == id && foreground && chat.id == starting.id &&
            draft == starting.draft && localOnly == local && selected() == destination &&
            !networkPolicy.offline && !state.freeOnly && brave.ready && !keyBusy && attachment == null
        work = viewModelScope.launch {
            try {
                check(stillAllowed())
                var successful = 0
                val sources = if (!researching) brave.fetch(question) else {
                    val batches = mutableListOf<List<GroundingSource>>()
                    for ((index, query) in queries.withIndex()) {
                        ensureActive()
                        check(stillAllowed())
                        liveLabel = "Research · ${index + 1}/${queries.size}"
                        partial = "Searching approved query ${index + 1} of ${queries.size}…"
                        val batch = try { brave.fetch(query) }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { emptyList() }
                        if (batch.isNotEmpty()) successful++
                        batches.add(batch)
                    }
                    researchSources(batches)
                }
                ensureActive()
                check(stillAllowed() && sources.isNotEmpty())
                if (researching) {
                    liveLabel = "Research · comparing evidence"
                    partial = "Comparing ${sources.size} retrieved sources…"
                }
                val req = destination.copy(prompt = if (researching)
                    researchPrompt(question, sources, successful, queries.size) else groundingPrompt(question, sources))
                val token = if (local) null else requireNotNull(providerKeys.read(req.route, req.origin))
                ensureActive()
                check(stillAllowed())
                if (!local) {
                    val count = (approvedSends + 1).coerceAtMost(1_000_000)
                    approvedSends = count
                    runCatching { ledger.writeSends(count) }
                }
                ensureActive()
                check(stillAllowed())
                val output = engines.infer(req, local, if (local) null else req, token,
                    onPartial = { if (epoch == id) partial = sourceFreeAnswer(it) })
                ensureActive()
                if (stillAllowed()) {
                    val report = if (researching) boundedResearchReport(output, sources.size) +
                        "\n\nRetrieved evidence: $successful of ${queries.size} searches returned results; ${sources.size} source links. Excerpts, not full-page verification."
                    else sourceFreeAnswer(output)
                    val answer = if (researching) researchAnswer(report, sources) else report + SOURCES + sources.joinToString("\n") { it.url }
                    val label = if (local) localModelName(destination.model) else destination.route.label
                    replace(starting.copy(turns = starting.turns + Turn(starting.draft, answer,
                        WEB_LABEL + (if (researching) RESEARCH_LABEL else "") + "Brave · " + label), draft = ""))
                    record(if (researching) "Approved multi-query research and selected model report" else "Approved web retrieval and selected model answer")
                    if (!temporary && (item.spoken || state.voice.readReplies) && !voice.running) read(answer)
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                if (epoch == id) notice = "Web search or model answer failed. Check the search key, model and available credits. Draft kept."
            } finally {
                if (epoch == id) { busy = false; liveAsk = ""; partial = "" }
            }
        }
    }

    internal fun searchWithModel(item: Lookup, city: String = "") {
        val req = item.nativeApproval ?: return
        if (!currentLookup(item) || !nativeSearchReady || req != Request(state.provider, serverHost, model.trim(), draft)) {
            notice = "Search destination changed. Review the question again."
            return
        }
        val query = item.weather
        val searchCity = query?.city?.ifBlank { city.trim() }
        val prompt = if (item.nearby != null) {
            if (!validCity(city.trim())) { notice = "Enter a city or ZIP code first."; return }
            "Find ${item.nearby.label} in ${city.trim()}. Give concise results with verified source links."
        } else if (query != null) {
            if (searchCity == null || !validCity(searchCity)) { notice = "Enter a city or ZIP code first."; return }
            explicitWeatherSearch(req.prompt, query.copy(city = searchCity))
        } else req.prompt
        if (prompt.length > 512) { notice = "Shorten the search question."; return }
        dismiss()
        stopVoice()
        runNativeSearch(req, item.spoken, automatic = false, searchPrompt = prompt, weatherCity = searchCity)
    }

    private fun runNativeSearch(req: Request, spoken: Boolean, automatic: Boolean, searchPrompt: String = req.prompt, weatherCity: String? = null) {
        fun authorized() = nativeSearchReady && foreground && attachment == null &&
            req == Request(state.provider, serverHost, model.trim(), draft) &&
            (!automatic || (!temporary && canAutoSendVoice(state.voice.voiceAutoSend, draft)))
        if (busy || !authorized()) return
        val starting = chat
        val id = ++epoch
        busy = true
        partial = ""
        notice = ""
        liveAsk = draft
        liveLabel = req.route.label
        work = viewModelScope.launch {
            try {
                val token = requireNotNull(providerKeys.read(req.route, req.origin))
                ensureActive()
                check(authorized() && id == epoch && starting.id == chat.id)
                val count = (approvedSends + 1).coerceAtMost(1_000_000)
                approvedSends = count
                runCatching { ledger.writeSends(count) }
                ensureActive()
                check(authorized() && id == epoch && starting.id == chat.id)
                val result = engines.voiceSearch(req.copy(prompt = searchPrompt), token)
                ensureActive()
                if (id != epoch || chat.id != starting.id || draft != starting.draft) return@launch
                pacedReply(state.appearance.reduceMotion, { if (epoch == id) partial = it }) {
                    sourceFreeAnswer(result.text)
                }
                ensureActive()
                if (id == epoch && chat.id == starting.id && draft == starting.draft) {
                    replace(starting.copy(turns = starting.turns + Turn(starting.draft, result.text, weatherSearchSource(result.source, weatherCity)), draft = ""))
                    record("Selected AI web search")
                    if (foreground && !temporary && (spoken || state.voice.readReplies) && !voice.running) read(result.text)
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                if (id == epoch) notice = "This model could not return a sourced web answer. Try another search-capable model or use the other lookup options. Your draft is kept."
            } finally {
                if (id == epoch) { busy = false; liveAsk = ""; partial = "" }
            }
        }
    }

    internal fun getForecast(item: Lookup, place: WeatherPlace) {
        if (!currentLookup(item)) return
        val query = item.weather ?: return
        dismiss()
        stopVoice()
        val id = ++epoch
        val starting = chat
        busy = true
        partial = ""
        notice = ""
        liveAsk = starting.draft
        liveLabel = "Open-Meteo"
        work = viewModelScope.launch {
            try {
                val answer = Weather.forecast(place, query.day, query.days)
                if (!temporary && query.day == 0 && query.days == 1 && query.city.isNotBlank()) {
                    withContext(Dispatchers.IO) { ForecastBoard.remember(getApplication(), place, answer) }
                }
                ensureActive()
                if (id == epoch && chat.id == starting.id && sameAsk(draft, item.question)) {
                    pacedReply(state.appearance.reduceMotion, { if (epoch == id) partial = it }) {
                        weatherPresentation(answer)?.let { it.title + "\n\n" + it.body } ?: sourceFreeAnswer(answer)
                    }
                    ensureActive()
                    if (id != epoch || chat.id != starting.id || !sameAsk(draft, item.question)) return@launch
                    val turn = Turn(starting.draft, answer, "Open-Meteo · https://open-meteo.com/", 0L, 0L)
                    replace(starting.copy(turns = starting.turns + turn, draft = ""))
                    record("Weather lookup")
                    if (foreground && !temporary && (item.spoken || state.voice.readReplies) && !voice.running) read(answer)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (id == epoch) notice = "Weather unavailable. Check your connection and try again. Your question is saved."
            } finally {
                if (id == epoch) { busy = false; liveAsk = ""; partial = "" }
            }
        }
    }

    internal fun readWiki(item: Lookup) {
        if (!currentLookup(item) || item.weather != null) return
        val topic = wikiTopic(item.question) ?: wikiTopic(toolInput(item.question)) ?: return
        dismiss()
        stopVoice()
        val id = ++epoch
        val starting = chat
        busy = true
        partial = ""
        notice = ""
        liveAsk = starting.draft
        liveLabel = "Wikipedia"
        work = viewModelScope.launch {
            try {
                val answer = Wiki.summary(topic)
                ensureActive()
                if (id == epoch && chat.id == starting.id && sameAsk(draft, item.question)) {
                    pacedReply(state.appearance.reduceMotion, { if (epoch == id) partial = it }) {
                        sourceFreeAnswer(answer)
                    }
                    ensureActive()
                    if (id != epoch || chat.id != starting.id || !sameAsk(draft, item.question)) return@launch
                    val turn = Turn(starting.draft, answer, "Wikipedia · https://en.wikipedia.org/", 0L, 0L)
                    replace(starting.copy(turns = starting.turns + turn, draft = ""))
                    record("Wikipedia lookup")
                    if (foreground && !temporary && (item.spoken || state.voice.readReplies) && !voice.running) read(answer)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (id == epoch) notice = "Wikipedia unavailable. Your question is saved."
            } finally {
                if (id == epoch) { busy = false; liveAsk = ""; partial = "" }
            }
        }
    }

    internal fun readNews(item: Lookup) {
        if (!currentLookup(item) || item.weather != null || !(newsBrief(item.question) || newsBrief(toolInput(item.question)))) return
        dismiss()
        stopVoice()
        val id = ++epoch
        val starting = chat
        busy = true
        partial = ""
        notice = ""
        liveAsk = starting.draft
        liveLabel = "Wikipedia"
        work = viewModelScope.launch {
            try {
                val answer = News.today()
                ensureActive()
                if (id == epoch && chat.id == starting.id && sameAsk(draft, item.question)) {
                    pacedReply(state.appearance.reduceMotion, { if (epoch == id) partial = it }) {
                        sourceFreeAnswer(answer)
                    }
                    ensureActive()
                    if (id != epoch || chat.id != starting.id || !sameAsk(draft, item.question)) return@launch
                    val turn = Turn(starting.draft, answer, "Wikipedia · https://en.wikipedia.org/", 0L, 0L)
                    replace(starting.copy(turns = starting.turns + turn, draft = ""))
                    record("Wikipedia news")
                    if (foreground && !temporary && (item.spoken || state.voice.readReplies) && !voice.running) read(answer)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (id == epoch) notice = "Wikipedia news is unavailable. Nothing was invented. Your question is saved."
            } finally {
                if (id == epoch) { busy = false; liveAsk = ""; partial = "" }
            }
        }
    }

    internal fun readHours(item: Lookup) {
        if (!currentLookup(item) || item.weather != null) return
        val place = hoursPlace(item.question) ?: hoursPlace(toolInput(item.question)) ?: return
        dismiss()
        stopVoice()
        val id = ++epoch
        val starting = chat
        busy = true
        partial = ""
        notice = ""
        liveAsk = starting.draft
        liveLabel = "OpenStreetMap"
        work = viewModelScope.launch {
            try {
                val answer = Hours.lookup(place)
                ensureActive()
                if (id == epoch && chat.id == starting.id && sameAsk(draft, item.question)) {
                    pacedReply(state.appearance.reduceMotion, { if (epoch == id) partial = it }) {
                        sourceFreeAnswer(answer)
                    }
                    ensureActive()
                    if (id != epoch || chat.id != starting.id || !sameAsk(draft, item.question)) return@launch
                    val turn = Turn(starting.draft, answer, "OpenStreetMap · https://www.openstreetmap.org/", 0L, 0L)
                    replace(starting.copy(turns = starting.turns + turn, draft = ""))
                    record("Opening hours")
                    if (foreground && !temporary && (item.spoken || state.voice.readReplies) && !voice.running) read(answer)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (id == epoch) notice = "Opening hours are unavailable. Nothing was guessed. Your question is saved."
            } finally {
                if (id == epoch) { busy = false; liveAsk = ""; partial = "" }
            }
        }
    }

    internal fun readScore(item: Lookup, team: String) {
        if (!currentLookup(item) || item.score == null) return
        val safe = cleanScoreTeam(team) ?: return
        dismiss()
        stopVoice()
        val id = ++epoch
        val starting = chat
        busy = true
        partial = ""
        notice = ""
        liveAsk = starting.draft
        liveLabel = "TheSportsDB"
        work = viewModelScope.launch {
            try {
                val answer = Scores.latest(safe)
                ensureActive()
                if (id == epoch && chat.id == starting.id && sameAsk(draft, item.question)) {
                    pacedReply(state.appearance.reduceMotion, { if (epoch == id) partial = it }) {
                        sourceFreeAnswer(answer)
                    }
                    ensureActive()
                    if (id != epoch || chat.id != starting.id || !sameAsk(draft, item.question)) return@launch
                    val turn = Turn(starting.draft, answer, "TheSportsDB · https://www.thesportsdb.com/", 0L, 0L)
                    replace(starting.copy(turns = starting.turns + turn, draft = ""))
                    record("Score lookup")
                    if (foreground && !temporary && (item.spoken || state.voice.readReplies) && !voice.running) read(answer)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (id == epoch) notice = "No published score was found. Nothing was invented. Your question is saved."
            } finally {
                if (id == epoch) { busy = false; liveAsk = ""; partial = "" }
            }
        }
    }

    internal fun searchNearby(item: Lookup, position: WeatherPlace) {
        val kind = item.nearby ?: return
        if (!currentLookup(item) || nearbyKind(draft) != kind || !hasNearbyPermission(getApplication())) return
        dismiss()
        stopVoice()
        startLookup(VoiceQuery(draft, null, null, null, false, null, kind), position, item.spoken)
    }

    // A typed search may enter here only from the nearby review sheet with a position already approved.
    private fun startLookup(query: VoiceQuery, approved: WeatherPlace? = null, spoken: Boolean = true) {
        if (networkPolicy.offline) { notice = OFFLINE_NOTICE; return }
        if (!foreground || query.text != draft || busy || attachment != null) return
        if (approved == null && (!spoken || !canAutoSendVoice(state.voice.voiceAutoSend, query.text) || temporary)) return
        if (approved != null && query.nearby == null) return
        val route = state.provider
        val host = serverHost
        val chosen = model.trim()
        if (query.general && !nativeSearchQuestion(query.text, null, null, null) && !localOnly && route.canSearch) {
            lookup = Lookup(chat.id, draft, spoken, null)
            return
        }
        if (query.general && !localOnly && route.canSearch && (!hasKey || keyBusy || chosen.isEmpty() || state.freeOnly)) {
            notice = if (state.freeOnly) "Paid search is blocked in Online models. Your question is still here."
                else "Choose a model and save its API key in Online models before searching."
            return
        }
        if (query.general && (localOnly || !route.canSearch)) {
            if (!state.voice.voiceBrowser) {
                notice = "This model has no built-in web search here. Browser search is off. Your question is still here."
                return
            }
            // Use the phone's browser only for an explicit search request. No key or history is shared.
            val url = android.net.Uri.parse("https://www.google.com/search").buildUpon()
                .appendQueryParameter("q", query.text).build()
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, url)
                .addCategory(android.content.Intent.CATEGORY_BROWSABLE)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            val thread = chat.id
            runCatching { openOnline { getApplication<Application>().startActivity(intent) } }
                .onSuccess {
                    if (chat.id == thread && draft == query.text) draft = ""
                    notice = "Search opened in your browser."
                }
                .onFailure { notice = "No browser available. Your question is still here." }
            return
        }
        val start = chat
        val id = ++epoch
        partial = ""
        notice = ""
        liveAsk = start.draft
        liveLabel = when {
            query.weather != null -> "Open-Meteo"
            query.topic != null || query.news -> "Wikipedia"
            query.nearby != null || query.place != null -> "OpenStreetMap"
            query.score != null -> "TheSportsDB"
            else -> "Web search"
        }
        busy = true
        work = viewModelScope.launch {
            try {
                fun current() = id == epoch && chat.id == start.id && draft == start.draft &&
                    foreground && (approved != null || (state.voice.voiceAutoSend && !temporary))
                val position = if (query.localPosition) {
                    val point = approved ?: try {
                        nearby(getApplication())
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { null }
                    ensureActive()
                    if (!current()) return@launch
                    if (point == null || !hasNearbyPermission(getApplication())) {
                        notice = "No location fix. Check Location in phone settings or try again."
                        lookup = Lookup(start.id, start.draft, spoken, query.weather, nearby = query.nearby)
                        return@launch
                    }
                    point
                } else null
                val result = when {
                    query.nearby != null -> Nearby.search(query.nearby, requireNotNull(position))
                    query.weather != null -> {
                        val places = if (position != null) listOf(position) else Weather.places(query.weather.city)
                        if (!current()) return@launch
                        if (places.size != 1) {
                            if (id == epoch && start.id == chat.id && foreground) {
                                notice = "Use a city and state to narrow the forecast."
                                lookup = Lookup(start.id, start.draft, true, query.weather)
                            }
                            return@launch
                        }
                        VoiceResult(Weather.forecast(places.single(), query.weather.day, query.weather.days), "Open-Meteo")
                    }
                    query.topic != null -> VoiceResult(Wiki.summary(query.topic), "Wikipedia")
                    query.news -> VoiceResult(News.today(), "Wikipedia · In the news")
                    query.place != null -> VoiceResult(Hours.lookup(query.place), "OpenStreetMap")
                    query.score != null -> VoiceResult(Scores.latest(query.score.team), "TheSportsDB")
                    else -> {
                        val req = Request(route, host, chosen, query.text)
                        val token = requireNotNull(providerKeys.read(route, host))
                        check(foreground && !localOnly && !state.freeOnly && state.voice.voiceAutoSend &&
                            state.provider == route && serverHost == host && model.trim() == chosen && draft == query.text)
                        engines.voiceSearch(req, token)
                    }
                }
                ensureActive()
                if (id == epoch && chat.id == start.id && draft == start.draft) {
                    pacedReply(state.appearance.reduceMotion, { if (epoch == id) partial = it }) {
                        weatherPresentation(result.text)?.let { it.title + "\n\n" + it.body } ?: sourceFreeAnswer(result.text)
                    }
                    ensureActive()
                    if (!current()) return@launch
                    partial = ""
                    replace(start.copy(turns = start.turns + Turn(start.draft, result.text, result.source), draft = ""))
                    record(if (spoken) "Spoken lookup" else "Nearby search")
                    if (foreground && !temporary && (spoken || state.voice.readReplies) && !voice.running)
                        read(result.text)
                }
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) {
                if (id == epoch) notice = "No verified lookup result. Try a more specific question or another model. Your draft is here."
            } finally {
                if (id == epoch) { busy = false; liveAsk = ""; partial = "" }
            }
        }
    }

    internal fun clearPhone() { pendingPhone = null }

    fun prepare(spokenTurn: Boolean = false, skipLookup: Boolean = false) =
        prepareTurn(spokenTurn, skipLookup, false)

    internal fun prepareVoice(transcript: String) {
        if (!foreground || temporary || transcript.isBlank() || transcript != draft || attachment != null ||
            pending != null || lookup != null || voice.capturing) return
        prepareTurn(true, false, canAutoSendVoice(state.voice.voiceAutoSend, transcript) && !freshInformation(transcript))
    }

    private fun prepareTurn(spokenTurn: Boolean, skipLookup: Boolean, automatic: Boolean) {
        if (busy || listing || importing || pictureBusy || !loaded || voice.capturing) return
        if (!temporary && state.chats.sumOf { c -> c.turns.sumOf { it.question.length + it.answer.length } + c.draft.length } > 2000000) {
            notice = "The encrypted workspace is full. Export and remove older conversations before continuing."
            return
        }
        if (automatic && outboundWarnings(draft).isNotEmpty()) {
            notice = "Review possible sensitive details in your draft before sending."
            clearContinuity()
            return
        }
        if (!skipLookup && attachment == null && draft.isNotBlank() && draft.length <= 512) {
            pendingPhone = null
            clockAnswer(draft)?.let { turn ->
                dismiss()
                partial = ""
                notice = ""
                replace(chat.copy(turns = chat.turns + turn, draft = ""))
                record("Device clock")
                if (foreground && !temporary && (spokenTurn || state.voice.readReplies) && !voice.running) read(turn.answer)
                return
            }
            phoneCommand(draft)?.let { command ->
                dismiss()
                stopVoice()
                pendingPhone = command
                return
            }
            reminderDraft(draft)?.let { reminder ->
                dismiss()
                stopVoice()
                pendingReminder = reminder
                return
            }
            imagePrompt(draft)?.let { prompt ->
                if (networkPolicy.offline) { notice = OFFLINE_NOTICE; return }
                dismiss()
                stopVoice()
                if (pictureBusy) {
                    notice = "An image is already being created."
                    return
                }
                picture = null
                pictureSeed = prompt
                requestPicture = true
                return
            }
            if (Regex("(?i)^(?:please\\s+)?remember\\b").containsMatchIn(withoutLead(draft))) {
                val lines = memoryCandidates(draft)
                if (lines.isNotEmpty()) {
                    dismiss()
                    stopVoice()
                    if (temporary) notice = "Temporary chats cannot save memory. Return to a regular chat first."
                    else queueMemory(lines)
                    return
                }
            }
            val asked = toolInput(draft)
            val weather = (if (useHistory) followupWeather(draft, chat.turns.lastOrNull()) else null)
                ?: weatherQuery(draft) ?: weatherQuery(asked)
            val wiki = if (weather == null) wikiTopic(draft) ?: wikiTopic(asked) else null
            val news = weather == null && wiki == null && (newsBrief(draft) || newsBrief(asked))
            val hours = if (weather == null && wiki == null && !news) hoursPlace(draft) ?: hoursPlace(asked) else null
            val score = if (weather == null && wiki == null && !news && hours == null) scoreQuery(draft) ?: scoreQuery(asked) else null
            val area = nearbyKind(draft)
            if (weather != null || score != null || wiki != null || news || hours != null || area != null || isWebLookup(draft)) {
                if (networkPolicy.offline) { notice = OFFLINE_NOTICE; return }
                dismiss()
                stopVoice()
                val directQuestion = nativeSearchQuestion(draft, weather, area, score)
                val searchPrompt = if (weather != null && validCity(weather.city)) explicitWeatherSearch(draft, weather) else draft
                val needsCity = weather?.city?.isBlank() == true && area == null
                val native = if (nativeSearchReady && (directQuestion || needsCity || area != null))
                    Request(state.provider, serverHost, model.trim(), draft) else null
                if (automatic && native != null && directQuestion && searchPrompt.length <= 512) {
                    runNativeSearch(native, true, automatic = true, searchPrompt = searchPrompt, weatherCity = weather?.city)
                    return
                }
                if (automatic && native != null && (needsCity || area != null || searchPrompt.length > 512)) {
                    lookup = Lookup(chat.id, draft, true, weather, score, area, native)
                    return
                }
                if (automatic && groundedSearchReady) {
                    lookup = Lookup(chat.id, draft, true, weather, score, area, native)
                    return
                }
                if (automatic) {
                    val voiceQuery = VoiceQuery(draft, weather, score, wiki, news, hours, area)
                    if (voiceQuery.needsDetail(voiceQuery.localPosition && hasNearbyPermission(getApplication()))) {
                        notice = if (voiceQuery.localPosition) "Allow approximate location for this local search."
                            else "Which team? Include the team name in your question."
                        lookup = Lookup(chat.id, draft, true, weather, score, area)
                    } else startLookup(voiceQuery)
                    return
                }
                lookup = Lookup(chat.id, draft, spokenTurn, weather, score, area, native)
                return
            }
        }
        if (!localOnly && networkPolicy.offline) { notice = OFFLINE_NOTICE; return }
        if (!localOnly && state.provider.direct && (!hasKey || model.isBlank() || keyBusy)) {
            notice = "Open Online models to save your provider key and choose a model."
            return
        }
        val req = if (automatic && !localOnly) voiceRequest()
            else request()
        if (req == null || !req.authorized(localOnly, req)) {
            notice = "Check the model, address and prompt. Draft limit 12,000 characters. Total budget ${currentBudget().characters} characters."
            return
        }
        if (req.route == Route.WEBUI && !webReady) {
            notice = "Open Models and enter your Open WebUI key for this session."
            return
        }
        if (req.route.direct && state.freeOnly) {
            notice = "Direct pricing is unverified. Turn off Block unverified charges in Online models to continue."
            return
        }
        when {
            localOnly -> dispatch(null, spokenTurn)
            automatic && foreground && outboundWarnings(req.prompt).isNotEmpty() -> {
                // Voice grants never authorize sending flagged text without another review.
                notice = "Possible sensitive content in voice request. Review your draft before sending."
                clearContinuity()
            }
            automatic && foreground -> dispatch(req, true, voiceOnly = true)
            else -> { speakPending = spokenTurn; pending = req }
        }
    }

    fun dismiss() { pending = null; speakPending = false; lookup = null }

    internal fun saveFacts(
        lines: List<String>,
        project: String = pendingFactsProject,
        persona: String = pendingFactsPersona
    ) {
        if (!loaded || busy || temporary || lines.isEmpty()) return
        var next = state
        for (line in lines) {
            if (next.facts.size >= FACT_CAP) break
            if (next.hasMemory(line, project, persona)) continue
            next = runCatching { next.withFact(line, project = project, persona = persona, source = MemorySource.CHAT) }.getOrDefault(next)
        }
        pendingFacts = emptyList()
        if (next.facts.size == state.facts.size) {
            notice = "No new memory saved. Check scope, duplicates or available space."
            return
        }
        val added = next.facts.size - state.facts.size
        update(next.copy(useSummary = true))
        notice = "Saved $added to memory on this phone. Online chats do not directly receive saved facts."
    }

    private fun queueMemory(lines: List<String>) {
        if (temporary) return
        val project = chat.folder
        val persona = state.persona?.name.orEmpty()
        val found = lines.filterNot { state.hasMemory(it, project, persona) }.distinct().take(6)
        if (found.isEmpty()) {
            notice = "No new memory to save in this scope."
            return
        }
        pendingFactsProject = project
        pendingFactsPersona = persona
        pendingFacts = found
    }

    private fun offerMemory(text: String) {
        if (!localOnly || temporary) return
        val found = memoryCandidates(text)
        if (found.isNotEmpty()) queueMemory(found)
    }

    internal fun describeOnDevice(bytes: ByteArray, accept: (String) -> Unit) {
        if (!foreground || busy || importing || voice.capturing) return
        val source = chat.id
        importing = true
        viewModelScope.launch {
            try {
                val description = engines.describeLocally(bytes)
                if (foreground && source == chat.id) accept(description)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notice = "On-device description failed. Gemini Nano with image support must be installed. No cloud fallback."
            } finally { importing = false }
        }
    }

    internal fun describePhoto(jpeg: ByteArray, onText: (String) -> Unit) {
        if (!foreground || busy || keyBusy || listing || importing || localOnly || !state.provider.photoRequestSupported || !hasKey || model.isBlank() || state.freeOnly) {
            notice = "Photo description needs an online model and your key, with free-only mode off."
            return
        }
        val chosen = model
        val route = state.provider
        val host = serverHost
        importing = true
        viewModelScope.launch {
            try {
                val key = requireNotNull(providerKeys.read(route, host))
                check(foreground && chosen == model && route == state.provider && host == serverHost && !localOnly && !state.freeOnly)
                val text = engines.look(jpeg, chosen, key, route, host)
                onText(text)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notice = "The model did not describe the photo. Nothing was added."
            } finally { importing = false }
        }
    }

    internal var uploadedPrompt by mutableStateOf<Request?>(null)
        private set
    private var uploadDecision: CompletableDeferred<Boolean>? = null

    internal fun decideUpload(accept: Boolean) {
        val review = uploadedPrompt ?: return
        uploadDecision?.complete(accept && foreground && !localOnly && webReady &&
            review.origin == serverHost && review.model == model.trim())
    }

    private suspend fun awaitFilePrompt(req: Request): Boolean {
        val decision = CompletableDeferred<Boolean>()
        uploadDecision = decision
        uploadedPrompt = req
        return try { decision.await() }
        finally {
            if (uploadDecision === decision) {
                uploadedPrompt = null
                uploadDecision = null
            }
        }
    }

    fun confirm() {
        val approved = pending ?: return
        val speak = speakPending
        dismiss()
        if (foreground && !busy && !listing && !keyBusy && approved == request()) dispatch(approved, speak)
        else notice = "Request changed. Review it again."
    }

    internal fun reviewAsDraft(text: String) {
        if (temporary || busy || importing || attachment != null || draft.isNotBlank() ||
            text.isBlank() || text.length > 12000) return
        dismiss()
        clearContinuity()
        stopVoice()
        replace(chat.copy(draft = text))
        notice = "Review your draft before sending."
    }

    internal fun discardRecovery(item: InterruptedReply) {
        if (!temporary && !busy && !importing && item.thread == chat.id)
            update(state.finishReply(item.id))
    }

    private fun dispatch(approval: Request?, spokenTurn: Boolean = false, voiceOnly: Boolean = false) {
        val req = if (voiceOnly) {
            if (!foreground || !canAutoSendVoice(state.voice.voiceAutoSend, draft) || temporary || !spokenTurn || localOnly || attachment != null) return
            voiceRequest()
        } else request() ?: return
        if (!req.authorized(localOnly, approval)) return
        val selected = attachment
        if (selected != null && (!canAttach || selected.chatId != chat.id || selected.host != req.origin)) {
            attachment = null
            notice = "Chat or server changed. Select your file again."
            return
        }
        if (req.route == Route.WEBUI && !webReady) return
        if (req.route.direct && (!hasKey || keyBusy || state.freeOnly)) return
        val id = ++epoch
        val starting = chat
        attachment = null
        val speakOnCompletion = state.voice.readReplies && !temporary
        val spokenReply = spokenTurn && !temporary && selected == null
        val label = if (localOnly) localModelName(req.model) + " · device" else req.route.label + " · " + req.model + " · " + req.origin
        if (!localOnly && !temporary) update(state.copy(origin = req.origin, model = req.model))
        stopVoice()
        busy = true
        notice = ""
        partial = ""
        liveLabel = shortSource(label)
        liveAsk = starting.draft
        val checkpoint = if (temporary) null else InterruptedReply(
            java.util.UUID.randomUUID().toString(), starting.id, starting.draft, "", liveLabel)
        activeRecovery = checkpoint?.id
        val pendingChat = starting.copy(draft = "")
        if (checkpoint == null) replace(pendingChat)
        else update(state.copy(chats = state.chats.upsert(pendingChat), active = starting.id).checkpoint(checkpoint))
        record(when {
            localOnly -> "Device request"
            voiceOnly -> "Spoken question"
            else -> "Approved HTTPS request"
        })
        if (!localOnly) {
            val count = (approvedSends + 1).coerceAtMost(1_000_000)
            approvedSends = count
            viewModelScope.launch { runCatching { ledger.writeSends(count) } }
        }
        work = viewModelScope.launch {
            try {
                val token = when {
                    req.route == Route.WEBUI -> sessionKey
                    req.route.direct -> requireNotNull(providerKeys.read(req.route, req.origin))
                    else -> null
                }
                if (req.route != Route.DEVICE && (!foreground || req.route != state.provider ||
                        serverHost != req.origin || model.trim() != req.model || networkPolicy.offline || localOnly || (req.route.direct && state.freeOnly))) {
                    restoreAsk(starting)
                    notice = "Connection changed. Review the message again."
                    return@launch
                }
                var nextSave = 0L
                val output = pacedReply(state.appearance.reduceMotion, { text ->
                    if (epoch == id) {
                        partial = text
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (checkpoint != null && now >= nextSave && text.isNotBlank() && chat.id == starting.id) {
                            nextSave = now + 2000L
                            state = state.checkpoint(checkpoint.copy(fragment = text))
                            saves.trySend(state)
                        }
                    }
                }) { emit ->
                    engines.infer(req, localOnly, approval, token, selected,
                        approveAfterUpload = { awaitFilePrompt(req) },
                        onNanoStatus = { if (id == epoch) availability = it }, onPartial = emit)
                }
                ensureActive()
                if (epoch == id && starting.id == chat.id) {
                    val timing = engines.lastTiming
                    val turn = Turn(starting.draft, output, label + if (selected == null) "" else " · file request", timing?.totalMs ?: 0, timing?.firstTextMs ?: 0)
                    if (req.route != Route.DEVICE && !temporary && selected == null) {
                        val target = VoiceDestination(req.route, req.model, req.origin)
                        val prior = if (sharedThread == starting.id && sharedTarget == target) sharedTurns else emptyList()
                        sharedTurns = (prior + turn).takeLast(6)
                        sharedThread = starting.id
                        sharedTarget = target
                    }
                    val completed = starting.copy(turns = starting.turns + turn, draft = chat.draft)
                    if (checkpoint == null) replace(completed)
                    else update(state.finishReply(checkpoint.id).copy(
                        chats = state.chats.upsert(completed), active = completed.id))
                    partial = ""
                    liveAsk = ""
                    record("Response received")
                    if (localOnly) offerMemory(starting.draft)
                    if (foreground && (spokenReply || (speakOnCompletion && state.voice.readReplies)) && !voice.running) read(output)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: UploadDeclined) {
                if (epoch == id) {
                    restoreAsk(starting)
                    notice = "File uploaded. Message cancelled and draft restored."
                }
            } catch (e: LocalFailure) {
                if (epoch == id) {
                    restoreAsk(starting)
                    notice = e.reason + " Draft kept."
                }
            } catch (e: HttpFailure) {
                if (epoch == id) {
                    restoreAsk(starting)
                    notice = when (e.code) {
                        413 -> "File or request too large for the server. Use a smaller excerpt."
                        401, 403 -> if (req.route == Route.WEBUI) "Access denied. Check the Open WebUI key and server permissions."
                            else if (req.route.direct) "Access denied. Check your provider key and model permissions."
                            else "Server requires access. This connection sends no API key. Use an authorized private endpoint."
                        402 -> "Provider reports insufficient credits. Check billing or choose a free model."
                        429 -> "Rate limit reached. No automatic retry."
                        else -> "Server returned HTTP " + e.code + ". Check availability and price limits. Draft kept."
                    }
                }
            } catch (_: Exception) {
                if (epoch == id) {
                    restoreAsk(starting)
                    notice = if (req.route == Route.DEVICE)
                        "No local reply. Tap the model name and choose Download or import to try another offline model. Draft kept."
                    else if (req.route.direct) "Provider response incomplete. Check your connection or try a different AI. Your message may have reached the provider."
                    else "No complete answer. Check your server and model. The server may have received your request."
                    record("No complete response")
                }
            } finally {
                if (id == epoch) {
                    activeRecovery = null
                    busy = false
                    if (selected != null) notice = notice + " Check Open WebUI Files for retained uploads. Reattaching may create another copy."
                }
            }
        }
    }

    private fun keepFragment() {
        val item = state.interrupted.firstOrNull() ?: return
        if (!temporary && liveAsk.isNotBlank() && item.id == activeRecovery &&
            item.thread == chat.id && item.question == liveAsk && partial.isNotBlank()) {
            state = state.checkpoint(item.copy(fragment = partial))
            saves.trySend(state)
        }
    }

    private var activeRecovery: String? = null

    private fun restoreAsk(starting: Conversation) {
        keepFragment()
        if (chat.id == starting.id && liveAsk.isNotBlank() && chat.draft.isBlank()) replace(chat.copy(draft = liveAsk))
        liveAsk = ""
        partial = ""
    }

    fun stop() {
        stopVoice()
        dismiss()
        if (!busy) return
        decideUpload(false)
        keepFragment()
        activeRecovery = null
        val ask = liveAsk
        val thread = chat.id
        epoch++
        if (teamBusy) {
            teamStatus = "Stopped by you. Draft preserved."
            teamBusy = false
        }
        work?.cancel()
        engines.stop()
        busy = false
        if (ask.isNotBlank() && chat.id == thread && chat.draft.isBlank()) replace(chat.copy(draft = ask))
        liveAsk = ""
        partial = ""
        notice = if (localOnly) "Stopped. Your draft is preserved." else "Stopped waiting. The server may still finish."
        record("Stopped locally")
    }
    fun read(text: String) = voice.read(applyPronunciations(spokenText(text), state.voice.pronunciations), effectiveVoice())
    fun stopVoice() = voice.stop()
    override fun onCleared() {
        LiveCall.end()
        scans.discard()
        github.close()
        engines.close()
        voice.close()
        saves.close()
        widgetUpdates.close()
    }
}
