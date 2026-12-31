package dev.auvia

import java.io.*
import java.net.*
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val LAN_SYNC_PORT = 39329
private const val MAX_SYNC_BYTES = 4 * 1024 * 1024
private val syncMagic = "AUVIA-LAN-1".toByteArray(Charsets.US_ASCII)
private val syncRandom = SecureRandom()

internal fun newPairingCode(): String = ByteArray(16).also(syncRandom::nextBytes)
    .joinToString("") { "%02x".format(it.toInt() and 255) }
internal fun validPairingCode(code: String) = code.matches(Regex("[0-9a-f]{32}"))

/** Numeric RFC1918 IPv4 only. No DNS, loopback, link-local, public or arbitrary URL destinations. */
internal fun privateLanAddress(text: String): Inet4Address? {
    val fields = text.split('.')
    if (fields.size != 4 || fields.any { !it.matches(Regex("0|[1-9][0-9]{0,2}")) }) return null
    val nums = fields.map { it.toIntOrNull()?.takeIf { n -> n in 0..255 } ?: return null }
    if (!(nums[0] == 10 || nums[0] == 172 && nums[1] in 16..31 || nums[0] == 192 && nums[1] == 168)) return null
    return InetAddress.getByAddress(nums.map { it.toByte() }.toByteArray()) as Inet4Address
}
internal fun sameLanSubnet(first: Inet4Address, second: Inet4Address, prefix: Int): Boolean {
    if (prefix !in 8..30 || first == second) return false
    val a = first.address
    val b = second.address
    repeat(prefix) { bit ->
        val mask = 1 shl (7 - bit % 8)
        if ((a[bit / 8].toInt() and mask) != (b[bit / 8].toInt() and mask)) return false
    }
    return true
}

