package com.parkedplay.core.gate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ParkedGateTest {

    private lateinit var gate: ParkedGate

    @Before
    fun setUp() {
        gate = ParkedGate()
        gate.reset(SignalMode.CAR_SPEED)
    }

    private fun speed(mps: Float?, at: Long) = gate.onSpeed(SpeedSample(mps, at))

    private fun blocked(reason: BlockReason) = GateState.Blocked(reason)

    // --- Fail safe ----------------------------------------------------------------------------

    @Test
    fun `no speed data blocks video`() {
        assertEquals(blocked(BlockReason.NO_DATA), gate.evaluate(nowMs = 10_000))
    }

    @Test
    fun `unavailable speed value blocks video`() {
        speed(null, 0)
        assertEquals(blocked(BlockReason.NO_DATA), gate.evaluate(1_000))
    }

    @Test
    fun `NaN speed value blocks video`() {
        speed(Float.NaN, 0)
        speed(Float.NaN, 2_500)
        assertEquals(blocked(BlockReason.NO_DATA), gate.evaluate(2_600))
    }

    @Test
    fun `stale speed data blocks video even if the last reading was zero`() {
        speed(0f, 0)
        speed(0f, 1_000)
        speed(0f, 2_000)
        assertTrue(gate.evaluate(2_100).videoAllowed)
        // No updates for longer than the stale window.
        assertEquals(blocked(BlockReason.STALE_DATA), gate.evaluate(2_000 + 3_001))
    }

    @Test
    fun `speed permission denied blocks video`() {
        gate.onPermissionDenied()
        speed(0f, 0)
        assertEquals(blocked(BlockReason.NO_PERMISSION), gate.evaluate(5_000))
    }

    // --- Moving -------------------------------------------------------------------------------

    @Test
    fun `moving blocks immediately with no debounce`() {
        speed(0f, 0)
        speed(0f, 2_000)
        assertTrue(gate.evaluate(2_000).videoAllowed)
        speed(1.5f, 2_100)
        assertEquals(blocked(BlockReason.DRIVING), gate.evaluate(2_100))
    }

    @Test
    fun `reversing counts as moving`() {
        speed(-1.0f, 0)
        assertEquals(blocked(BlockReason.DRIVING), gate.evaluate(0))
    }

    @Test
    fun `speed just above threshold is driving`() {
        speed(0.31f, 0)
        assertEquals(blocked(BlockReason.DRIVING), gate.evaluate(0))
    }

    // --- Parked debounce ----------------------------------------------------------------------

    @Test
    fun `stopping requires two seconds of continuous zero speed`() {
        speed(5f, 0)
        speed(0f, 1_000)
        assertEquals(blocked(BlockReason.CONFIRMING_STOP), gate.evaluate(1_000))
        speed(0f, 2_000)
        assertEquals(blocked(BlockReason.CONFIRMING_STOP), gate.evaluate(2_999))
        speed(0f, 3_000)
        assertEquals(GateState.Parked(simulated = false), gate.evaluate(3_000))
    }

    @Test
    fun `sensor jitter below threshold still counts as stopped`() {
        speed(0.1f, 0)
        speed(0.25f, 1_000)
        speed(0.05f, 2_000)
        assertEquals(GateState.Parked(simulated = false), gate.evaluate(2_000))
    }

    @Test
    fun `stop and go traffic never unlocks video`() {
        var t = 0L
        repeat(10) {
            speed(0f, t); t += 1_000
            assertFalse(gate.evaluate(t).videoAllowed)
            speed(2f, t); t += 500
            assertFalse(gate.evaluate(t).videoAllowed)
        }
    }

    @Test
    fun `a single unavailable reading restarts the stop timer`() {
        speed(0f, 0)
        speed(0f, 1_500)
        speed(null, 1_800)
        speed(0f, 2_000)
        assertEquals(blocked(BlockReason.CONFIRMING_STOP), gate.evaluate(2_100))
        speed(0f, 4_000)
        assertEquals(GateState.Parked(simulated = false), gate.evaluate(4_000))
    }

    @Test
    fun `reset forgets previous parked state`() {
        speed(0f, 0)
        speed(0f, 2_000)
        assertTrue(gate.evaluate(2_000).videoAllowed)
        gate.reset(SignalMode.CAR_SPEED)
        assertEquals(blocked(BlockReason.NO_DATA), gate.evaluate(2_000))
    }

    // --- Debug override -----------------------------------------------------------------------

    @Test
    fun `simulate driving always blocks`() {
        speed(0f, 0)
        speed(0f, 2_000)
        gate.debugOverride = DebugOverride.SIMULATE_DRIVING
        assertEquals(blocked(BlockReason.SIMULATED_DRIVING), gate.evaluate(2_000))
    }

    @Test
    fun `simulate parked allows video without speed data`() {
        gate.debugOverride = DebugOverride.SIMULATE_PARKED
        assertEquals(GateState.Parked(simulated = true), gate.evaluate(0))
    }

    @Test
    fun `real motion beats simulate parked`() {
        gate.debugOverride = DebugOverride.SIMULATE_PARKED
        speed(3f, 0)
        assertEquals(blocked(BlockReason.DRIVING), gate.evaluate(0))
    }

    @Test
    fun `stale motion reading still beats simulate parked`() {
        gate.debugOverride = DebugOverride.SIMULATE_PARKED
        speed(3f, 0)
        assertEquals(blocked(BlockReason.DRIVING), gate.evaluate(60_000))
    }

    @Test
    fun `reset clears the debug override`() {
        gate.debugOverride = DebugOverride.SIMULATE_PARKED
        gate.reset(SignalMode.CAR_SPEED)
        assertEquals(DebugOverride.NONE, gate.debugOverride)
        assertFalse(gate.evaluate(0).videoAllowed)
    }

    // --- Path D: system restriction + phone GPS -----------------------------------------------

    @Test
    fun `path D needs both the system signal and a stopped GPS speed`() {
        gate.reset(SignalMode.SYSTEM_AND_PHONE_GPS)
        assertEquals(blocked(BlockReason.NO_DATA), gate.evaluate(0))

        gate.onSystemRestriction(active = false)
        assertEquals(blocked(BlockReason.NO_DATA), gate.evaluate(0))

        speed(0f, 0)
        speed(0f, 2_000)
        assertEquals(GateState.Parked(simulated = false), gate.evaluate(2_000))

        gate.onSystemRestriction(active = true)
        assertEquals(blocked(BlockReason.SYSTEM_RESTRICTED), gate.evaluate(2_000))
    }

    @Test
    fun `path D tolerates more GPS jitter but still blocks real motion`() {
        gate.reset(SignalMode.SYSTEM_AND_PHONE_GPS)
        gate.onSystemRestriction(active = false)
        speed(0.7f, 0)
        speed(0.6f, 2_000)
        assertTrue(gate.evaluate(2_000).videoAllowed)
        speed(2f, 2_500)
        assertEquals(blocked(BlockReason.DRIVING), gate.evaluate(2_500))
    }

    @Test
    fun `system restriction beats simulate parked`() {
        gate.reset(SignalMode.SYSTEM_AND_PHONE_GPS)
        gate.debugOverride = DebugOverride.SIMULATE_PARKED
        gate.onSystemRestriction(active = true)
        assertEquals(blocked(BlockReason.SYSTEM_RESTRICTED), gate.evaluate(0))
    }

    // --- Audio ----------------------------------------------------------------------------------

    @Test
    fun `audio while driving only when enabled and the reason is motion`() {
        val driving = blocked(BlockReason.DRIVING)
        assertFalse(driving.audioAllowed(allowAudioWhileDriving = false))
        assertTrue(driving.audioAllowed(allowAudioWhileDriving = true))
        assertTrue(blocked(BlockReason.SYSTEM_RESTRICTED).audioAllowed(true))
        assertTrue(blocked(BlockReason.SIMULATED_DRIVING).audioAllowed(true))
        assertTrue(blocked(BlockReason.CONFIRMING_STOP).audioAllowed(true))
    }

    @Test
    fun `missing data never allows audio`() {
        assertFalse(blocked(BlockReason.NO_DATA).audioAllowed(true))
        assertFalse(blocked(BlockReason.STALE_DATA).audioAllowed(true))
        assertFalse(blocked(BlockReason.NO_PERMISSION).audioAllowed(true))
    }

    @Test
    fun `parked always allows audio`() {
        assertTrue(GateState.Parked(simulated = false).audioAllowed(false))
    }
}
