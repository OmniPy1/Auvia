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
    private val providerVaults = DIRECT_PROVIDERS.associate { it.id to SealedRecord(application, "prov_${it.id}_v1", "auvia.prov.${it.id}.v1") }
    internal var providerKeys by mutableStateOf<Map<String,String>>(emptyMap())
        private set
    internal var providerModels by mutableStateOf<Map<String,List<String>>>(emptyMap())
        private set
    internal var customEndpoints by mutableStateOf<List<CustomEndpoint>>(emptyList())
        private set
    internal var mcpServers by mutableStateOf<List<McpServer>>(emptyList())
        private set
    internal val google = GoogleSession(application, viewModelScope)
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
    internal var picture by mutableStateOf<PictureJob?>(null)
    internal var pictureBusy by mutableStateOf(false)
        private set
    internal var captureRequest by mutableStateOf("")
    internal fun reviewPicture(model: String, prompt: String) {
        if (pictureBusy) return
        if (!hasKey) {
            notice = "Add an OpenRouter key in Models first."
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
        if (pictureBusy || job.path.isNotBlank()) return
        pictureBusy = true
        viewModelScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    fetchImage(requireNotNull(vault.read()), job.model, job.prompt)
                }
                val name = java.util.UUID.randomUUID().toString() + ".png"
                val dir = java.io.File(getApplication<android.app.Application>().filesDir, "pictures")
                dir.mkdirs()
                val file = java.io.File(dir, name)
                file.writeBytes(bytes)
                if (!temporary) replace(chat.copy(turns = chat.turns + Turn(job.prompt.take(12000), "Saved on this phone: " + name, "On this phone")))
                picture = job.copy(path = file.absolutePath, status = "Saved in this chat and on this phone. OpenRouter charged your key.")
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                picture = job.copy(status = "Image was not created. The model, key, or price may have been rejected. Nothing was saved.")
            } finally {
                pictureBusy = false
            }
        }
    }
    internal var keyBusy by mutableStateOf(true)
        private set
    internal fun saveProviderKey(id: String, value: String) {
        val provider = providerOf(id) ?: return
        if (busy || keyBusy || listing) return
        if (value.isNotEmpty() && !validProviderKey(value)) {
            notice = "Key looks invalid."
            return
        }
        keyBusy = true
        dismiss()
        viewModelScope.launch {
            try {
                providerVaults[id]?.write(value)
                providerKeys = providerKeys + (id to value)
                if (value.isEmpty()) providerModels = providerModels - id
                notice = if (value.isEmpty()) "${provider.label} key removed." else ""
            } catch (_: Exception) {
                notice = "Could not save the key. Check device lock."
            } finally { keyBusy = false }
        viewModelScope.launch {
            val loaded = mutableMapOf<String,String>()
            providerVaults.forEach { (id, vault) ->
                runCatching { vault.read() }.getOrNull()?.takeIf { it.isNotBlank() }?.let { loaded[id] = it }
            }
            providerKeys = loaded
        }
        }
    }

    internal fun discoverProvider(provider: DirectProvider) {
        if (busy || listing || keyBusy) return
        val key = providerKeys[provider.id].takeIf { !it.isNullOrBlank() } ?: return
        listing = true
        viewModelScope.launch {
            try {
                val (names, _) = engines.providerModels(provider, key)
                providerModels = providerModels + (provider.id to names)
                notice = ""
            } catch (e: HttpFailure) {
                notice = "${provider.label} returned HTTP ${e.code}."
            } catch (_: Exception) {
                notice = "Could not list models from ${provider.label}."
            } finally { listing = false }
        }
    }

    internal fun saveCustomEndpoint(url: String, key: String) {
        if (busy || keyBusy || listing) return
        if (!validEndpointUrl(url) || !validProviderKey(key)) { notice = "Invalid URL or key."; return }
        customEndpoints = customEndpoints + CustomEndpoint(url, key, "Custom ${customEndpoints.size + 1}")
        notice = "Endpoint saved on this device."
    }

    internal fun saveMcpServer(url: String, token: String) {
        if (busy || keyBusy || listing) return
        if (!validEndpointUrl(url)) { notice = "Invalid MCP URL."; return }
        mcpServers = mcpServers + McpServer(url, token, "MCP ${mcpServers.size + 1}")
        notice = "MCP server saved on this device."
    }

    internal fun selectProviderModel(provider: DirectProvider, modelId: String) {
        if (busy || listing) return
        update(state.copy(provider = Route.DIRECT, origin = provider.host, model = modelId, localOnly = false))
        notice = ""
    }

    internal fun saveKey(value: String) {
        if (busy || keyBusy || listing || localOnly || state.provider != Route.ROUTER) return
        if (value.isNotEmpty() && !validRouterKey(value)) {
            notice = "Use an OpenRouter inference key, not a key from another provider."
            return
        }
        keyBusy = true
        dismiss()
        viewModelScope.launch {
            try {
                if (value.isNotEmpty()) engines.verifyKey(value)
                vault.write(value)
                hasKey = value.isNotEmpty()
                offers = emptyList()
                accountCatalog = false
                notice = if (hasKey) "" else "Key removed from this device."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: HttpFailure) {
                notice = if (error.code == 401 || error.code == 403) "Key rejected. Check your OpenRouter key."
                    else "OpenRouter returned HTTP " + error.code + ". Key not saved."
                return@launch
            } catch (_: Exception) {
                notice = "Could not verify or change the key. Check your connection and device lock."
                return@launch
            } finally { keyBusy = false }
        viewModelScope.launch {
            val loaded = mutableMapOf<String,String>()
            providerVaults.forEach { (id, vault) ->
                runCatching { vault.read() }.getOrNull()?.takeIf { it.isNotBlank() }?.let { loaded[id] = it }
            }
            providerKeys = loaded
        }
            if (hasKey && !localOnly && state.provider == Route.ROUTER) discoverForAccount()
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
    fun finishIntro() {
        if (introduced) return
        openedFromSetup = true
        introduced = true
        viewModelScope.launch { runCatching { ledger.markIntroduced() } }
    }

    init {
        viewModelScope.launch(Dispatchers.IO) { runCatching { scans.removeAbandoned() } }
        viewModelScope.launch {
            try { hasKey = !vault.read().isNullOrEmpty() }
            catch (_: Exception) { notice = "Could not read the OpenRouter key. Save a replacement before use." }
            finally { keyBusy = false }
        viewModelScope.launch {
            val loaded = mutableMapOf<String,String>()
            providerVaults.forEach { (id, vault) ->
                runCatching { vault.read() }.getOrNull()?.takeIf { it.isNotBlank() }?.let { loaded[id] = it }
            }
            providerKeys = loaded
        }
        }
        viewModelScope.launch {
            try {
                state = store.load().let {
                    if (it.provider != Route.ROUTER && it.origin.isBlank() && it.model.isBlank())
                        it.copy(provider = Route.ROUTER, origin = ROUTER_HOST) else it
                }
                runCatching { deviceModels.scan() }
                origin = if (state.provider == Route.ROUTER) ROUTER_HOST else state.origin
                model = state.model
                introduced = ledger.introduced()
                approvedSends = ledger.sends()
                storage = ""
                loaded = true
                writeBrief(getApplication(), state)
                restoreAlarms(getApplication())
            } catch (_: Exception) {
                storage = "Unable to open your encrypted workspace. No data was overwritten. Unlock this device and reopen Auvia."
                return@launch
            }
            for (snapshot in saves) {
                try {
                    store.save(snapshot)
                    if (state == snapshot) storage = ""
                    ShortcutWidget.publish(getApplication(), snapshot.chats)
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
        val current = snapshot.chats.map { it.folder }.toSet()
        state = snapshot.copy(projectBriefs = snapshot.projectBriefs.filterKeys { it in current })
        storage = "Saving locally…"
        saves.trySend(state)
        runCatching { writeBrief(getApplication(), state) }
    }

    fun flush() {
        if (saveDraft?.isActive == true) update(state)
    }

    fun setLocal(on: Boolean) {
        if (busy || listing) return
        dismiss()
        if (on) attachment = null
        update(state.copy(localOnly = on))
        // Keep a configured private connection intact. Empty legacy setups go straight to the key flow.
        if (!on && state.provider != Route.ROUTER && origin.isBlank() && model.isBlank()) {
            switchProtocol(Route.ROUTER)
        }
    }

    internal fun selectOffer(id: String) {
        if (busy || listing || keyBusy || localOnly || state.provider != Route.ROUTER) return
        if (offers.none { it.id == id && it.allowed(state.freeOnly) }) return
        dismiss()
        model = id
        if (!temporary) update(state.copy(model = id, origin = ROUTER_HOST))
    }

    fun switchProtocol(route: Route) {
        if (route == Route.DEVICE || route == state.provider || busy || listing || localOnly || (keyBusy && state.provider == Route.ROUTER)) return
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
    private fun discoverModels(forAccount: Boolean, review: Request? = null, spoken: Boolean = false) {
        if (busy || listing || localOnly || (keyBusy && state.provider == Route.ROUTER)) return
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
                    if (review != null) {
                        when {
                            review != request() || localOnly || !foreground -> notice = "Review the request again."
                            offers.none { it.id == review.model } -> notice = "This model is unavailable. Pick another in Online models."
                            state.freeOnly && offers.none { it.id == review.model && it.free } ->
                                notice = "Free-only mode blocked this model. Choose a free listing."
                            else -> { speakPending = spoken; pending = review }
                        }
                    }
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

    internal var lookup by mutableStateOf<Lookup?>(null)
        private set
    internal var pendingPhone by mutableStateOf<PhoneDraft?>(null)
        private set
    internal var pendingFacts by mutableStateOf<List<String>>(emptyList())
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

    internal fun searchWeb(item: Lookup, reviewed: Offer) {
        if (!currentLookup(item) || item.weather != null || item.score != null || localOnly || state.provider != Route.ROUTER ||
            keyBusy || !hasKey || listing || reviewed.id != model || reviewed !in offers ||
            !reviewed.allowed(state.freeOnly, search = true)) return
        val starting = chat
        dismiss()
        stopVoice()
        val id = ++epoch
        busy = true
        notice = ""
        partial = ""
        record("Approved web search")
        work = viewModelScope.launch {
            try {
                val result = engines.search(item.question, reviewed, requireNotNull(vault.read()))
                ensureActive()
                if (id == epoch && chat.id == starting.id && sameAsk(draft, item.question)) {
                    val label = WEB_LABEL + reviewed.id + " · " + java.time.Instant.now() + " · " + result.charge
                    val turn = Turn(starting.draft, result.render(), label)
                    replace(starting.copy(turns = starting.turns + turn, draft = ""))
                    record("Web search · " + result.charge)
                    if (foreground && !temporary && (item.spoken || state.voice.readReplies) && !voice.running) read(result.answer)
                }
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) {
                if (id == epoch) notice = "No complete search with sources. Your draft is intact. Charges may apply. Try the browser option."
            } finally { if (id == epoch) busy = false }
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
        work = viewModelScope.launch {
            try {
                val answer = Weather.forecast(place, query.day)
                withContext(Dispatchers.IO) { ForecastBoard.remember(getApplication(), place, answer) }
                ensureActive()
                if (id == epoch && chat.id == starting.id && sameAsk(draft, item.question)) {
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
                if (id == epoch) busy = false
            }
        }
    }

    internal fun readWiki(item: Lookup) {
        if (!currentLookup(item) || item.weather != null) return
        val topic = wikiTopic(item.question) ?: return
        dismiss()
        stopVoice()
        val id = ++epoch
        val starting = chat
        busy = true
        partial = ""
        notice = ""
        work = viewModelScope.launch {
            try {
                val answer = Wiki.summary(topic)
                ensureActive()
                if (id == epoch && chat.id == starting.id && sameAsk(draft, item.question)) {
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
                if (id == epoch) busy = false
            }
        }
    }

    internal fun readNews(item: Lookup) {
        if (!currentLookup(item) || item.weather != null || !newsBrief(item.question)) return
        dismiss()
        stopVoice()
        val id = ++epoch
        val starting = chat
        busy = true
        partial = ""
        notice = ""
        work = viewModelScope.launch {
            try {
                val answer = News.today()
                ensureActive()
                if (id == epoch && chat.id == starting.id && sameAsk(draft, item.question)) {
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
                if (id == epoch) busy = false
            }
        }
    }

    internal fun readHours(item: Lookup) {
        if (!currentLookup(item) || item.weather != null) return
        val place = hoursPlace(item.question) ?: return
        dismiss()
        stopVoice()
        val id = ++epoch
        val starting = chat
        busy = true
        partial = ""
        notice = ""
        work = viewModelScope.launch {
            try {
                val answer = Hours.lookup(place)
                ensureActive()
                if (id == epoch && chat.id == starting.id && sameAsk(draft, item.question)) {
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
                if (id == epoch) busy = false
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
        work = viewModelScope.launch {
            try {
                val answer = Scores.latest(safe)
                ensureActive()
                if (id == epoch && chat.id == starting.id && sameAsk(draft, item.question)) {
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
                if (id == epoch) busy = false
            }
        }
    }

    internal fun clearPhone() { pendingPhone = null }

    fun prepare(spokenTurn: Boolean = false, skipLookup: Boolean = false) {
        if (busy || listing || importing || !loaded || voice.capturing) return
        if (!temporary && state.chats.sumOf { c -> c.turns.sumOf { it.question.length + it.answer.length } + c.draft.length } > 2000000) {
            notice = "The encrypted workspace is full. Export and remove older conversations before continuing."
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
                    pendingFacts = lines
                    return
                }
            }
            val asked = toolInput(draft)
            val weather = weatherQuery(draft) ?: weatherQuery(asked)
            val wiki = if (weather == null) wikiTopic(draft) ?: wikiTopic(asked) else null
            val news = weather == null && wiki == null && (newsBrief(draft) || newsBrief(asked))
            val hours = if (weather == null && wiki == null && !news) hoursPlace(draft) ?: hoursPlace(asked) else null
            val score = if (weather == null && wiki == null && !news && hours == null) scoreQuery(draft) ?: scoreQuery(asked) else null
            if (weather != null || score != null || wiki != null || news || hours != null || isWebLookup(draft)) {
                dismiss()
                stopVoice()
                lookup = Lookup(chat.id, draft, spokenTurn, weather, score)
                return
            }
        }
        if (!localOnly && state.provider != Route.ROUTER) {
            notice = "Online chat uses an API key on this phone. Open Models and choose Use an API key."
            return
        }
        if (!localOnly && state.provider == Route.ROUTER && (!hasKey || model.isBlank() || keyBusy)) {
            notice = "Open Online models to connect your key and choose an AI."
            return
        }
        val req = request()
        if (req == null || !req.authorized(localOnly, req)) {
            notice = "Check the model, HTTPS origin and prompt. Your message plus style must fit 12,000 characters."
            return
        }
        if (req.route == Route.WEBUI && !webReady) {
            notice = "Open Models and enter your Open WebUI key for this session."
            return
        }
        if (req.route == Route.ROUTER && offers.none { it.id == req.model }) {
            // A cold start has no price data. Refresh before review, never submit here.
            discoverModels(true, req, spokenTurn)
            return
        }
        if (req.route == Route.ROUTER && state.freeOnly && offers.none { it.id == req.model && it.free }) {
            notice = "Free-only mode blocked this model. Choose a free listing."
            return
        }
        if (localOnly) dispatch(null, spokenTurn) else { speakPending = spokenTurn; pending = req }
    }

    fun dismiss() { pending = null; speakPending = false; lookup = null }

    internal fun saveFacts(lines: List<String>) {
        if (!loaded || busy || lines.isEmpty()) return
        var next = state
        for (line in lines) {
            if (next.facts.size >= FACT_CAP) break
            if (next.facts.any { it.text.equals(line, true) }) continue
            next = runCatching { next.withFact(line) }.getOrDefault(next)
        }
        if (next.summary.isNotBlank() || next.facts.isNotEmpty()) next = next.copy(useSummary = true)
        update(next)
        pendingFacts = emptyList()
        notice = "Saved to memory on this phone. Online chats do not receive it."
    }

    private fun offerMemory(text: String) {
        if (!localOnly || temporary) return
        val found = memoryCandidates(text).filter { line -> state.facts.none { it.text.equals(line, true) } }
        if (found.isNotEmpty()) pendingFacts = found
    }

    internal fun describePhoto(jpeg: ByteArray, onText: (String) -> Unit) {
        if (busy || importing || localOnly || state.provider != Route.ROUTER || !hasKey || model.isBlank() || state.freeOnly) {
            notice = "Photo description needs an online model and your key, with free-only mode off."
            return
        }
        val chosen = model
        importing = true
        viewModelScope.launch {
            try {
                val key = withContext(Dispatchers.IO) { vault.read() } ?: error("missing key")
                val text = engines.look(jpeg, chosen, key)
                onText(text)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notice = "The model did not describe the photo. Nothing was added."
            } finally { importing = false }
        }
    }

    fun confirm() {
        val approved = pending ?: return
        val speak = speakPending
        dismiss()
        if (!busy && approved == request()) dispatch(approved, speak)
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
        if (offer != null && !offer.allowed(state.freeOnly)) {
            notice = "Free-only mode blocked this model."
            return
        }
        val id = ++epoch
        val starting = chat
        attachment = null
        val speakOnCompletion = state.voice.readReplies && !temporary
        val spokenReply = spokenTurn && !temporary && selected == null
        val label = if (localOnly) localName + " · device" else req.route.label + " · " + req.model + " · " + req.origin
        if (!localOnly && !temporary) update(state.copy(origin = req.origin, model = req.model))
        stopVoice()
        busy = true
        notice = ""
        partial = ""
        liveAsk = starting.draft
        if (chat.id == starting.id && chat.draft == starting.draft) replace(starting.copy(draft = ""))
        record(if (localOnly) "Device request" else "Approved HTTPS request")
        if (!localOnly) {
            val count = (approvedSends + 1).coerceAtMost(1_000_000)
            approvedSends = count
            viewModelScope.launch { runCatching { ledger.writeSends(count) } }
        }
        work = viewModelScope.launch {
            try {
                val token = when (req.route) {
                    Route.WEBUI -> sessionKey
                    Route.ROUTER -> vault.read()
                    Route.DIRECT -> providerKeys[DIRECT_PROVIDERS.find { it.host == req.origin }?.id].takeIf { !it.isNullOrBlank() }
                    else -> null
                }
                val output = engines.infer(req, localOnly, approval, offer, token, selected) { text ->
                    if (epoch == id) partial = text
                }
                ensureActive()
                if (epoch == id && starting.id == chat.id) {
                    val timing = engines.lastTiming
                    val turn = Turn(starting.draft, output, label + if (selected == null) "" else " · file request", timing?.totalMs ?: 0, timing?.firstTextMs ?: 0)
                    replace(starting.copy(turns = starting.turns + turn, draft = if (chat.id == starting.id) chat.draft else ""))
                    partial = ""
                    liveAsk = ""
                    record("Response received")
                    if (!temporary) runCatching {
                        java.io.File(getApplication<android.app.Application>().filesDir, "auvia-last.txt").writeText(output.take(500))
                    }
                    if (localOnly) offerMemory(starting.draft)
                    if (foreground && (spokenReply || (speakOnCompletion && state.voice.readReplies)) && !voice.running) read(output)
                }
            } catch (e: CancellationException) {
                throw e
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
                            else if (req.route == Route.ROUTER) "Access denied. Check your OpenRouter key and model permissions."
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
                    else if (req.route == Route.ROUTER) "OpenRouter didn’t finish. Check your connection or try a different AI. Your message may have reached the provider."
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

    private fun restoreAsk(starting: Conversation) {
        if (chat.id == starting.id && liveAsk.isNotBlank() && chat.draft.isBlank()) replace(chat.copy(draft = liveAsk))
        liveAsk = ""
        partial = ""
    }

    fun stop() {
        stopVoice()
        dismiss()
        if (!busy) return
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