internal fun syncProof(code: String, role: String, clientNonce: ByteArray, hostNonce: ByteArray, data: ByteArray = ByteArray(0)): ByteArray {
    require(validPairingCode(code) && role in setOf("host", "join", "host-data", "join-data") && clientNonce.size == 16 && hostNonce.size == 16)
    val secret = ByteArray(16) { code.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    return try {
        Mac.getInstance("HmacSHA256").apply {
            init(SecretKeySpec(secret, "HmacSHA256"))
            update(syncMagic)
            update(role.toByteArray(Charsets.US_ASCII))
            update(clientNonce)
            update(hostNonce)
            update(data)
        }.doFinal()
    } finally { secret.fill(0) }
}

private fun DataInputStream.exact(size: Int) = ByteArray(size).also { readFully(it) }
private fun confirmProof(received: ByteArray, expected: ByteArray) {
    require(MessageDigest.isEqual(received, expected)) { "Pairing proof did not match" }
}
private fun DataOutputStream.frame(offer: ByteArray, code: String, role: String, client: ByteArray, host: ByteArray) {
    require(offer.size <= MAX_SYNC_BYTES)
    writeInt(offer.size)
    write(offer)
    write(syncProof(code, role, client, host, offer))
    flush()
}
private fun DataInputStream.frame(code: String, role: String, client: ByteArray, host: ByteArray): ByteArray {
    val size = readInt().also { require(it in 0..MAX_SYNC_BYTES) }
    val bytes = exact(size)
    confirmProof(exact(32), syncProof(code, role, client, host, bytes))
    return bytes
}

/** Authenticated, direction-bound exchange; payload is encrypted with the existing AES-GCM text-backup codec.
 * Only the explicitly selected text scope goes over the socket. No credentials or settings. */
internal fun exchangeLanFrames(socket: Socket, host: Boolean, code: String, local: ByteArray): ByteArray {
    require(validPairingCode(code) && local.size <= MAX_SYNC_BYTES)
    socket.soTimeout = 20_000
    val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
    val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
    if (host) {
        require(input.exact(syncMagic.size).contentEquals(syncMagic))
        val client = input.exact(16)
        val server = ByteArray(16).also(syncRandom::nextBytes)
        out.write(server); out.write(syncProof(code, "host", client, server)); out.flush()
        confirmProof(input.exact(32), syncProof(code, "join", client, server))
        val remote = input.frame(code, "join-data", client, server)
        out.frame(local, code, "host-data", client, server)
        return remote
    } else {
        val client = ByteArray(16).also(syncRandom::nextBytes)
        out.write(syncMagic); out.write(client); out.flush()
        val server = input.exact(16)
        confirmProof(input.exact(32), syncProof(code, "host", client, server))
        out.write(syncProof(code, "join", client, server)); out.flush()
        out.frame(local, code, "join-data", client, server)
        return input.frame(code, "host-data", client, server)
    }
}

internal fun sealSyncTransfer(transfer: Transfer, code: String): ByteArray {
    require(validPairingCode(code))
    if (transfer.size == 0) return ByteArray(0)
    val password = code.toCharArray()
    return try { TextBackup.seal(transfer, password) } finally { password.fill('\u0000') }
}
internal fun openSyncTransfer(bytes: ByteArray, code: String): Transfer {
    require(validPairingCode(code))
    if (bytes.isEmpty()) return Transfer(emptyList(), emptyList())
    val password = code.toCharArray()
    return try { TextBackup.open(ByteArrayInputStream(bytes), password) } finally { password.fill('\u0000') }
}

/** Explicit copy-only merge. Exact visible-content duplicates are excluded; changed items
 * remain separate and never overwrite or delete the local version. */
internal fun mergeSyncTransfer(incoming: Transfer, current: Workspace): Workspace? {
    val duplicate = incoming.existingItems(current)
    val seenChats = current.chats.mapTo(hashSetOf()) { listOf(it.title, it.folder, it.draft, it.turns.map { t -> t.question to t.answer }) }
    val seenNotes = current.notes.toHashSet()
    val selected = incoming.chats.indices.filter { i ->
        val c = incoming.chats[i]
        i !in duplicate && seenChats.add(listOf(c.title, c.folder, c.draft, c.turns.map { t -> t.question to t.answer }))
    }.toSet() + incoming.notes.indices.filter { i -> incoming.chats.size + i !in duplicate && seenNotes.add(incoming.notes[i]) }
        .map { incoming.chats.size + it }
    if (selected.isEmpty()) return current
    return runCatching {
        require(current.chats.size + selected.count { it < incoming.chats.size } <= 200)
        incoming.selected(selected).addTo(current)
    }.getOrNull()
}

/** Owns and closes all sockets even if the UI goes away or strict offline mode is enabled. */
internal class LanSyncSession : Closeable {
    private val sockets = mutableListOf<Closeable>()
    private var closed = false
    private fun <T : Closeable> track(socket: T): T = synchronized(this) {
        if (closed) { socket.close(); throw IOException("Session closed") }
        sockets.add(socket); socket
    }
    override fun close() {
        val all = synchronized(this) { closed = true; sockets.toList().also { sockets.clear() } }
        all.forEach { runCatching { it.close() } }
    }
    suspend fun exchange(link: WifiSyncLink, peer: Inet4Address?, code: String, data: Transfer): Transfer =
        withContext(Dispatchers.IO) {
            networkPolicy.registerSession(this@LanSyncSession)
            try {
                val encrypted = sealSyncTransfer(data, code)
                val socket = if (peer == null) {
                    val listener = track(ServerSocket())
                    listener.soTimeout = 90_000
                    listener.bind(InetSocketAddress(link.address, LAN_SYNC_PORT), 1)
                    track(listener.accept()).also {
                        val remote = it.inetAddress as? Inet4Address ?: error("Not IPv4")
                        require(privateLanAddress(remote.hostAddress.orEmpty()) != null && sameLanSubnet(link.address, remote, link.prefix))
                        listener.close()
                    }
                } else {
                    require(sameLanSubnet(link.address, peer, link.prefix))
                    track(Socket()).also {
                        link.network.bindSocket(it)
                        it.bind(InetSocketAddress(link.address, 0))
                        it.connect(InetSocketAddress(peer, LAN_SYNC_PORT), 8_000)
                    }
                }
                networkPolicy.requireOnline()
                val received = exchangeLanFrames(socket, peer == null, code, encrypted)
                networkPolicy.requireOnline()
                openSyncTransfer(received, code)
            } finally {
                close()
                networkPolicy.unregisterSession(this@LanSyncSession)
            }
        }
}
