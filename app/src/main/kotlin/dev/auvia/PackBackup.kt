package dev.auvia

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
    val recipes: List<SkillRecipe> = emptyList()
) {
    init {
        require(summary.length <= 1500)
        require(facts.size <= 24 && facts.map { it.id }.distinct().size == facts.size)
        require(briefs.size <= 80 && briefs.all { (key, value) -> validProjectName(key) && value.length <= 2000 })
        require(recipes.size <= 24)
        require(!useSummary || summary.isNotBlank() || facts.any { it.enabled })
    }

    fun hasExtras() = summary.isNotBlank() || facts.isNotEmpty() || briefs.isNotEmpty() || recipes.isNotEmpty()

    fun notices(): List<String> = if (!hasExtras()) listOf("Chats and notes only. Nothing in this file is run.") else buildList {
        if (summary.isNotBlank() || facts.isNotEmpty()) add("Personal memory is included. Memory already on this device is kept.")
        if (briefs.isNotEmpty()) add("Project instructions are included. Instructions already stored for a project are kept.")
        if (recipes.isNotEmpty()) add("Local text skills are included. A skill name already on this device is kept.")
        add("API keys, GitHub tokens and server addresses are not in this file.")
    }

    fun addTo(current: Workspace): Workspace {
        val base = if (transfer.size == 0) {
            require(hasExtras())
            current
        } else transfer.addTo(current)
        val folders = base.chats.map { it.folder }.filter { it.isNotBlank() }.toSet()
        val mergedBriefs = (current.projectBriefs + briefs.filterKeys { it !in current.projectBriefs })
            .filterKeys { it in folders }
        val mergedFacts = current.facts + facts.filter { incoming -> current.facts.none { it.id == incoming.id } }
        require(mergedFacts.size <= 24)
        val mergedRecipes = (current.recipes + recipes.filter { incoming ->
            current.recipes.none { it.name == incoming.name }
        }).distinctBy { it.name }
        require(mergedRecipes.size <= 24)
        val summary = if (current.summary.isNotBlank()) current.summary else this.summary
        val memoryWasEmpty = current.summary.isBlank() && current.facts.isEmpty()
        val useSummary = when {
            current.useSummary -> true
            memoryWasEmpty -> this.useSummary && (summary.isNotBlank() || mergedFacts.any { it.enabled })
            else -> false
        }
        return base.copy(summary = summary, useSummary = useSummary, facts = mergedFacts,
            projectBriefs = mergedBriefs, recipes = mergedRecipes)
    }
}

internal fun Workspace.toPack(transfer: Transfer) = WorkspacePack(
    transfer = transfer,
    summary = summary,
    useSummary = useSummary && (summary.isNotBlank() || facts.any { it.enabled }),
    facts = facts.distinctBy { it.id }.take(24),
    briefs = projectBriefs.filter { (key, value) -> validProjectName(key) && value.length <= 2000 }.entries
        .take(80).associate { it.key to it.value },
    recipes = recipes.distinctBy { it.name }.take(24)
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
        out.writeInt(1)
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
        }
        field(data.summary, 1500)
        out.writeBoolean(data.useSummary)
        out.writeInt(data.briefs.size)
        data.briefs.forEach { (key, value) -> field(key, 50); field(value, 2000) }
        out.writeInt(data.recipes.size)
        data.recipes.forEach { field(it.encode().toString(), 2048) }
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
            require(number(1) == 1)
            val chats = List(number(200)) {
                val title = field(90)
                val folder = field(50)
                val draft = field(12000)
                val turns = List(number(1000)) { Turn(field(12000), field(64000), "Imported copy") }
                Conversation(title = title, folder = folder, draft = draft, turns = turns)
            }
            val notes = List(number(50)) { field(4000) }
            val facts = List(number(24)) { MemoryFact(field(40), field(280), data.readBoolean()) }
            val summary = field(1500)
            val useSummary = data.readBoolean()
            val briefs = List(number(80)) { field(50) to field(2000) }.toMap()
            require(briefs.size == briefs.keys.size)
            val recipes = List(number(24)) { SkillRecipe.parse(field(2048)) }
            require(data.read() == -1)
            val pack = WorkspacePack(Transfer(chats, notes), summary, useSummary, facts, briefs, recipes)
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
