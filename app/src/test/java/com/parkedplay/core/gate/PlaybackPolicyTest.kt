package com.parkedplay.core.gate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPolicyTest {

    @Test
    fun `no car connected means normal phone playback`() {
        val p = PlaybackPolicy.from(carConnected = false, gate = GateState.Blocked(BlockReason.NO_DATA), allowAudioWhileDriving = false)
        assertTrue(p.videoAllowed)
        assertTrue(p.audioAllowed)
    }

    @Test
    fun `car connected and parked allows video`() {
        val p = PlaybackPolicy.from(true, GateState.Parked(simulated = true), false)
        assertTrue(p.videoAllowed)
        assertTrue(p.simulated)
        assertEquals(null, p.reason)
    }

    @Test
    fun `car connected and driving blocks video and respects the audio setting`() {
        val off = PlaybackPolicy.from(true, GateState.Blocked(BlockReason.DRIVING), false)
        assertFalse(off.videoAllowed)
        assertFalse(off.audioAllowed)
        assertEquals(BlockReason.DRIVING, off.reason)

        val on = PlaybackPolicy.from(true, GateState.Blocked(BlockReason.DRIVING), true)
        assertFalse(on.videoAllowed)
        assertTrue(on.audioAllowed)
    }

    @Test
    fun `car connected without data blocks everything`() {
        val p = PlaybackPolicy.from(true, GateState.Blocked(BlockReason.STALE_DATA), true)
        assertFalse(p.videoAllowed)
        assertFalse(p.audioAllowed)
    }
}
