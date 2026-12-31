package dev.auvia

import android.app.ActivityManager
import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.text.format.Formatter
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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

/** Reduce the actual native inference budget under memory, heat or power pressure. Never above 512 tokens. */
internal fun localPace(totalRam: Long, freeRam: Long, lowMemory: Boolean, cores: Int,
                       heat: Heat? = null, saver: Boolean = false): LocalPace {
    val low = lowMemory || freeRam in 1 until 1_200_000_000L
    val roomy = !low && totalRam >= 6_000_000_000L && freeRam >= 2_000_000_000L
    val safeCores = cores.coerceAtLeast(1)
    val threads = when {
        low -> minOf(2, safeCores)
        roomy -> minOf(6, safeCores)
        else -> minOf(4, maxOf(2, safeCores - 1))
    }.coerceIn(1, 8)
    return when {
        heat != null && heat >= Heat.SEVERE -> LocalPace(128, 1)
        heat == Heat.MODERATE || saver -> LocalPace(256, minOf(threads, 2))
        heat == Heat.LIGHT -> LocalPace(if (low) 256 else 384, minOf(threads, 4))
        else -> LocalPace(if (low) 256 else 512, threads)
    }
}

internal fun localPace(context: Context): LocalPace {
    val memory = runCatching {
        context.getSystemService(ActivityManager::class.java)?.let { manager ->
            ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
        }
    }.getOrNull()
    val power = context.getSystemService(PowerManager::class.java)
    val heat = runCatching { readHeat(power) }.getOrNull()
    val saver = runCatching { power?.isPowerSaveMode == true }.getOrDefault(false)
    return localPace(memory?.totalMem ?: 0L, memory?.availMem ?: 0L, memory?.lowMemory == true,
        Runtime.getRuntime().availableProcessors(), heat, saver)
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
            Runtime.getRuntime().availableProcessors(), signals.heat, signals.saver == true).let { "${it.threads} threads · ${it.tokens} tokens" },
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

internal enum class DisplayPace(val label: String) {
    AUTO("Automatic"), SAVER("Battery saver"), BALANCED("Balanced"), FLUID("Maximum fluidity"), CUSTOM("Custom")
}

internal fun availableRates(rates: List<Float>): List<Float> =
    rates.filter { it.isFinite() && it > 0 }.distinct().sorted()

internal fun requestedRate(mode: DisplayPace, rates: List<Float>, custom: Float = 0f): Float {
    val choices = availableRates(rates)
    if (choices.isEmpty()) return 0f
    return when (mode) {
        DisplayPace.AUTO -> 0f
        DisplayPace.SAVER -> choices.first()
        DisplayPace.BALANCED -> choices.minByOrNull { kotlin.math.abs(it - 60f) } ?: 0f
        DisplayPace.FLUID -> choices.last()
        DisplayPace.CUSTOM -> choices.firstOrNull { kotlin.math.abs(it - custom) < .1f } ?: 0f
    }
}

internal object DisplayPreferences {
    private fun prefs(context: Context) = context.getSharedPreferences("display-pace", Context.MODE_PRIVATE)
    fun mode(context: Context): DisplayPace = DisplayPace.entries.firstOrNull {
        it.name == prefs(context).getString("mode", "")
    } ?: DisplayPace.AUTO
    fun custom(context: Context) = prefs(context).getFloat("custom", 0f)
    fun save(context: Context, mode: DisplayPace, custom: Float) {
        prefs(context).edit().putString("mode", mode.name).putFloat("custom", custom).apply()
    }
    fun rates(view: android.view.View): List<Float> {
        val display = view.display ?: return emptyList()
        val current = display.mode
        return availableRates(display.supportedModes.filter {
            it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight
        }.map { it.refreshRate })
    }
    fun apply(activity: android.app.Activity) {
        val window = activity.window
        val target = requestedRate(mode(activity), rates(window.decorView), custom(activity))
        val attrs = window.attributes
        if (attrs.preferredRefreshRate != target) {
            attrs.preferredRefreshRate = target
            window.attributes = attrs
        }
    }
}

@Composable
private fun DisplayPaceControls() {
    val activity = LocalActivity.current ?: return
    val view = LocalView.current
    var mode by remember { mutableStateOf(DisplayPreferences.mode(activity)) }
    var custom by remember { mutableFloatStateOf(DisplayPreferences.custom(activity)) }
    val rates = DisplayPreferences.rates(view)
    fun choose(next: DisplayPace, rate: Float = custom) {
        mode = next
        custom = rate
        DisplayPreferences.save(activity, next, rate)
        DisplayPreferences.apply(activity)
    }
    Text("Display fluidity", style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DisplayPace.entries.forEach { option ->
            FilterChip(selected = mode == option, onClick = { choose(option) }, label = { Text(option.label) })
        }
    }
    if (mode == DisplayPace.CUSTOM) {
        if (rates.isEmpty()) Text("No display modes reported.")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            rates.forEach { rate ->
                FilterChip(selected = custom == rate, onClick = { choose(mode, rate) },
                    label = { Text(String.format(Locale.getDefault(), "%.1f Hz", rate)) })
            }
        }
    }
    val preferred = requestedRate(mode, rates, custom)
    Text(if (preferred == 0f) "Requested: system default" else String.format(Locale.getDefault(), "Requested: %.1f Hz", preferred))
    Text("Android decides the actual display rate. Higher rates may use more power; this does not guarantee a matching frame rate.",
        style = MaterialTheme.typography.bodySmall)
}

@Composable
fun DevicePanel() {
    val context = LocalContext.current.applicationContext
    val view = LocalView.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Device resources", style = MaterialTheme.typography.titleLarge)
        DisplayPaceControls()
        val host = LocalActivity.current as? MainActivity
        if (Build.VERSION.SDK_INT >= 31 && host != null) {
            val meter = host.motionMeter
            Text("Animation timing", style = MaterialTheme.typography.titleMedium)
            Text("Start a 30-second sample, try typing and swiping, then return here. Only Auvia window timings are measured. Leaving the app stops the sample.",
                style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { if (meter.active) meter.stop() else meter.start(host.window) }) {
                Text(if (meter.active) "Stop sample" else "Measure frame timing")
            }
            meter.report?.let { result ->
                if (result.count == 0) Text("No usable timing data. Try interacting with Auvia during the sample.")
                else Text(String.format(Locale.getDefault(),
                    "%d of %d frames missed their deadline · 95th percentile %.2f ms",
                    result.late, result.count, result.p95Nanos / 1000000.0))
                if (result.missing > 0) Text("Unavailable timing samples: " + result.missing)
                TextButton(onClick = meter::clear) { Text("Clear timing results") }
            }
        }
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
            Text("Local snapshot only. Auvia does not save or upload these readings. For GGUF chat, each request uses a smaller token and thread budget when Android reports heat, low memory or battery saver. The selected model stays unchanged.")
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
