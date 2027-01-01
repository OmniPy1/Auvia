package dev.auvia

import org.json.JSONArray
import org.json.JSONObject

data class Workspace(
    val chats: List<Conversation> = emptyList(),
    val notes: List<String> = emptyList(),
    val palette: Int = Finish.MIDNIGHT.tint,
    val black: Boolean = false,
    val events: List<String> = emptyList(),
    val appearance: Appearance = Appearance(),
    val voice: VoicePrefs = VoicePrefs(),
    val active: String = "",
    val personas: List<Persona> = emptyList(),
    val chosen: String = "",
    val localOnly: Boolean = true,
    val weightId: String = "",
    val origin: String = "",
    val model: String = "",
    val agents: List<Specialist> = emptyList(),
    val callLimit: Int = 3,
    val synthesize: Boolean = true,
    val recipes: List<SkillRecipe> = emptyList(),
    val dock: DockPrefs = DockPrefs(),
    val summary: String = "",
    val useSummary: Boolean = false,
    val provider: Route = Route.OLLAMA,
    val directModels: Map<String, String> = emptyMap(),
    val customHost: String = "",
    val freeOnly: Boolean = false,
    val favorites: List<String> = emptyList(),
    val projectBriefs: Map<String,String> = emptyMap(),
    val styles: Map<String,String> = emptyMap(),
    val facts: List<MemoryFact> = emptyList(),
    val notePast: List<String> = emptyList(),
    val morningHour: Int = -1,
    val autoLocalModel: Boolean = false,
    val noteRevisions: List<NoteRevisions> = emptyList(),
    val projectKnowledge: List<ProjectKnowledgeItem> = emptyList(),
    val reasoning: ReasoningLevel = ReasoningLevel.DEFAULT,
    val reasoningByModel: Map<String, ReasoningLevel> = emptyMap(),
    val replyPresets: Map<String, ReplyPreset> = emptyMap(),
    val interrupted: List<InterruptedReply> = emptyList(),
    val modState: String = ""
) {
    internal fun activeReasoningKey(): String = if (localOnly) reasoningPreferenceKey(Route.DEVICE, "",
        if (autoLocalModel) "@auto" else weightId.ifBlank { "Gemini Nano" })
        else reasoningPreferenceKey(provider, origin, model)

    internal fun reasoningFor(key: String, levels: List<ReasoningLevel>): ReasoningLevel =
        reasoningByModel[key]?.takeIf { it in levels } ?: ReasoningLevel.DEFAULT

    internal fun withReasoning(key: String, level: ReasoningLevel): Workspace {
        val updated = reasoningByModel.toMutableMap().apply {
            remove(key)
            if (level != ReasoningLevel.DEFAULT) put(key, level)
        }
        return copy(reasoning = ReasoningLevel.DEFAULT,
            reasoningByModel = updated.entries.toList().takeLast(256).associate { it.key to it.value })
    }

    val persona get() = personas.firstOrNull { it.name == chosen }
    fun encode(): String = JSONObject().put("version", 13).put("modState", modState).put("styles",JSONObject(styles)).put("provider",provider.name).put("dock", dock.encode())
        .put("directModels", JSONObject(directModels)).put("customHost",customHost)
        .put("freeOnly",freeOnly).put("favorites",JSONArray(favorites)).put("briefs",JSONObject(projectBriefs))
        .put("summary",summary).put("useSummary",useSummary)
        .put("facts", JSONArray().apply { facts.forEach { put(it.memoryRow()) } })
        .put("morningHour", morningHour).put("autoLocalModel", autoLocalModel)
        .put("reasoning", reasoning.name)
        .put("interrupted", JSONArray().apply {
            interrupted.filter { item -> chats.any { it.id == item.thread } }.take(8).forEach {
                put(JSONArray(listOf(it.id, it.thread, it.question, it.fragment, it.source)))
            }
        })
        .put("replyPresets", JSONObject(replyPresets.mapValues { it.value.name }))
        .put("reasoningByModel", JSONObject(reasoningByModel.mapValues { it.value.name }))
        .put("notePast", JSONArray(notePast))
        .put("noteRevisions", JSONArray().apply { noteRevisions.forEach { put(it.encode()) } })
        .put("projectKnowledge", JSONArray().apply { projectKnowledge.forEach { put(it.row()) } })
        .put("chats", JSONArray().apply {
            chats.forEach { c ->
                put(JSONObject().put("id", c.id).put("title", c.title).put("folder", c.folder)
                    .put("draft", c.draft).put("pinned", c.pinned)
                    .put("turns", JSONArray().apply {
                        c.turns.forEach { t -> put(JSONArray(listOf(t.question, t.answer, t.via, t.milliseconds, t.firstTextMs))) }
                    }))
            }
        }).put("notes", JSONArray(notes)).put("palette", palette).put("black", black)
        .put("events", JSONArray(events)).put("appearance", appearance.encode()).put("voice", voice.encode())
        .put("personas", JSONArray().apply {
            personas.forEach { put(JSONArray(listOf(it.name, it.greeting, it.style))) }
        }).put("chosen", chosen).put("active", active).put("localOnly", localOnly).put("weightId", weightId)
        .put("origin", origin).put("model", model)
        .put("agents", JSONArray().apply { agents.forEach { put(JSONArray(listOf(it.name, it.instructions))) } })
        .put("callLimit", callLimit).put("synthesize", synthesize)
        .put("recipes", JSONArray().apply { recipes.forEach { put(it.encode()) } }).toString()

    companion object {
        fun decode(data: String): Workspace {
            val json = JSONObject(data)
            val version = json.getInt("version")
            require(version in 1..13)
            fun strings(name: String) = json.getJSONArray(name).let { a -> List(a.length()) { a.getString(it) } }
            fun turn(a: JSONArray) = Turn(a.getString(0), a.getString(1), a.getString(2), a.optLong(3), a.optLong(4))
            val common = Workspace(modState = json.optString("modState").takeIf { it.length <= 8192 }.orEmpty(), notes = strings("notes"),
                palette = json.getInt("palette").also { require(it in 0..5) },
                black = json.getBoolean("black"), events = strings("events"))
            if (version == 1) {
                val a = json.getJSONArray("turns")
                return common.copy(chats = List(a.length()) { i ->
                    Conversation(id = "legacy-" + i, turns = listOf(turn(a.getJSONArray(i))))
                })
            }
            val agents = if (version >= 3) json.getJSONArray("agents") else JSONArray()
            val recipes = if (version >= 3) json.getJSONArray("recipes") else JSONArray()
            val people = json.getJSONArray("personas")
            val chats = json.getJSONArray("chats")
            val decoded = List(chats.length()) { i ->
                val item = chats.getJSONObject(i)
                val turns = item.getJSONArray("turns")
                Conversation(item.getString("id"), List(turns.length()) { j -> turn(turns.getJSONArray(j)) },
                    item.getString("title"), item.getString("folder"), item.getBoolean("pinned"), item.getString("draft"))
            }
            require(decoded.map { it.id }.distinct().size == decoded.size)
            val previous = json.optString("provider")
            val direct = if (previous == "DIRECT") Route.entries.firstOrNull {
                it != Route.OPENROUTER && it.fixedOrigin.isNotEmpty() && it.fixedOrigin == json.optString("origin")
            } else null
            val retired = version >= 6 && (previous == "ROUTER" || (previous == "DIRECT" && direct == null))
            val saved = json.optJSONObject("directModels")
            val recovered = json.optJSONArray("interrupted")?.let { rows ->
                (0 until minOf(rows.length(), 8)).mapNotNull { index ->
                    val row = rows.optJSONArray(index) ?: return@mapNotNull null
                    InterruptedReply(row.optString(0), row.optString(1), row.optString(2),
                        row.optString(3), row.optString(4)).takeIf { entry ->
                        entry.id.isNotBlank() && entry.question.length in 1..12000 &&
                            entry.fragment.length <= 32000 && decoded.any { it.id == entry.thread }
                    }
                }.distinctBy { it.id }
            }.orEmpty()
            val restored = common.copy(chats = decoded, interrupted = recovered, active = json.getString("active"),
                voice = VoicePrefs.decode(json.getJSONObject("voice")),
                appearance = Appearance.decode(json.getJSONObject("appearance")),
                personas = List(people.length()) { i ->
                    val p = people.getJSONArray(i)
                    Persona(p.getString(0), p.getString(1), p.getString(2))
                }, chosen = json.getString("chosen"), localOnly = retired || json.getBoolean("localOnly"),
                weightId = json.optString("weightId", "").also { require(it.isEmpty() || it.matches(modelId)) },
                autoLocalModel = json.optBoolean("autoLocalModel", false),
                reasoning = ReasoningLevel.restore(json.optString("reasoning")),
                replyPresets = json.optJSONObject("replyPresets")?.let { obj ->
                    obj.keys().asSequence().filter { it.length in 1..512 }.take(256).mapNotNull { key ->
                        ReplyPreset.entries.firstOrNull { it.name == obj.optString(key) }?.let { key to it }
                    }.toMap()
                }.orEmpty(),
                reasoningByModel = json.optJSONObject("reasoningByModel")?.let { obj ->
                    obj.keys().asSequence().filter { it.length in 1..512 }.take(256).mapNotNull { key ->
                        ReasoningLevel.restore(obj.optString(key)).takeIf { it != ReasoningLevel.DEFAULT }?.let { key to it }
                    }.toMap()
                }.orEmpty(),
                origin = if (retired) "" else json.getString("origin"),
                model = if (retired) "" else json.getString("model"),
                directModels = Route.entries.filter { it.direct }.mapNotNull { route ->
                    saved?.optString(route.name)?.takeIf { it.length in 1..128 }?.let { route.name to it }
                }.toMap(),
                customHost = json.optString("customHost").takeIf { it.length <= 256 && Route.CUSTOM.accepts(it) }.orEmpty(),
                agents = List(agents.length()) { i ->
                    val a = agents.getJSONArray(i)
                    Specialist(a.getString(0), a.getString(1))
                }, callLimit = json.optInt("callLimit",3).also { require(it in 1..5) },
                synthesize = json.optBoolean("synthesize", true),
                provider = if (retired || version < 6) Route.OLLAMA else direct ?: Route.valueOf(json.getString("provider")).also {
                    require(it != Route.DEVICE)
                },
                freeOnly = version >= 7 && json.getBoolean("freeOnly"),
                favorites = if (version < 7) emptyList() else strings("favorites").also {
                    require(it.size <= 50 && it.all { id -> id.length in 1..128 })
                },
                projectBriefs = if (version < 7) emptyMap() else json.getJSONObject("briefs").let { obj ->
                    obj.keys().asSequence().associateWith { obj.getString(it).also { v -> require(v.length <= 2000) } }
                },
                styles = json.optJSONObject("styles")?.let { prefs ->
                    prefs.keys().asSequence().associateWith { prefs.getString(it).also { v -> require(v.length <= 600) } }
                }.orEmpty(),
                summary = if (version >= 5) json.getString("summary").also { require(it.length <= 1500) } else "",
                useSummary = version >= 5 && json.opt("useSummary") == true,
                facts = if (version < 8) emptyList() else json.getJSONArray("facts").let { rows ->
                    require(rows.length() <= 80)
                    List(rows.length()) { i ->
                        val row = rows.getJSONArray(i)
                        require(row.length() == 3 || (version >= 9 && row.length() == 4) || (version >= 10 && row.length() == 6) || (version >= 11 && row.length() == 9))
                        decodeMemoryRow(row)
                    }.also { decoded -> require(decoded.map { it.id }.distinct().size == decoded.size) }
                },
                notePast = if (version < 9) emptyList() else json.optJSONArray("notePast")?.let { rows ->
                    require(rows.length() <= 40)
                    List(rows.length()) { index ->
                        rows.getString(index).also { text ->
                            require(text.length <= 4000)
                            require(text.none { it.isISOControl() && it != '\n' && it != '\r' && it != '\t' })
                        }
                    }
                }.orEmpty(),
                projectKnowledge = if (version < 13) emptyList() else json.getJSONArray("projectKnowledge").let { rows ->
                    require(rows.length() <= KNOWLEDGE_LIMIT)
                    List(rows.length()) { index -> decodeProjectKnowledge(rows.getJSONArray(index)) }
                        .also { require(validKnowledge(it)) }
                },
                noteRevisions = if (version < 12) emptyList() else json.getJSONArray("noteRevisions").let { rows ->
                    require(rows.length() == 0 || rows.length() == common.notes.size)
                    require(rows.length() <= maxOf(NOTE_LIMIT, common.notes.size))
                    List(rows.length()) { index -> NoteRevisions.decode(rows.getJSONArray(index)) }.also { history ->
                        require(history.sumOf { row -> (row.past + row.future).sumOf { it.length.toLong() } } <= NOTE_REVISION_CHARS)
                    }
                },
                morningHour = if (version < 10) -1 else json.getInt("morningHour").also { require(it in -1..23) },
                dock = if (version >= 4) DockPrefs.decode(json.optJSONObject("dock")) else DockPrefs(),
                recipes = List(recipes.length()) { i -> SkillRecipe.decode(recipes.getJSONObject(i)) })
            // Earlier drafts had one global level. Migrate it only to the model that was selected.
            return if (!json.has("reasoningByModel") && restored.reasoning != ReasoningLevel.DEFAULT)
                restored.withReasoning(restored.activeReasoningKey(), restored.reasoning) else restored
        }
    }
}
