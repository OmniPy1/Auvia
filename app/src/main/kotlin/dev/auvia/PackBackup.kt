package dev.auvia

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** User text that can leave the device in an encrypted file. Never keys, tokens or server addresses. */
internal data class WorkspacePack(
    val transfer: Transfer,
    val summary: String = "",
    val useSummary: Boolean = false,
    val facts: List<MemoryFact> = emptyList(),
    val briefs: Map<String, String> = emptyMap(),
    val recipes: List<SkillRecipe> = emptyList(),
    val look: String = "",
    val projectKnowledge: List<ProjectKnowledgeItem> = emptyList()
) {
    init {
        require(summary.length <= 1500)
        require(facts.size <= FACT_CAP && facts.map { it.id }.distinct().size == facts.size)
        require(briefs.size <= 80 && briefs.all { (key, value) -> validProjectName(key) && value.length <= 2000 })
        require(recipes.size <= 24)
        require(validKnowledge(projectKnowledge))
        require(!useSummary || summary.isNotBlank() || facts.any { it.enabled })
    }

    fun hasWorkspaceExtras() = summary.isNotBlank() || facts.isNotEmpty() || briefs.isNotEmpty() || recipes.isNotEmpty() || look.isNotBlank() || projectKnowledge.isNotEmpty()

    fun hasExtras() = hasWorkspaceExtras() || transfer.includesHistory

    fun selectedCopy(selection: Transfer, includeWorkspaceExtras: Boolean, includeProjectHistory: Boolean = false): WorkspacePack =
        if (includeWorkspaceExtras) copy(transfer = selection, projectKnowledge = projectKnowledge.map {
            if (includeProjectHistory) it else it.copy(history = NoteRevisions())
        }) else WorkspacePack(selection)

    fun notices(): List<String> = if (!hasExtras()) listOf("Chats and notes only. Nothing in this file is run.") else buildList {
        if (summary.isNotBlank() || facts.isNotEmpty()) add("Personal memory is included. Memory already on this device is kept.")
        if (briefs.isNotEmpty()) add("Project instructions are included. Instructions already stored for a project are kept.")
        if (recipes.isNotEmpty()) add("Local text skills are included. A skill name already on this device is kept.")
        if (projectKnowledge.isNotEmpty()) add("Project knowledge includes saved file excerpts and work product text. Matching records already on this device are kept.")
        if (projectKnowledge.any { it.history != NoteRevisions() }) add("Older work product versions are included, including removed text.")
        if (look.isNotBlank()) add("Appearance, voice and layout are included. They replace settings only on an unconfigured device. Online mode, automatic voice sending and wake listening are never enabled by a copy.")
        if (transfer.includesHistory) add("Selected notes may contain older undo and redo versions, including removed text.")
        add("API keys, GitHub tokens and server addresses are not in this file.")
    }

    fun addTo(current: Workspace): Workspace {
        val base = if (transfer.size == 0) {
            require(hasExtras())
            current
        } else transfer.addTo(current)
        if (!hasWorkspaceExtras()) return base
        val folders = (base.knowledgeProjectNames() + projectKnowledge.map { it.project }).filter { it.isNotBlank() }.toSet()
        val mergedBriefs = current.projectBriefs + briefs.filterKeys { it !in current.projectBriefs && it in folders }
        val mergedFacts = current.facts + facts.filter { incoming -> current.facts.none { it.id == incoming.id || it.sameScopedFact(incoming) } }
        require(mergedFacts.size <= FACT_CAP)
        val mergedRecipes = (current.recipes + recipes.filter { incoming ->
            current.recipes.none { it.name == incoming.name }
        }).distinctBy { it.name }
        require(mergedRecipes.size <= 24)
        val mergedKnowledge = current.projectKnowledge.toMutableList()
        projectKnowledge.forEach { item ->
            if (mergedKnowledge.none { it.id == item.id || it.sameExcerpt(item) }) mergedKnowledge.add(item)
        }
        require(validKnowledge(mergedKnowledge))
        val summary = if (current.summary.isNotBlank()) current.summary else this.summary
        val memoryWasEmpty = current.summary.isBlank() && current.facts.isEmpty()
        val useSummary = when {
            current.useSummary -> true
            memoryWasEmpty -> this.useSummary && (summary.isNotBlank() || mergedFacts.any { it.enabled })
            else -> false
        }
        return base.copy(summary = summary, useSummary = useSummary, facts = mergedFacts,
            projectBriefs = mergedBriefs, recipes = mergedRecipes, projectKnowledge = mergedKnowledge).withImportedLook(look)
    }
}

