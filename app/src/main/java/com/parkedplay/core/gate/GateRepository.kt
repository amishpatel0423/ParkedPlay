package com.parkedplay.core.gate

import android.os.SystemClock
import android.util.Log
import com.parkedplay.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * App-wide holder of the safety gate. All calls must happen on the main thread.
 * Car-side code feeds speed/restriction signals in; playback code reads [state].
 */
class GateRepository(private val clock: () -> Long = SystemClock::elapsedRealtime) {

    data class Diagnostics(
        val mode: SignalMode?,
        val lastSpeedMps: Float?,
        val lastSampleAgeMs: Long?,
        val samplesPerMinute: Int,
    )

    private val gate = ParkedGate()
    private val sampleTimes = ArrayDeque<Long>()

    private val _carConnected = MutableStateFlow(false)
    val carConnected: StateFlow<Boolean> = _carConnected.asStateFlow()

    private val _state = MutableStateFlow<GateState>(GateState.Blocked(BlockReason.NO_DATA))
    val state: StateFlow<GateState> = _state.asStateFlow()

    private val _debugOverride = MutableStateFlow(DebugOverride.NONE)
    val debugOverride: StateFlow<DebugOverride> = _debugOverride.asStateFlow()

    private val _diagnostics = MutableStateFlow(Diagnostics(null, null, null, 0))
    val diagnostics: StateFlow<Diagnostics> = _diagnostics.asStateFlow()

    val debugOverrideAvailable: Boolean get() = BuildConfig.DEBUG

    fun onCarSessionStarted(mode: SignalMode) {
        Log.i(TAG, "car session started, mode=$mode")
        gate.reset(mode)
        sampleTimes.clear()
        _debugOverride.value = DebugOverride.NONE
        _carConnected.value = true
        tick()
    }

    fun onCarSessionEnded() {
        Log.i(TAG, "car session ended")
        gate.reset(gate.mode)
        _debugOverride.value = DebugOverride.NONE
        _carConnected.value = false
        tick()
    }

    fun onSpeed(sample: SpeedSample) {
        gate.onSpeed(sample)
        sampleTimes.addLast(sample.receivedAtMs)
        tick()
    }

    fun onSystemRestriction(active: Boolean) {
        gate.onSystemRestriction(active)
        tick()
    }

    fun onPermissionDenied() {
        Log.w(TAG, "speed/location permission denied")
        gate.onPermissionDenied()
        tick()
    }

    fun setDebugOverride(value: DebugOverride) {
        if (!debugOverrideAvailable) return
        gate.debugOverride = value
        _debugOverride.value = value
        Log.w(TAG, "debug override -> $value")
        tick()
    }

    fun cycleDebugOverride() {
        val next = DebugOverride.entries[(_debugOverride.value.ordinal + 1) % DebugOverride.entries.size]
        setDebugOverride(next)
    }

    /** Re-evaluates time-based rules (stale data, 2 s stop confirmation). Called on every signal and by a ticker. */
    fun tick() {
        val now = clock()
        val next = gate.evaluate(now)
        if (next != _state.value) {
            Log.i(TAG, "gate ${_state.value} -> $next (speed=${gate.lastSample?.metersPerSecond})")
            _state.value = next
        }
        while (sampleTimes.isNotEmpty() && now - sampleTimes.first() > 60_000) sampleTimes.removeFirst()
        val last = gate.lastSample
        _diagnostics.value = Diagnostics(
            mode = if (_carConnected.value) gate.mode else null,
            lastSpeedMps = last?.metersPerSecond,
            lastSampleAgeMs = last?.let { now - it.receivedAtMs },
            samplesPerMinute = sampleTimes.size,
        )
    }

    private companion object {
        const val TAG = "ParkedGate"
    }
}
