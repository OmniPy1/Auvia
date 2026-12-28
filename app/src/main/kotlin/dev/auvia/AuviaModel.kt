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
    private val engines = Engines(application)
    internal val deviceModels = DeviceModels(application, viewModelScope)
    val localName get() = if (state.weightId.isEmpty()) "Gemini Nano"
        else deviceModels.installed.find { it.id == state.weightId }?.name ?: "Missing model"
    val localStatus get() = if (state.weightId.isEmpty()) availability
        else if (deviceModels.installed.any { it.id == state.weightId }) "Ready" else "Import again"
    private fun deviceRequest(text: String) = Request(Route.DEVICE, "", state.weightId.ifEmpty { "Gemini Nano" }, text)
    fun useDevice(id: String) {
        if (busy || listing || !loaded || importing) return
        if (id.isNotEmpty() && deviceModels.installed.none { it.id == id }) return
        dismiss()
        attachment = null
        if (state.weightId != id) benchmark.clear()
        update(state.copy(localOnly = true, weightId = id))
        notice = ""
        deviceModels.status = ""
    }
    internal fun installDevice(item: DownloadModel?, file: android.net.Uri?) {
        if (busy || listing || !localOnly || importing) return
        deviceModels.install(item, file) { id ->
            if (localOnly && !busy && !listing && !importing) {
                useDevice(id)
                deviceModels.status = localName + " is ready for offline chat."
            } else deviceModels.status = "Installed. Select it under Models."
        }
    }
    private val vault = SealedRecord(application,"router_key_v1","auvia.router.v1")
    internal var attachment by mutableStateOf<WholeFile?>(null)
    private var sessionKey by mutableStateOf("")
    private var keyHost by mutableStateOf("")
    internal val serverHost get() = origin.trim().trimEnd('/')
    internal val webReady get() = state.provider == Route.WEBUI && sessionKey.isNotBlank() && keyHost == serverHost
    internal val canAttach get() = !localOnly && webReady && !temporary
    internal fun bindWebKey(key: String) {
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
    internal var offers by mutableStateOf(emptyList<Offer>())
        private set
    internal var hasKey by mutableStateOf(false)
        private set
    internal var keyBusy by mutableStateOf(true)
        private set
    internal fun saveKey(value: String) {
        if (busy || keyBusy || listing || localOnly || state.provider != Route.ROUTER) return
        if (value.isNotEmpty() && (value.length !in 12..512 || !value.all { it.code in 33..126 })) {
            notice = "Check your OpenRouter key. Spaces are not allowed."
            return
        }
        keyBusy = true
        dismiss()
        viewModelScope.launch {
            try {
                vault.write(value)
                hasKey = value.isNotEmpty()
                if (accountCatalog) offers = emptyList()
                accountCatalog = false
                notice = if (hasKey) "Key saved. Access is checked on an approved request." else "Key removed from this device."
            } catch (_: Exception) {
                notice = "Could not change the saved key."
            } finally { keyBusy = false }
        }
    }
    internal val scans = ScanSession(application)
    internal val profile = LocalProfile(application, viewModelScope)
    internal var foreground by mutableStateOf(false)
    val github = GitHubAccounts(application, viewModelScope)
    val benchmark = BenchmarkSession()
    fun startBenchmark() {
        if (!loaded || busy || importing || listing || probing || benchmark.running ||
            voice.capturing || !localOnly || localStatus != "Ready") return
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
    var model by mutableStateOf("")
    internal var descriptions by mutableStateOf(emptyMap<String,String>())
        private set
    var models by mutableStateOf(emptyList<String>())
        private set
    var listing by mutableStateOf(false)
        private set
    var partial by mutableStateOf("")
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

    init {
        viewModelScope.launch(Dispatchers.IO) { runCatching { scans.removeAbandoned() } }
        viewModelScope.launch {
            try { hasKey = !vault.read().isNullOrEmpty() }
            catch (_: Exception) { notice = "Could not read the OpenRouter key. Save a replacement before use." }
            finally { keyBusy = false }
        }
        viewModelScope.launch {
            try {
                state = store.load()
                runCatching { deviceModels.scan() }
                origin = if (state.provider == Route.ROUTER) ROUTER_HOST else state.origin
                model = state.model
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
        saveDraft?.cancel()
        state = snapshot
        storage = "Saving locally…"
        saves.trySend(snapshot)
    }

    fun flush() {
        if (saveDraft?.isActive == true) update(state)
    }

    fun setLocal(on: Boolean) {
        if (busy || listing) return
        dismiss()
        if (on) attachment = null
        update(state.copy(localOnly = on))
    }

    fun switchProtocol(route: Route) {
        if (route == Route.DEVICE || route == state.provider || busy || listing || localOnly) return
        changeOrigin(if (route == Route.ROUTER) ROUTER_HOST else "")
        update(state.copy(provider = route, model = "", origin = origin))
    }

    fun changeOrigin(text: String) {
        attachment = null
        sessionKey = ""
        keyHost = ""
        offers = emptyList()
        origin = text
        model = ""
        descriptions = emptyMap()
        models = emptyList()
        dismiss()
    }

    internal var accountCatalog by mutableStateOf(false)
        private set
    fun discover() = discoverModels(false)
    fun discoverForAccount() {
        if (!keyBusy && hasKey && state.provider == Route.ROUTER) discoverModels(true)
    }
    private fun discoverModels(forAccount: Boolean) {
        if (busy || listing || localOnly) return
        if (state.provider == Route.WEBUI && !webReady) { notice = "Enter the Open WebUI session key."; return }
        val host = origin.trim().trimEnd('/')
        if (!validOrigin(host)) { notice = "Enter an HTTPS origin without a path or credentials."; return }
        dismiss()
        listing = true
        descriptions = emptyMap()
        models = emptyList()
        offers = emptyList()
        viewModelScope.launch {
            try {
                if (state.provider == Route.ROUTER) {
                    offers = engines.market(if (forAccount) requireNotNull(vault.read()) else null)
                    accountCatalog = forAccount
                    notice = if (offers.isEmpty()) "No compatible priced text models found." else ""
                    return@launch
                }
                val (found, metadata) = engines.models(host, state.provider, if (webReady) sessionKey else null)
                if (host == origin.trim().trimEnd('/')) {
                    descriptions = metadata
                    models = found
                    notice = if (found.isEmpty()) "No compatible server models found." else ""
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                notice = if (forAccount) "Could not load account models. Check OpenRouter access and your key."
                    else if (state.provider == Route.ROUTER) "Can’t load OpenRouter’s public catalog. Check your connection and retry."
                    else "Couldn’t list models. Check the server address, certificate and access to " + state.provider.catalogPath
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

    fun window(): ContextWindow? = runCatching {
        contextWindow(chat, chatStyle(), useHistory)
    }.getOrNull()

    private fun request(): Request? {
        val prompt = window()?.prompt ?: return null
        return if (localOnly) deviceRequest(prompt)
        else Request(state.provider, serverHost, model.trim(), prompt, attachment?.nonce)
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

    fun clearTeam() {
        if (!teamBusy) {
            teamStatus = ""
            findings = emptyList()
        }
    }

    fun runSpecialists(members: List<Specialist>) {
        if (!loaded || busy || temporary || importing || probing || voice.capturing ||
            !state.agents.containsAll(members) ||
            !teamReady(localOnly,localStatus,draft,members.size,state.synthesize,state.callLimit)) return
        val plan = TeamPlan(draft, members.toList(), state.synthesize, state.callLimit)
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
                        check(epoch == id && localOnly)
                        engines.infer(deviceRequest(prompt),true,null)
                    }, { label -> if (epoch == id) teamStatus = label })
                }
                if (id == epoch) {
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

    fun prepare(spokenTurn: Boolean = false) {
        if (busy || listing || importing || !loaded || voice.capturing) return
        val req = request()
        if (req == null || !req.authorized(localOnly, req)) {
            notice = "Check the model, HTTPS origin and prompt. Your message plus style must fit 12,000 characters."
            return
        }
        if (req.route == Route.WEBUI && !webReady) {
            notice = "Open Models and enter your Open WebUI key for this session."
            return
        }
        if (req.route == Route.ROUTER && (keyBusy || !hasKey || offers.none { it.id == req.model })) {
            notice = "Open Models, save an OpenRouter key and select a model from a refreshed catalog."
            return
        }
        if (!temporary && state.chats.sumOf { c -> c.turns.sumOf { it.question.length + it.answer.length } + c.draft.length } > 2000000) {
            notice = "The encrypted workspace is full. Export and remove older conversations before continuing."
            return
        }
        if (localOnly) dispatch(null, spokenTurn) else pending = req
    }

    fun dismiss() { pending = null }
    fun confirm() {
        val approved = pending ?: return
        pending = null
        if (!busy && approved == request()) dispatch(approved)
        else notice = "Request changed. Review it again."
    }

    private fun dispatch(approval: Request?, spokenTurn: Boolean = false) {
        val req = request() ?: return
        if (!req.authorized(localOnly, approval)) return
        val selected = attachment
        if (selected != null && (!canAttach || selected.chatId != chat.id || selected.host != req.origin)) {
            attachment = null
            notice = "Chat or server changed. Select your file again."
            return
        }
        if (req.route == Route.WEBUI && !webReady) return
        val offer = if (req.route == Route.ROUTER) offers.find { it.id == req.model } ?: return else null
        val id = ++epoch
        val starting = chat
        attachment = null
        val speakOnCompletion = state.voice.readReplies && !temporary
        val spokenReply = spokenTurn && localOnly && !temporary && selected == null
        val label = if (localOnly) localName + " · device" else req.route.label + " · " + req.model + " · " + req.origin
        if (!localOnly && !temporary) update(state.copy(origin = req.origin, model = req.model))
        stopVoice()
        busy = true
        notice = ""
        partial = ""
        record(if (localOnly) "Device request" else "Approved HTTPS request")
        work = viewModelScope.launch {
            try {
                val token = when (req.route) {
                    Route.WEBUI -> sessionKey
                    Route.ROUTER -> vault.read()
                    else -> null
                }
                val output = engines.infer(req, localOnly, approval, offer, token, selected) { text ->
                    if (epoch == id) partial = text
                }
                ensureActive()
                if (epoch == id && starting.id == chat.id) {
                    val timing = engines.lastTiming
                    val turn = Turn(starting.draft, output, label + if (selected == null) "" else " · file request", timing?.totalMs ?: 0, timing?.firstTextMs ?: 0)
                    replace(starting.copy(turns = starting.turns + turn, draft = ""))
                    partial = ""
                    record("Response received")
                    if (foreground && (spokenReply || (speakOnCompletion && state.voice.readReplies)) && !voice.running) read(output)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: LocalFailure) {
                if (epoch == id) notice = e.reason + " Draft kept."
            } catch (e: HttpFailure) {
                if (epoch == id) notice = when (e.code) {
                    413 -> "File or request too large for the server. Use a smaller excerpt."
                    401, 403 -> if (req.route == Route.WEBUI) "Access denied. Check the Open WebUI key and server permissions."
                        else if (req.route == Route.ROUTER) "Access denied. Check your OpenRouter key and model permissions."
                        else "Server requires access. This connection sends no API key. Use an authorized private endpoint."
                    402 -> "Provider reports insufficient credits. Check billing or choose a free model."
                    429 -> "Rate limit reached. No automatic retry."
                    else -> "Server returned HTTP " + e.code + ". Check availability and price limits. Draft kept."
                }
            } catch (_: Exception) {
                if (epoch == id) {
                    notice = if (req.route == Route.DEVICE)
                        "No local reply. Tap the model name and choose Download or import to try another offline model. Draft kept."
                    else "No complete answer. Check your server and model. The server may have received your request."
                    record("No complete response")
                }
            } finally {
                if (id == epoch) {
                    busy = false
                    if (selected != null) notice = notice + " Check Open WebUI Files for retained uploads. Reattaching may create another copy."
                }
            }
        }
    }

    fun stop() {
        stopVoice()
        dismiss()
        if (!busy) return
        epoch++
        if (teamBusy) {
            teamStatus = "Stopped by you. Draft preserved."
            teamBusy = false
        }
        work?.cancel()
        engines.stop()
        busy = false
        notice = if (localOnly) "Stopped. Your draft is preserved." else "Stopped waiting. The server may still finish."
        record("Stopped locally")
    }
    fun read(text: String) = voice.read(text, effectiveVoice())
    fun stopVoice() = voice.stop()
    override fun onCleared() {
        scans.discard()
        github.close()
        engines.close()
        voice.close()
        saves.close()
    }
}
