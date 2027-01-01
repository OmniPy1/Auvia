package dev.auvia

import org.junit.Test
import org.junit.Assert.*

class PersonalFeatureTest {
    @Test fun personalRecordingLimitsAndDeletion() {
        assertTrue(runCatching { voiceReference(ByteArray(320000)) }.isFailure)
        assertTrue(runCatching { voiceReference(ByteArray(320000) { if (it % 2 == 1) 127 else -1 }) }.isFailure)
        assertEquals(160000, voiceReference(ByteArray(320000) { if (it % 2 == 1) 10 else 0 }).size)
        val restored = VoicePrefs(voiceName = PERSONAL_VOICE, modelVoices = mapOf(
            "a" to VoiceOutput(PERSONAL_VOICE,100,100), "b" to VoiceOutput("original",100,100)),
            recentSpeakers = listOf(PERSONAL_VOICE)).withoutPersonalVoice()
        assertEquals("", restored.voiceName)
        assertEquals(setOf("b"), restored.modelVoices.keys)
        assertTrue(restored.recentSpeakers.isEmpty())
    }
    @Test fun signedPackUpdateRollbackAndRecovery() {
        val initial = Workspace()
        for (pack in modCatalog) {
            val applied = initial.installMod(pack, "test")
            assertEquals(applied, Workspace.decode(applied.encode()))
            assertEquals(initial, applied.removeMod())
            assertEquals(initial, applied.installMod(modCatalog.last(), "test").installMod(pack, "test").removeMod())
            assertEquals(listOf("keep"), applied.copy(notes = listOf("keep")).removeMod().notes)
        }
        val pair = signedMods.first()
        assertTrue(runCatching { ModPack.verified(pair.first + "|execute", pair.second) }.isFailure)
        assertTrue(runCatching { ModPack.verified(pair.first, "") }.isFailure)
    }
    @Test fun gatewayIsOptInOnly() {
        val target = LiveTarget(Route.OPENROUTER,Route.OPENROUTER.fixedOrigin,"example/model")
        assertNull(pickLiveTarget(listOf(target), target, true, ""))
        val req = probeRequest(target.route, target.host, target.model)
        assertFalse(req.authorized(true,req))
        assertFalse(req.authorized(false,null))
        assertTrue(req.authorized(false,req))
        assertFalse(chatPayload(req).getJSONObject("provider").getBoolean("allow_fallbacks"))
        assertFalse(validRouteKey(Route.OPENAI, "sk-or-" + "x".repeat(20)))
        assertFalse(validRouteKey(Route.OPENROUTER, "non-router-key"))
    }
    @Test fun pairingOnLoopbackEstablishesMatchingDeviceCredentials() {
        val pool = java.util.concurrent.Executors.newSingleThreadExecutor()
        val address = java.net.InetAddress.getLoopbackAddress()
        val code = newPairingCode()
        try {
            java.net.ServerSocket(0, 1, address).use { listener ->
                val host = pool.submit<String> {
                    var secret = ""
                    listener.accept().use { socket ->
                        exchangeLanFrames(socket, true, code, byteArrayOf()) { secret = it }
                    }
                    secret
                }
                var key = ""
                java.net.Socket(address, listener.localPort).use { socket ->
                    exchangeLanFrames(socket, false, code, byteArrayOf()) { key = it }
                }
                assertTrue(validPairingCode(key))
                assertNotEquals(code, key)
                assertEquals(key, host.get(15, java.util.concurrent.TimeUnit.SECONDS))
            }
        } finally { pool.shutdownNow() }
    }

    @Test fun syncPairingRoundTrip() {
        val device = SyncDevice("a".repeat(32), "Tablet")
        val secret = "b".repeat(32)
        val saved = decodeSyncDevices(encodeSyncDevices(listOf(SyncEntry(device,secret)))).single()
        assertEquals(device,saved.device)
        assertEquals(secret,saved.secret)
        assertNotEquals(pairingKey(secret,"enroll"), pairingKey(secret,"device", ByteArray(32)))
    }
}
