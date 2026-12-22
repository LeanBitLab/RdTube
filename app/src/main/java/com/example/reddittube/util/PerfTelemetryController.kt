package com.lean.reddittube.util

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.exp

/** Buffer sizes for the next player. The defaults are the values for playback without stalls. */
data class PerfParams(
    val bufferPlayMs: Int = 300,
    val bufferRebufferMs: Int = 800,
    val bufferMaxMs: Int = 12000
)

/** Share of time lost to stalls, averaged over about the last 60s of watching (an interval weighs 1 - e^(-watch/60s)). */
internal fun nextStallRatio(previous: Float, watchMs: Long, stallMs: Long): Float {
    if (watchMs <= 0L) return previous
    val keep = exp(-watchMs / 60_000f)
    return previous * keep + (1f - keep) * stallMs / (stallMs + watchMs)
}

/** Larger buffers as [stallRatio] grows, at their limit from 5%. Low RAM devices keep the normal maximum. */
internal fun adaptiveBuffers(stallRatio: Float, isLowRam: Boolean, isThrottled: Boolean): PerfParams {
    if (isThrottled) return PerfParams(bufferPlayMs = 250, bufferRebufferMs = 600, bufferMaxMs = 8000)
    val x = (stallRatio / 0.05f).coerceIn(0f, 1f)
    return PerfParams(
        bufferPlayMs = (300 + 700 * x).toInt(),
        bufferRebufferMs = (800 + 1700 * x).toInt(),
        bufferMaxMs = if (isLowRam) 12000 else (12000 + 8000 * x).toInt()
    )
}

/** Sizes player buffers from recent stalls, thermal status and power save mode. */
class PerfTelemetryController private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private val _params = MutableStateFlow(PerfParams())
    val params: StateFlow<PerfParams> = _params.asStateFlow()

    private val pendingStallMs = AtomicLong()
    private val pendingWatchMs = AtomicLong()
    private var stallRatio = 0f
    private val isLowRam = (appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.let { am ->
        val info = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
        am.isLowRamDevice || info.totalMem < 3000L * 1024 * 1024
    } ?: false
    private val startupTimes = java.util.concurrent.CopyOnWriteArrayList<Long>()

    fun recordStartupTime(durationMs: Long) {
        startupTimes.add(durationMs)
        // Keep a rolling window: the list was unbounded and getStartupP95() sorts all of it
        while (startupTimes.size > 200) startupTimes.removeAt(0)
        Log.i("PerfTelemetry", "Video startup latency: ${durationMs}ms (P95: ${getStartupP95()}ms)")
    }

    fun getStartupP95(): Long {
        if (startupTimes.isEmpty()) return 0L
        val sorted = startupTimes.sorted()
        val index = (sorted.size * 0.95).toInt().coerceAtMost(sorted.size - 1)
        return sorted[index]
    }

    @Volatile
    var isPaused: Boolean = false

    init {
        startTelemetryLoop()
    }

    private fun startTelemetryLoop() {
        scope.launch {
            while (isActive) {
                if (!isPaused) {
                    try {
                        updateTelemetry()
                    } catch (e: Exception) {
                        Log.w("PerfTelemetry", "Error updating telemetry: ${e.message}")
                    }
                }
                delay(2000) // Audit every 2 seconds
            }
        }
    }

    private fun updateTelemetry() {
        // A stall with no watch time yet waits for the next interval that has some
        val watchMs = pendingWatchMs.getAndSet(0L)
        if (watchMs > 0L) stallRatio = nextStallRatio(stallRatio, watchMs, pendingStallMs.getAndSet(0L))

        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isHot = Build.VERSION.SDK_INT >= 29 && pm != null &&
            pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE

        _params.value = adaptiveBuffers(stallRatio, isLowRam, isThrottled = isHot || pm?.isPowerSaveMode == true)
    }

    fun recordStall(durationMs: Long) {
        pendingStallMs.addAndGet(durationMs)
    }

    fun recordWatchTime(durationMs: Long) {
        pendingWatchMs.addAndGet(durationMs)
    }

    companion object {
        @Volatile
        private var instance: PerfTelemetryController? = null

        fun getInstance(context: Context): PerfTelemetryController {
            return instance ?: synchronized(this) {
                instance ?: PerfTelemetryController(context).also { instance = it }
            }
        }
    }
}
