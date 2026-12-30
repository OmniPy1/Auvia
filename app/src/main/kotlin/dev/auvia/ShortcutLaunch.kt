package dev.auvia

import android.content.Context
import android.content.Intent
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

internal data class ShortcutPayload(val action: String, val place: String, val chat: String, val draft: String) {
    fun valid(): Boolean {
        if (action !in setOf("ask", "voice", "projects", "chats", "camera", "photos", "files", "chat", "bubble", "bubble-ask")) return false
        if (place.isNotEmpty() && Place.entries.none { it.name == place }) return false
        if (chat.length > 80 || draft.length > 4000 || chat.any { it.isISOControl() }) return false
        if ((action == "chat") != chat.isNotEmpty()) return false
        if (action !in setOf("bubble", "bubble-ask") && draft.isNotEmpty()) return false
        return true
    }
}

internal fun shortcutMac(key: ByteArray, payload: ShortcutPayload): ByteArray {
    require(key.size == 32 && payload.valid())
    // Length prefixes avoid ambiguous field boundaries. No user content leaves the device.
    val message = listOf(payload.action, payload.place, payload.chat, payload.draft)
        .joinToString("") { "${it.length}:$it" }.toByteArray(Charsets.UTF_8)
    return Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, "HmacSHA256"))
        doFinal(message)
    }
}

internal object ShortcutLaunch {
    const val SIGNATURE = "auvia.shortcut.signature"
    private val monitor = Any()
    private fun key(context: Context, create: Boolean): ByteArray? = synchronized(monitor) {
        val prefs = context.applicationContext.getSharedPreferences("shortcut-auth", Context.MODE_PRIVATE)
        val existing = prefs.getString("key", null)?.let { Base64.decode(it, Base64.NO_WRAP) }
        if (existing != null) return@synchronized existing.takeIf { it.size == 32 }
        if (!create) return@synchronized null
        val fresh = ByteArray(32).also { SecureRandom().nextBytes(it) }
        if (!prefs.edit().putString("key", Base64.encodeToString(fresh, Base64.NO_WRAP)).commit()) {
            fresh.fill(0)
            return@synchronized null
        }
        fresh
    }

    private fun payload(intent: Intent) = ShortcutPayload(
        intent.getStringExtra(ShortcutWidget.ACTION).orEmpty(),
        intent.getStringExtra(ShortcutWidget.PLACE).orEmpty(),
        intent.getStringExtra(ShortcutWidget.CHAT).orEmpty(),
        intent.getStringExtra(BubbleService.DRAFT).orEmpty())

    fun sign(context: Context, intent: Intent): Intent {
        runCatching {
            val fields = payload(intent)
            val secret = requireNotNull(key(context, true))
            try { intent.putExtra(SIGNATURE, Base64.encodeToString(shortcutMac(secret, fields), Base64.NO_WRAP)) }
            finally { secret.fill(0) }
        }
        return intent
    }

    fun read(context: Context, intent: Intent?): ShortcutPayload? = runCatching {
        if (intent == null) return@runCatching null
        val signature = intent.getStringExtra(SIGNATURE)?.takeIf { it.length == 44 } ?: return@runCatching null
        val fields = payload(intent).takeIf { it.valid() } ?: return@runCatching null
        val secret = key(context, false) ?: return@runCatching null
        try {
            fields.takeIf { MessageDigest.isEqual(Base64.decode(signature, Base64.NO_WRAP), shortcutMac(secret, fields)) }
        } finally { secret.fill(0) }
    }.getOrNull()
}
