package dev.auvia

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.localStore by preferencesDataStore("workspace")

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
        if (snapshot.isEmpty()) {
            context.localStore.edit { it.remove(field) }
            return@withContext
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(true))
        check(cipher.iv.size == 12)
        val blob = cipher.iv + cipher.doFinal(snapshot.toByteArray())
        context.localStore.edit { it[field] = Base64.encodeToString(blob, Base64.NO_WRAP) }
    }
}

class WorkspaceStore(context: Context) {
    private val record = SealedRecord(context,"sealed_v1","auvia.workspace.v1")
    private val alternate = SealedRecord(context, "workspace_v1", "auvia.workspace.v1")
    suspend fun load(): Workspace = withContext(Dispatchers.IO) {
        (record.read() ?: alternate.read())?.let { Workspace.decode(it) } ?: Workspace()
    }
    suspend fun save(snapshot: Workspace) = withContext(Dispatchers.IO) { record.write(snapshot.encode()) }
}

private val introducedKey = booleanPreferencesKey("introduced_v3")
private val sendsKey = intPreferencesKey("approved_sends_v1")

/** Non-secret device flags. Not part of the encrypted workspace and not included in backups. */
internal class DeviceLedger(private val context: Context) {
    suspend fun introduced(): Boolean = context.localStore.data.first()[introducedKey] == true
    suspend fun markIntroduced() { context.localStore.edit { it[introducedKey] = true } }
    suspend fun sends(): Int = (context.localStore.data.first()[sendsKey] ?: 0).coerceIn(0, 1_000_000)
    suspend fun writeSends(count: Int) {
        context.localStore.edit { it[sendsKey] = count.coerceIn(0, 1_000_000) }
    }
}


/** Separate Keystore aliases. The sealed payload also binds a custom key to its exact HTTPS origin. */
internal class ProviderKeys(private val context: Context) {
    private fun record(route: Route): SealedRecord {
        require(route.direct)
        // Keep the 0.13.20 field and Android Keystore alias for each built-in provider.
        val id = route.name.lowercase()
        return SealedRecord(context, "prov_" + id + "_v1", "auvia.prov." + id + ".v1")
    }

    suspend fun read(route: Route, host: String): String? {
        if (!route.direct || !route.accepts(host)) return null
        val payload = record(route).read() ?: return null
        if (route == Route.OPENROUTER) return payload.substringAfter('\n', "").takeIf {
            payload.substringBefore('\n') == host && validRouteKey(route, it)
        }
        // Old fixed-provider entries contain only the token. A changed destination requires re-entry.
        if (route.fixedOrigin.isNotEmpty() && route != Route.TOGETHER && validProviderKey(payload)) return payload
        return providerToken(payload, host)
    }

    suspend fun save(route: Route, host: String, value: String) {
        require(route.accepts(host))
        if (value.isEmpty()) {
            record(route).write("")
            return
        }
        require(validRouteKey(route, value))
        record(route).write(host + "\n" + value)
    }
}

internal fun validRouteKey(route: Route, value: String): Boolean =
    if (route == Route.OPENROUTER) value.startsWith("sk-or-") && value.length in 16..4096 &&
        value.all { it.code in 33..126 }
    else validProviderKey(value)

internal fun validProviderKey(value: String) = value.length in 8..4096 &&
    value.all { it.code in 33..126 } && !value.startsWith("sk-or-", ignoreCase = true)

internal fun providerToken(payload: String, host: String): String? =
    payload.substringAfter('\n', "").takeIf { payload.substringBefore('\n') == host && validProviderKey(it) }