private fun Workspace.portableSettingsAreOriginal() =
    appearance == Appearance() && voice == VoicePrefs() && dock == DockPrefs() &&
        palette == Finish.MIDNIGHT.tint && !black && personas.isEmpty() && chosen.isEmpty() &&
        styles.isEmpty() && agents.isEmpty() && favorites.isEmpty() && callLimit == 3 && synthesize &&
        localOnly && weightId.isEmpty() && !freeOnly && morningHour == -1 && !autoLocalModel

internal fun Workspace.settingsAreOriginal() =
    portableSettingsAreOriginal() && provider == Route.OLLAMA && origin.isBlank() &&
        model.isBlank() && directModels.isEmpty() && customHost.isBlank()

// Cheap, non-serializing availability check; recomposition must not attempt to build an export.
internal fun Workspace.hasBackupWorkspaceExtras() =
    summary.isNotBlank() || facts.isNotEmpty() || projectBriefs.isNotEmpty() || projectKnowledge.isNotEmpty() ||
        recipes.isNotEmpty() || !portableSettingsAreOriginal()

internal fun Workspace.lookJson(): String {
    val people = JSONArray().apply { personas.take(24).forEach { put(JSONArray(listOf(it.name, it.greeting, it.style))) } }
    val roles = JSONArray().apply { agents.take(12).forEach { put(JSONArray(listOf(it.name, it.instructions))) } }
    val savedStyles = JSONObject()
    styles.entries.take(40).forEach { (key, value) -> if (value.length <= 600) savedStyles.put(key, value) }
    val picks = JSONArray()
    favorites.take(50).forEach { if (it.length in 1..128) picks.put(it) }
    return JSONObject()
        .put("appearance", appearance.encode())
        .put("voice", voice.copy(chatWake = false, voiceAutoSend = false).encode())
        .put("dock", dock.encode())
        .put("palette", palette)
        .put("black", black)
        .put("chosen", chosen)
        .put("weightId", weightId)
        .put("freeOnly", freeOnly)
        .put("callLimit", callLimit)
        .put("synthesize", synthesize)
        .put("morningHour", morningHour)
        .put("autoLocalModel", autoLocalModel)
        .put("styles", savedStyles)
        .put("favorites", picks)
        .put("personas", people)
        .put("agents", roles)
        .toString()
        .also { require(it.length <= 24000) }
}

internal fun Workspace.withImportedLook(raw: String): Workspace {
    if (raw.isBlank() || !settingsAreOriginal()) return this
    val restored = runCatching {
        val json = JSONObject(raw)
        val people = json.optJSONArray("personas") ?: JSONArray()
        val roles = json.optJSONArray("agents") ?: JSONArray()
        val savedStyles = json.optJSONObject("styles") ?: JSONObject()
        val picks = json.optJSONArray("favorites") ?: JSONArray()
        require(people.length() <= 24 && roles.length() <= 12 && savedStyles.length() <= 40 && picks.length() <= 50)
        val weight = json.optString("weightId")
        require(weight.isEmpty() || weight.matches(modelId))
        copy(
            appearance = Appearance.decode(json.getJSONObject("appearance")),
            voice = VoicePrefs.decode(json.getJSONObject("voice")).copy(chatWake = false, voiceAutoSend = false),
            dock = DockPrefs.decode(json.optJSONObject("dock")),
            palette = json.optInt("palette", Finish.MIDNIGHT.tint).also { require(it in 0..5) },
            black = json.optBoolean("black"),
            chosen = json.optString("chosen").take(80),
            // A transferred preference cannot grant network or automatic microphone use.
            localOnly = true,
            weightId = weight,
            freeOnly = json.optBoolean("freeOnly"),
            callLimit = json.optInt("callLimit", 3).also { require(it in 1..5) },
            synthesize = json.optBoolean("synthesize", true),
            morningHour = json.optInt("morningHour", -1).also { require(it in -1..23) },
            autoLocalModel = json.optBoolean("autoLocalModel"),
            styles = savedStyles.keys().asSequence().associateWith { savedStyles.getString(it).also { value -> require(value.length <= 600) } },
            favorites = List(picks.length()) { picks.getString(it) }.also { ids -> require(ids.all { it.length in 1..128 }) },
            personas = List(people.length()) { index ->
                val row = people.getJSONArray(index)
                Persona(row.getString(0), row.getString(1), row.getString(2))
            },
            agents = List(roles.length()) { index ->
                val row = roles.getJSONArray(index)
                Specialist(row.getString(0), row.getString(1))
            }
        )
    }
    return restored.getOrDefault(this)
}

