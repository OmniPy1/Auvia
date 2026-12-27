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
data class Turn(val question: String, val answer: String, val via: String)
data class Workspace(
    val turns: List<Turn> = emptyList(),
    val notes: List<String> = emptyList(),
    val palette: Int = 0,
    val black: Boolean = false,
    val events: List<String> = emptyList()
) {
    fun encode(): String = JSONObject().put("version", 1)
        .put("turns", JSONArray().apply {
            turns.forEach { put(JSONArray(listOf(it.question, it.answer, it.via))) }
        }).put("notes", JSONArray(notes)).put("palette", palette)
        .put("black",black).put("events", JSONArray(events)).toString()

    companion object {
        fun decode(data: String): Workspace {
            val json = JSONObject(data)
            require(json.getInt("version") == 1)
            fun strings(name: String) = json.getJSONArray(name).let { a -> List(a.length()) { a.getString(it) } }
            val history = json.getJSONArray("turns")
            return Workspace(List(history.length()) { i ->
                val a = history.getJSONArray(i)
                Turn(a.getString(0), a.getString(1), a.getString(2))
            }, strings("notes"), json.getInt("palette").also { require(it in 0..4) },
                json.getBoolean("black"), strings("events"))
        }
    }
}

class WorkspaceStore(private val context: Context) {
    private val field = stringPreferencesKey("sealed_v1")
    private val alias = "auvia.workspace.v1"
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
    suspend fun load(): Workspace = withContext(Dispatchers.IO) {
        val value = context.localStore.data.first()[field] ?: return@withContext Workspace()
        val bytes = Base64.decode(value, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, bytes, 0, 12))
        Workspace.decode(String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8))
    }
    suspend fun save(snapshot: Workspace) = withContext(Dispatchers.IO) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(true))
        check(cipher.iv.size == 12)
        val blob = cipher.iv + cipher.doFinal(snapshot.encode().toByteArray())
        context.localStore.edit { it[field] = Base64.encodeToString(blob, Base64.NO_WRAP) }
    }
}
