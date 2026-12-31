package dev.auvia

import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal data class FrameReport(val count: Int, val late: Int, val missing: Long, val p95Nanos: Long)

internal class FrameSamples {
    private val timings = ArrayList<Long>()
    private var late = 0
    private var missing = 0L

    @Synchronized fun add(total: Long, deadline: Long, dropped: Int) {
        missing += dropped.coerceAtLeast(0)
        if (total <= 0 || deadline <= 0 || timings.size >= 20000) {
            missing++
            return
        }
        timings.add(total)
        if (total > deadline) late++
    }

    @Synchronized fun report(): FrameReport {
        val sorted = timings.sorted()
        return FrameReport(sorted.size, late, missing,
            if (sorted.isEmpty()) 0L else sorted[(sorted.size * 95 - 1) / 100])
    }
}

// Owned by the activity, so leaving Device resources for Chat keeps sampling.
// No frame contents, user input, or identifiers are retained.
internal class MotionMeter {
    var active by mutableStateOf(false)
        private set
    var report by mutableStateOf<FrameReport?>(null)
        private set
    private var finish: Runnable? = null
    private val main = Handler(Looper.getMainLooper())

    fun start(window: Window) {
        if (Build.VERSION.SDK_INT < 31 || active) return
        val samples = FrameSamples()
        val worker = HandlerThread("AuviaFrameMetrics").apply { start() }
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, dropped ->
            samples.add(metrics.getMetric(FrameMetrics.TOTAL_DURATION),
                metrics.getMetric(FrameMetrics.DEADLINE), dropped)
        }
        try {
            window.addOnFrameMetricsAvailableListener(listener, Handler(worker.looper))
        } catch (_: RuntimeException) {
            worker.quitSafely()
            report = samples.report()
            return
        }
        report = null
        active = true
        finish = Runnable {
            window.removeOnFrameMetricsAvailableListener(listener)
            worker.quitSafely()
            report = samples.report()
            active = false
            finish = null
        }.also { main.postDelayed(it, 30000L) }
    }

    fun stop() {
        finish?.let { main.removeCallbacks(it); it.run() }
    }

    fun clear() { report = null }
}
