package com.parkedplay.core.gate

import kotlin.math.abs

/** One speed reading. [metersPerSecond] is null when the car/GPS reports the value as unavailable. */
data class SpeedSample(val metersPerSecond: Float?, val receivedAtMs: Long)

/** Debug-only test hook. Never persisted; reset at the start of every car session. */
enum class DebugOverride { NONE, SIMULATE_PARKED, SIMULATE_DRIVING }

enum class SignalMode {
    /** Path A: Car App Library session, speed from CarHardwareManager/CarInfo. */
    CAR_SPEED,

    /** Path D: activity shown on the car display (system hides it while driving) AND phone GPS speed. */
    SYSTEM_AND_PHONE_GPS,
}

enum class BlockReason(val title: String, val detail: String) {
    NO_DATA("Video off: no speed data", "Video stays off until the car reports that it is stopped."),
    STALE_DATA("Video off: speed data stopped", "Speed updates stopped arriving, so video is off to be safe."),
    NO_PERMISSION("Video off: speed permission denied", "Grant ParkedPlay the car speed / location permission on your phone."),
    CONFIRMING_STOP("Confirming the car is stopped…", "Video unlocks after the car has been stopped for 2 seconds."),
    DRIVING("Video paused while driving", "Video resumes when the car is parked."),
    SYSTEM_RESTRICTED("Video paused while driving", "Android Auto reports driving restrictions."),
    SIMULATED_DRIVING("Video paused while driving", "Simulated driving (debug toggle)."),
}

sealed interface GateState {
    val videoAllowed: Boolean

    data class Parked(val simulated: Boolean) : GateState {
        override val videoAllowed: Boolean get() = true
    }

    data class Blocked(val reason: BlockReason) : GateState {
        override val videoAllowed: Boolean get() = false
    }
}

private val AUDIO_OK_REASONS = setOf(
    BlockReason.DRIVING,
    BlockReason.SYSTEM_RESTRICTED,
    BlockReason.SIMULATED_DRIVING,
    BlockReason.CONFIRMING_STOP,
)

/**
 * Audio may keep playing while video is blocked only if the user enabled it AND we actually know
 * the car is (or was just) moving. Missing/stale data or a denied permission never allows audio.
 */
fun GateState.audioAllowed(allowAudioWhileDriving: Boolean): Boolean = when (this) {
    is GateState.Parked -> true
    is GateState.Blocked -> allowAudioWhileDriving && reason in AUDIO_OK_REASONS
}

/**
 * Decides whether video may be shown on the car screen. Pure Kotlin, no Android dependencies.
 * Not thread-safe: call from one thread (the main thread in the app).
 *
 * Rules (see PLAN.md §4):
 *  1. Fail safe: no reading, stale reading, unavailable value or denied permission -> blocked.
 *  2. Moving (|speed| > threshold) -> blocked immediately.
 *  3. Parked only after speed stayed at/below threshold continuously for [Config.parkedHoldMs].
 *  4. Debug override: SIMULATE_DRIVING always blocks; SIMULATE_PARKED never beats real motion
 *     (even a stale motion reading) or an active system restriction.
 */
class ParkedGate {

    data class Config(
        val movingThresholdMps: Float,
        val parkedHoldMs: Long = 2_000,
        val staleAfterMs: Long = 3_000,
    )

    var mode: SignalMode = SignalMode.CAR_SPEED
        private set
    var debugOverride: DebugOverride = DebugOverride.NONE
    val config: Config get() = configFor(mode)

    private var last: SpeedSample? = null
    private var stationarySinceMs: Long? = null
    private var systemRestricted: Boolean? = null
    private var permissionDenied = false

    fun reset(mode: SignalMode) {
        this.mode = mode
        debugOverride = DebugOverride.NONE
        last = null
        stationarySinceMs = null
        systemRestricted = null
        permissionDenied = false
    }

    val lastSample: SpeedSample? get() = last

    fun onSpeed(sample: SpeedSample) {
        last = sample
        if (isStationary(sample.metersPerSecond)) {
            if (stationarySinceMs == null) stationarySinceMs = sample.receivedAtMs
        } else {
            stationarySinceMs = null
        }
    }

    fun onSystemRestriction(active: Boolean) {
        systemRestricted = active
    }

    fun onPermissionDenied() {
        permissionDenied = true
    }

    fun evaluate(nowMs: Long): GateState {
        if (debugOverride == DebugOverride.SIMULATE_DRIVING) {
            return GateState.Blocked(BlockReason.SIMULATED_DRIVING)
        }
        val real = evaluateReal(nowMs)
        if (debugOverride == DebugOverride.SIMULATE_PARKED) {
            return when {
                real is GateState.Blocked &&
                    (real.reason == BlockReason.DRIVING || real.reason == BlockReason.SYSTEM_RESTRICTED) -> real
                lastKnownMoving() -> GateState.Blocked(BlockReason.DRIVING)
                else -> GateState.Parked(simulated = true)
            }
        }
        return real
    }

    private fun evaluateReal(nowMs: Long): GateState {
        if (mode == SignalMode.SYSTEM_AND_PHONE_GPS) {
            when (systemRestricted) {
                true -> return GateState.Blocked(BlockReason.SYSTEM_RESTRICTED)
                null -> return GateState.Blocked(BlockReason.NO_DATA)
                false -> Unit // fall through to the speed check
            }
        }
        if (permissionDenied) return GateState.Blocked(BlockReason.NO_PERMISSION)
        val sample = last ?: return GateState.Blocked(BlockReason.NO_DATA)
        if (nowMs - sample.receivedAtMs > config.staleAfterMs) return GateState.Blocked(BlockReason.STALE_DATA)
        val v = sample.metersPerSecond
        if (v == null || v.isNaN()) return GateState.Blocked(BlockReason.NO_DATA)
        if (abs(v) > config.movingThresholdMps) return GateState.Blocked(BlockReason.DRIVING)
        val since = stationarySinceMs ?: return GateState.Blocked(BlockReason.CONFIRMING_STOP)
        return if (nowMs - since >= config.parkedHoldMs) {
            GateState.Parked(simulated = false)
        } else {
            GateState.Blocked(BlockReason.CONFIRMING_STOP)
        }
    }

    private fun isStationary(v: Float?): Boolean =
        v != null && !v.isNaN() && abs(v) <= config.movingThresholdMps

    private fun lastKnownMoving(): Boolean {
        val v = last?.metersPerSecond ?: return false
        return !v.isNaN() && abs(v) > config.movingThresholdMps
    }

    companion object {
        /** ~1 km/h: absorbs wheel-speed sensor jitter. */
        val CAR_SPEED_CONFIG = Config(movingThresholdMps = 0.3f)

        /** Phone GPS drifts when stationary; ~3.6 km/h. Combined with the system restriction signal. */
        val PHONE_GPS_CONFIG = Config(movingThresholdMps = 1.0f, staleAfterMs = 5_000)

        fun configFor(mode: SignalMode): Config = when (mode) {
            SignalMode.CAR_SPEED -> CAR_SPEED_CONFIG
            SignalMode.SYSTEM_AND_PHONE_GPS -> PHONE_GPS_CONFIG
        }
    }
}
