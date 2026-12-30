package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class ShortcutLaunchTest {
    @Test fun signatureBindsActionDestinationAndDraft() {
        val key = ByteArray(32) { it.toByte() }
        val payload = ShortcutPayload("bubble", "CHAT", "", "short local draft")
        val signature = shortcutMac(key, payload)
        assertArrayEquals(signature, shortcutMac(key, payload))
        assertFalse(signature.contentEquals(shortcutMac(key, payload.copy(action = "bubble-ask"))))
        assertFalse(signature.contentEquals(shortcutMac(key, payload.copy(draft = "another draft"))))
        assertFalse(signature.contentEquals(shortcutMac(key, payload.copy(place = ""))))
        assertFalse(signature.contentEquals(shortcutMac(ByteArray(32), payload)))
    }

    @Test fun invalidShortcutFieldsCannotAuthorizeActions() {
        assertFalse(ShortcutPayload("unknown", "CHAT", "", "").valid())
        assertFalse(ShortcutPayload("ask", "INVALID", "", "").valid())
        assertFalse(ShortcutPayload("chat", "CHAT", "", "").valid())
        assertFalse(ShortcutPayload("ask", "CHAT", "", "injected draft").valid())
        assertFalse(ShortcutPayload("bubble-ask", "CHAT", "", "a".repeat(4001)).valid())
        assertTrue(ShortcutPayload("ask", "", "", "").valid())
        assertTrue(ShortcutPayload("chat", "CHAT", "local-chat-id", "").valid())
    }
}
