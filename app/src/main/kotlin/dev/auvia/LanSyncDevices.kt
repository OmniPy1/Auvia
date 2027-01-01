package dev.auvia

import android.content.Context
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray

// Independent domains for enrollment proofs and the durable secret. Neither the
// displayed code nor the enrollment authentication key goes into device storage.
internal fun pairingKey(code: String, purpose: String, nonces: ByteArray = byteArrayOf()): String {
    require(validPairingCode(code))
    require((purpose == "enroll" && nonces.isEmpty()) || (purpose == "device" && nonces.size == 32))
    val key = code.toByteArray(Charsets.US_ASCII)
    return try {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        mac.update("AUVIA-LAN-PAIR-1/$purpose".toByteArray(Charsets.US_ASCII))
        val bytes = mac.doFinal(nonces)
        try {
            (0 until 16).joinToString("") { "%02x".format(bytes[it].toInt() and 255) }
        } finally { bytes.fill(0) }
    } finally { key.fill(0) }
}

internal const val MAX_SYNC_DEVICES = 12
internal fun validSyncName(name: String) = name.length in 1..40 && name == name.trim() &&
    name.none { it.isISOControl() || it.category == CharCategory.FORMAT }

internal data class SyncDevice(val id: String, val name: String) {
    init { require(validPairingCode(id) && validSyncName(name)) }
}

internal class SyncEntry(val device: SyncDevice, val secret: String) {
    init { require(validPairingCode(secret)) }
}

internal fun encodeSyncDevices(entries: List<SyncEntry>): String {
    require(entries.size <= MAX_SYNC_DEVICES)
    require(entries.distinctBy { it.device.id }.size == entries.size)
    require(entries.distinctBy { it.device.name.lowercase() }.size == entries.size)
    require(entries.distinctBy { it.secret }.size == entries.size)
    if (entries.isEmpty()) return ""
    return JSONArray().apply {
        entries.forEach { put(JSONArray().put(it.device.id).put(it.device.name).put(it.secret)) }
    }.toString()
}

internal fun decodeSyncDevices(raw: String?): List<SyncEntry> {
    if (raw == null) return emptyList()
    require(raw.length <= 8192)
    val rows = JSONArray(raw)
    require(rows.length() <= MAX_SYNC_DEVICES)
    return List(rows.length()) { i ->
        val row = rows.getJSONArray(i)
        require(row.length() == 3)
        SyncEntry(SyncDevice(row.getString(0), row.getString(1)), row.getString(2))
    }.also { encodeSyncDevices(it) }
}

// Serialize read/modify/write across screens. Resolve every approval against
// disk, so a stale UI selection cannot resurrect a revoked pairing.
internal class LanSyncDevices(context: Context) {
    private val record = SealedRecord(context, "lan_devices_v1", "auvia.lan.devices.v1")
    private companion object {
        val lock = Mutex()
        val running = mutableMapOf<String, LanSyncSession>()
    }

    private suspend fun read() = decodeSyncDevices(record.read())
    suspend fun list() = lock.withLock { read().map { it.device } }

    suspend fun add(name: String, secret: String) = lock.withLock {
        val next = read() + SyncEntry(SyncDevice(newPairingCode(), name), secret)
        record.write(encodeSyncDevices(next))
        next.map { it.device }
    }

    suspend fun revoke(device: SyncDevice) = lock.withLock {
        running.remove(device.id)?.close()
        val next = read().filterNot { it.device.id == device.id }
        record.write(encodeSyncDevices(next))
        next.map { it.device }
    }

    suspend fun acquire(device: SyncDevice, session: LanSyncSession): String = lock.withLock {
        check(device.id !in running)
        val entry = read().single { it.device == device }
        running[device.id] = session
        entry.secret
    }

    suspend fun release(device: SyncDevice, session: LanSyncSession) = lock.withLock {
        if (running[device.id] === session) running.remove(device.id)
    }
}
