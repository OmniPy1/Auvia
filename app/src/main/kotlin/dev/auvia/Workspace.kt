package dev.auvia

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.localStore by preferencesDataStore("workspace")

data class Workspace(
    val chats: List<Conversation> = emptyList(),
    val notes: List<String> = emptyList(),
    val palette: Int = 0,
    val black: Boolean = false,
    val events: List<String> = emptyList(),
    val appearance: Appearance = Appearance(),
    val voice: VoicePrefs = VoicePrefs(),
    val active: String = "",
    val personas: List<Persona> = emptyList(),
    val chosen: String = "",
    val localOnly: Boolean = true,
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
    val styles: Map<String,String> = emptyMap()
) {
    val persona get() = personas.firstOrNull { it.name == chosen }
    fun encode(): String = JSONObject().put("version", 6).put("styles",JSONObject(styles)).put("provider",provider.name).put("dock", dock.encode())
        .put("summary",summary).put("useSummary",useSummary)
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
        }).put("chosen", chosen).put("active", active).put("localOnly", localOnly)
        .put("origin", origin).put("model", model)
        .put("agents", JSONArray().apply { agents.forEach { put(JSONArray(listOf(it.name, it.instructions))) } })
        .put("callLimit", callLimit).put("synthesize", synthesize)
        .put("recipes", JSONArray().apply { recipes.forEach { put(it.encode()) } }).toString()

    companion object {
        fun decode(data: String): Workspace {
            val json = JSONObject(data)
            val version = json.getInt("version")
            require(version in 1..6)
            fun strings(name: String) = json.getJSONArray(name).let { a -> List(a.length()) { a.getString(it) } }
            fun turn(a: JSONArray) = Turn(a.getString(0), a.getString(1), a.getString(2), a.optLong(3), a.optLong(4))
            val common = Workspace(notes = strings("notes"),
                palette = json.getInt("palette").also { require(it in 0..4) },
                black = json.getBoolean("black"), events = strings("events"))
            if (version == 1) {
                // Old answers had no shared context. Give each one its own stable thread.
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
            return common.copy(chats = decoded, active = json.getString("active"),
                voice = VoicePrefs.decode(json.getJSONObject("voice")),
                appearance = Appearance.decode(json.getJSONObject("appearance")),
                personas = List(people.length()) { i ->
                    val p = people.getJSONArray(i)
                    Persona(p.getString(0), p.getString(1), p.getString(2))
                }, chosen = json.getString("chosen"), localOnly = json.getBoolean("localOnly"),
                origin = json.getString("origin"), model = json.getString("model"),
                agents = List(agents.length()) { i ->
                    val a = agents.getJSONArray(i)
                    Specialist(a.getString(0), a.getString(1))
                }, callLimit = json.optInt("callLimit",3).also { require(it in 1..5) },
                synthesize = json.optBoolean("synthesize", true),
                provider = if (version < 6) Route.OLLAMA else Route.valueOf(json.getString("provider")).also {
                    require(it != Route.DEVICE)
                },
                styles = json.optJSONObject("styles")?.let { prefs ->
                    prefs.keys().asSequence().associateWith { prefs.getString(it).also { v -> require(v.length <= 600) } }
                }.orEmpty(),
                summary = if (version >= 5) json.getString("summary").also { require(it.length <= 1500) } else "",
                useSummary = version >= 5 && json.opt("useSummary") == true,
                dock = if (version >= 4) DockPrefs.decode(json.optJSONObject("dock")) else DockPrefs(),
                recipes = List(recipes.length()) { i -> SkillRecipe.decode(recipes.getJSONObject(i)) })
        }
    }
}

internal class SealedRecord(private val context: Context, fieldName: String, private val alias: String) {
    private val field = stringPreferencesKey(fieldName)
    private fun key(create: Boolean): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(alias, null) as? SecretKey
        if (existing != null) return existing
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    suspend fun read(): String? = withContext(Dispatchers.IO) {
        val value = context.localStore.data.first()[field] ?: return@withContext null
        val bytes = Base64.decode(value, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, bytes, 0, 12))
        String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
    }
    suspend fun write(snapshot: String) = withContext(Dispatchers.IO) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(true))
        check(cipher.iv.size == 12)
        val blob = cipher.iv + cipher.doFinal(snapshot.toByteArray())
        context.localStore.edit { it[field] = Base64.encodeToString(blob, Base64.NO_WRAP) }
    }
}

class WorkspaceStore(context: Context) {
    private val record = SealedRecord(context,"sealed_v1","auvia.workspace.v1")
    suspend fun load(): Workspace = withContext(Dispatchers.IO) {
        record.read()?.let { Workspace.decode(it) } ?: Workspace()
    }
    suspend fun save(snapshot: Workspace) = withContext(Dispatchers.IO) { record.write(snapshot.encode()) }
}
