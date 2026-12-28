package dev.auvia

import android.app.ActivityManager
import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.Locale

internal enum class Heat(val label: String) {
    NORMAL("No throttling reported"), LIGHT("Light throttling"), MODERATE("Moderate throttling"),
    SEVERE("Severe throttling"), CRITICAL("Critical"), EMERGENCY("Emergency"), SHUTDOWN("Shutdown")
}

internal data class DeviceSignals(
    val heat: Heat?,
    val lowMemory: Boolean?,
    val saver: Boolean?,
    val battery: Int?,
    val charging: Boolean?
)

internal enum class Guidance(val description: String) {
    COOL("Android reports high heat. Wait for the device to cool before local generation."),
    MEMORY("Android reports low memory. Free some memory before starting local generation."),
    GENTLE("The device is warming up. Keep prompts short and wait between answers."),
    POWER("Power is limited. Keep prompts short and defer large downloads."),
    UNKNOWN("Some readings are unavailable. Start with a short prompt and check model support separately."),
    STANDARD("No immediate resource warning in this snapshot. Check model support separately.")
}

internal data class LocalPace(val tokens: Int, val threads: Int)

/** Shorter answers when memory is tight. More CPU threads when the phone has room. Never above 512 tokens. */
internal fun localPace(totalRam: Long, freeRam: Long, lowMemory: Boolean, cores: Int): LocalPace {
    val low = lowMemory || freeRam in 1 until 1_200_000_000L
    val roomy = !low && totalRam >= 6_000_000_000L && freeRam >= 2_000_000_000L
    val safeCores = cores.coerceAtLeast(1)
    val threads = when {
        low -> minOf(2, safeCores)
        roomy -> minOf(6, safeCores)
        else -> minOf(4, maxOf(2, safeCores - 1))
    }.coerceIn(1, 8)
    return LocalPace(if (low) 256 else 512, threads)
}

internal fun localPace(context: Context): LocalPace {
    val memory = runCatching {
        context.getSystemService(ActivityManager::class.java)?.let { manager ->
            ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
        }
    }.getOrNull()
    return localPace(memory?.totalMem ?: 0L, memory?.availMem ?: 0L, memory?.lowMemory == true,
        Runtime.getRuntime().availableProcessors())
}
internal fun guidance(s: DeviceSignals): Guidance = when {
    s.heat != null && s.heat >= Heat.SEVERE -> Guidance.COOL
    s.lowMemory == true -> Guidance.MEMORY
    s.heat == Heat.MODERATE || s.heat == Heat.LIGHT -> Guidance.GENTLE
    s.saver == true || (s.battery != null && s.battery <= 20 && s.charging != true) -> Guidance.POWER
    s.heat == null || s.lowMemory == null || s.saver == null || s.battery == null -> Guidance.UNKNOWN
    else -> Guidance.STANDARD
}

private fun readHeat(power: PowerManager?): Heat? {
    if (Build.VERSION.SDK_INT < 29) return null
    return when (power?.currentThermalStatus) {
        PowerManager.THERMAL_STATUS_NONE -> Heat.NORMAL
        PowerManager.THERMAL_STATUS_LIGHT -> Heat.LIGHT
        PowerManager.THERMAL_STATUS_MODERATE -> Heat.MODERATE
        PowerManager.THERMAL_STATUS_SEVERE -> Heat.SEVERE
        PowerManager.THERMAL_STATUS_CRITICAL -> Heat.CRITICAL
        PowerManager.THERMAL_STATUS_EMERGENCY -> Heat.EMERGENCY
        PowerManager.THERMAL_STATUS_SHUTDOWN -> Heat.SHUTDOWN
        else -> null
    }
}

private data class DeviceSnapshot(
    val timestamp: String,
    val rows: List<Pair<String,String?>>,
    val advice: Guidance
)

private fun snapshot(context: Context, rate: Float?): DeviceSnapshot {
    val power = context.getSystemService(PowerManager::class.java)
    val battery = context.getSystemService(BatteryManager::class.java)
    val memory = runCatching {
        context.getSystemService(ActivityManager::class.java)?.let { manager ->
            ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
        }
    }.getOrNull()
    val signals = DeviceSignals(
        heat = runCatching { readHeat(power) }.getOrNull(),
        lowMemory = memory?.lowMemory,
        saver = runCatching { power?.isPowerSaveMode }.getOrNull(),
        battery = runCatching { battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) }
            .getOrNull()?.takeIf { it in 0..100 },
        charging = runCatching { battery?.isCharging }.getOrNull()
    )
    fun bytes(value: Long) = Formatter.formatShortFileSize(context, value)
    fun name(raw: String?) = raw?.trim()?.takeUnless { it.isEmpty() || it.equals(Build.UNKNOWN, true) }
    val chip = if (Build.VERSION.SDK_INT >= 31) name(Build.SOC_MODEL) else null
    val free = runCatching { StatFs(context.filesDir.absolutePath).availableBytes }.getOrNull()
    val rows = listOf(
        "Device" to listOfNotNull(name(Build.MANUFACTURER), name(Build.MODEL)).joinToString(" ").ifBlank { null },
        "Android" to "${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}",
        "Chip" to chip,
        "CPU" to "${Runtime.getRuntime().availableProcessors()} processors available to this app",
        "System RAM" to memory?.let { "${bytes(it.availMem)} available of ${bytes(it.totalMem)}" },
        "Local pace" to localPace(memory?.totalMem ?: 0L, memory?.availMem ?: 0L, memory?.lowMemory == true,
            Runtime.getRuntime().availableProcessors()).let { "${it.threads} threads · ${it.tokens} tokens" },
        "Storage" to free?.let { "${bytes(it)} available on app volume" },
        "Temperature status" to signals.heat?.label,
        "Battery" to signals.battery?.let { value ->
            "$value%" + when (signals.charging) {
                true -> " · charging or full"
                false -> " · not charging"
                null -> ""
            }
        },
        "Battery saver" to signals.saver?.let { if (it) "On" else "Off" },
        "Display rate" to rate?.takeIf { it.isFinite() && it > 0f }?.let {
            String.format(Locale.getDefault(), "%.1f Hz", it)
        }
    )
    return DeviceSnapshot(DateFormat.getTimeInstance().format(Date()), rows, guidance(signals))
}

@Composable
fun DevicePanel() {
    val context = LocalContext.current.applicationContext
    val view = LocalView.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Device resources", style = MaterialTheme.typography.titleLarge)
        OutlinedButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "Hide readings" else "Show readings")
        }
        if (expanded) {
            var revision by remember { mutableIntStateOf(0) }
            var current by remember { mutableStateOf<DeviceSnapshot?>(null) }
            var loading by remember { mutableStateOf(false) }
            LaunchedEffect(revision, view) {
                loading = true
                val rate = runCatching { view.display?.refreshRate }.getOrNull()
                current = withContext(Dispatchers.IO) {
                    runCatching { snapshot(context, rate) }.getOrNull()
                }
                loading = false
            }
            Text("Local snapshot only. Auvia does not save or upload these readings. The advice does not change the selected model.")
            current?.let { reading ->
                Text("Measured at " + reading.timestamp, style = MaterialTheme.typography.labelLarge)
                Text(reading.advice.description, color = MaterialTheme.colorScheme.primary)
                reading.rows.forEach { (metric, value) ->
                    Text(metric + " · " + (value ?: "Unavailable"), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (current == null) Text("Device readings could not be loaded.")
            Button(onClick = { revision++ }, enabled = !loading) { Text("Refresh readings") }
        }
    }
}