internal fun Workspace.toPack(transfer: Transfer, includeWorkspaceExtras: Boolean = true, includeProjectHistory: Boolean = false) =
    if (!includeWorkspaceExtras) WorkspacePack(transfer) else WorkspacePack(
        transfer = transfer,
        summary = summary,
        useSummary = useSummary && (summary.isNotBlank() || facts.any { it.enabled }),
        facts = facts.distinctBy { it.id },
        briefs = projectBriefs.filter { (key, value) -> validProjectName(key) && value.length <= 2000 }.entries
            .take(80).associate { it.key to it.value },
        recipes = recipes.distinctBy { it.name }.take(24),
        look = if (portableSettingsAreOriginal()) "" else lookJson(),
        projectKnowledge = projectKnowledge.map { if (includeProjectHistory) it else it.copy(history = NoteRevisions()) }
    )

internal object PackBackup {
    private val magic = "AUVIA-PACK-2".toByteArray()
    private const val MAX = 4 * 1024 * 1024
    private val random = SecureRandom()

    private fun cipher(mode: Int, password: CharArray, salt: ByteArray, nonce: ByteArray): Cipher {
        require(password.size in 12..256 && password.any { !it.isWhitespace() })
        val spec = PBEKeySpec(password, salt, 600000, 256)
        val key = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally { spec.clearPassword() }
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
                updateAAD(magic)
            }
        } finally { key.fill(0) }
    }

    fun seal(data: WorkspacePack, password: CharArray): ByteArray {
        require(data.transfer.size > 0 || data.hasExtras())
        require(data.transfer.chats.size <= 200 && data.transfer.notes.size <= 50)
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        fun field(value: String, cap: Int) {
            require(value.length <= cap)
            val raw = value.toByteArray()
            require(raw.toString(Charsets.UTF_8) == value && bytes.size() + raw.size + 4 <= MAX - 128)
            out.writeInt(raw.size)
            out.write(raw)
        }
        val version = if (data.projectKnowledge.isNotEmpty()) 6 else if (data.transfer.includesHistory) 5 else if (data.facts.size > 24 || data.facts.any { it.source != MemorySource.LEGACY || it.savedAt != 0L || it.expiresAt != 0L }) 4
            else if (data.facts.any { it.project.isNotBlank() || it.pinned || it.persona.isNotBlank() }) 3
            else if (data.look.isBlank()) 1 else 2
        out.writeInt(version)
        out.writeInt(data.transfer.chats.size)
        data.transfer.chats.forEach { chat ->
            field(chat.title, 90)
            field(chat.folder, 50)
            field(chat.draft, 12000)
            require(chat.turns.size <= 1000)
            out.writeInt(chat.turns.size)
            chat.turns.forEach { field(it.question, 12000); field(it.answer, 64000) }
        }
        out.writeInt(data.transfer.notes.size)
        data.transfer.notes.forEach { field(it, 4000) }
        out.writeInt(data.facts.size)
        data.facts.forEach {
            field(it.id, 40)
            field(it.text, 280)
            out.writeBoolean(it.enabled)
            if (version >= 3) {
                field(it.project, 50)
                out.writeBoolean(it.pinned)
                field(it.persona, 40)
            }
            if (version >= 4) {
                field(it.source.name, 32)
                out.writeLong(it.savedAt)
                out.writeLong(it.expiresAt)
            }
        }
        field(data.summary, 1500)
        out.writeBoolean(data.useSummary)
        out.writeInt(data.briefs.size)
        data.briefs.forEach { (key, value) -> field(key, 50); field(value, 2000) }
        out.writeInt(data.recipes.size)
        data.recipes.forEach { field(it.encode().toString(), 2048) }
        if (version >= 2) field(data.look, 24000)
        if (version >= 5) {
            data.transfer.noteHistories.ifEmpty { List(data.transfer.notes.size) { NoteRevisions() } }.forEach { row ->
                out.writeInt(row.past.size)
                row.past.forEach { field(it, NOTE_REVISION_CHARS) }
                out.writeInt(row.future.size)
                row.future.forEach { field(it, NOTE_REVISION_CHARS) }
            }
        }
        if (version >= 6) {
            out.writeInt(data.projectKnowledge.size)
            data.projectKnowledge.forEach { field(it.row().toString(), 64000) }
        }
        val salt = ByteArray(16).also(random::nextBytes)
        val nonce = ByteArray(12).also(random::nextBytes)
        val plain = bytes.toByteArray()
        return try {
            magic + salt + nonce + cipher(Cipher.ENCRYPT_MODE, password, salt, nonce).doFinal(plain)
        } finally { plain.fill(0) }
    }

    fun open(input: InputStream, password: CharArray): WorkspacePack {
        val stream = DataInputStream(input)
        fun read(count: Int) = ByteArray(count).also { stream.readFully(it) }
        require(read(magic.size).contentEquals(magic))
        val salt = read(16)
        val nonce = read(12)
        val buffer = ByteArray(8192)
        val payload = ByteArrayOutputStream()
        while (true) {
            val n = stream.read(buffer)
            if (n < 0) break
            require(n > 0 && magic.size + 28 + payload.size() + n <= MAX)
            payload.write(buffer, 0, n)
        }
        require(payload.size() > 16)
        val plain = cipher(Cipher.DECRYPT_MODE, password, salt, nonce).doFinal(payload.toByteArray())
        try {
            val data = DataInputStream(ByteArrayInputStream(plain))
            fun number(cap: Int) = data.readInt().also { require(it in 0..cap) }
            fun field(cap: Int): String {
                val raw = ByteArray(number(cap * 4))
                data.readFully(raw)
                return raw.decodeToString(throwOnInvalidSequence = true).also { require(it.length <= cap) }
            }
            val version = number(6).also { require(it in 1..6) }
            val chats = List(number(200)) {
                val title = field(90)
                val folder = field(50)
                val draft = field(12000)
                val turns = List(number(1000)) { Turn(field(12000), field(64000), "Imported copy") }
                Conversation(title = title, folder = folder, draft = draft, turns = turns)
            }
            val notes = List(number(50)) { field(4000) }
            val facts = List(number(if (version >= 4) FACT_CAP else 24)) {
                val id = field(40)
                val text = field(280)
                val enabled = data.readBoolean()
                val base = if (version >= 3) MemoryFact(id, text, enabled, field(50), data.readBoolean(), field(40))
                    else MemoryFact(id, text, enabled)
                if (version >= 4) base.copy(source = MemorySource.valueOf(field(32)), savedAt = data.readLong(), expiresAt = data.readLong()) else base
            }
            val summary = field(1500)
            val useSummary = data.readBoolean()
            val briefRows = List(number(80)) { field(50) to field(2000) }
            val briefs = briefRows.toMap()
            require(briefs.size == briefRows.size)
            val recipes = List(number(24)) { SkillRecipe.parse(field(2048)) }
            val look = if (version >= 2) field(24000) else ""
            val histories = if (version >= 5) List(notes.size) {
                val past = List(number(NOTE_REVISION_LIMIT)) { field(NOTE_REVISION_CHARS) }
                val future = List(number(NOTE_REVISION_LIMIT - past.size)) { field(NOTE_REVISION_CHARS) }
                NoteRevisions(past, future)
            } else emptyList()
            val knowledge = if (version >= 6) List(number(KNOWLEDGE_LIMIT)) {
                decodeProjectKnowledge(JSONArray(field(64000)))
            } else emptyList()
            require(data.read() == -1)
            val pack = WorkspacePack(Transfer(chats, notes, histories.takeUnless { rows -> rows.all { it == NoteRevisions() } }.orEmpty()), summary, useSummary, facts, briefs, recipes, look, knowledge)
            require(pack.transfer.size > 0 || pack.hasExtras())
            return pack
        } finally { plain.fill(0) }
    }
}

internal fun openCopy(bytes: ByteArray, password: CharArray): WorkspacePack {
    require(bytes.size in 40..(4 * 1024 * 1024))
    val packMagic = "AUVIA-PACK-2".toByteArray()
    return if (bytes.size >= packMagic.size && bytes.copyOf(packMagic.size).contentEquals(packMagic)) {
        PackBackup.open(bytes.inputStream(), password)
    } else WorkspacePack(TextBackup.open(bytes.inputStream(), password))
}

