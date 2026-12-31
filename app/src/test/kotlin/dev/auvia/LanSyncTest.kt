package dev.auvia

import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class LanSyncTest {
    private val code = "0123456789abcdef0123456789abcdef"

    @Test fun onlyNumericPrivateIpv4AndSameSubnetAllowed() {
        val a = requireNotNull(privateLanAddress("192.168.1.20"))
        val b = requireNotNull(privateLanAddress("192.168.1.21"))
        assertTrue(sameLanSubnet(a, b, 24))
        assertFalse(sameLanSubnet(a, a, 24))
        assertFalse(sameLanSubnet(a, requireNotNull(privateLanAddress("192.168.2.21")), 24))
        for (invalid in listOf("localhost", "8.8.8.8", "127.0.0.1", "169.254.1.2", "192.168.01.1", "192.168.1.256", "http://192.168.1.2", "::1")) {
            assertNull(privateLanAddress(invalid))
        }
    }

    @Test fun proofBindsRoleNoncesAndPayload() {
        val client = ByteArray(16) { 1 }
        val host = ByteArray(16) { 2 }
        val data = "encrypted fixture".toByteArray()
        val proof = syncProof(code, "host-data", client, host, data)
        assertArrayEquals(proof, syncProof(code, "host-data", client, host, data))
        assertFalse(proof.contentEquals(syncProof(code, "join-data", client, host, data)))
        assertFalse(proof.contentEquals(syncProof(code, "host-data", host, client, data)))
        assertFalse(proof.contentEquals(syncProof(code, "host-data", client, host, "changed".toByteArray())))
        assertTrue(validPairingCode(newPairingCode()))
    }

    @Test fun authenticatedSocketExchangeTransfersEncryptedTextBothDirections() {
        val outgoingHost = sealSyncTransfer(Transfer(emptyList(), listOf("host note")), code)
        val outgoingJoin = sealSyncTransfer(Transfer(emptyList(), listOf("join note")), code)
        assertFalse(outgoingHost.toString(Charsets.ISO_8859_1).contains("host note"))
        val pool = Executors.newSingleThreadExecutor()
        try {
            ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { listener ->
                val hostResult = pool.submit<ByteArray> {
                    listener.accept().use { exchangeLanFrames(it, true, code, outgoingHost) }
                }
                val received = Socket(InetAddress.getLoopbackAddress(), listener.localPort).use {
                    exchangeLanFrames(it, false, code, outgoingJoin)
                }
                assertEquals(listOf("host note"), openSyncTransfer(received, code).notes)
                assertEquals(listOf("join note"), openSyncTransfer(hostResult.get(10, TimeUnit.SECONDS), code).notes)
            }
        } finally { pool.shutdownNow() }
    }

    @Test fun wrongPairingCodeCannotReadAnyPayload() {
        val pool = Executors.newSingleThreadExecutor()
        try {
            ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { listener ->
                val hostResult = pool.submit<Boolean> {
                    listener.accept().use { socket -> runCatching { exchangeLanFrames(socket, true, code, byteArrayOf(1)) }.isFailure }
                }
                Socket(InetAddress.getLoopbackAddress(), listener.localPort).use {
                    assertTrue(runCatching { exchangeLanFrames(it, false, "f".repeat(32), byteArrayOf(2)) }.isFailure)
                }
                assertTrue(hostResult.get(10, TimeUnit.SECONDS))
            }
        } finally { pool.shutdownNow() }
    }

    @Test fun mergesOnlyNewSelectedContentAndPreservesLocalEdits() {
        val current = Workspace(chats = listOf(Conversation(title = "Fixture", draft = "Local edit")), notes = listOf("same"))
        val remote = Transfer(listOf(Conversation(title = "Fixture", draft = "Remote edit")), listOf("same", "new", "new"))
        val next = requireNotNull(mergeSyncTransfer(remote, current))
        assertEquals(listOf("Local edit", "Remote edit"), next.chats.map { it.draft })
        assertEquals(listOf("same", "new"), next.notes)
        assertEquals(next, mergeSyncTransfer(remote, next))
    }

    @Test fun strictOfflineClosesRegisteredSyncSessionsAndRejectsNewOnes() {
        val policy = NetworkPolicy(false)
        var closed = false
        val session = java.io.Closeable { closed = true }
        policy.registerSession(session)
        policy.setOffline(true)
        assertTrue(closed)
        assertTrue(runCatching { policy.registerSession(java.io.Closeable {}) }.isFailure)
        policy.unregisterSession(session)
    }
}
