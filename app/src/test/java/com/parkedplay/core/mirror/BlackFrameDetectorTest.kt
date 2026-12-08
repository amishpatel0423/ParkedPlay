package com.parkedplay.core.mirror

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlackFrameDetectorTest {

    private val black = IntArray(100) { 0xFF000000.toInt() }
    private val image = IntArray(100) { i -> if (i % 2 == 0) 0xFF808080.toInt() else 0xFF000000.toInt() }

    @Test
    fun `triggers only after consecutive black frames`() {
        val d = BlackFrameDetector(framesToTrigger = 3)
        assertFalse(d.feed(black))
        assertFalse(d.feed(black))
        assertTrue(d.feed(black))
    }

    @Test
    fun `a normal frame resets the count`() {
        val d = BlackFrameDetector(framesToTrigger = 3)
        d.feed(black); d.feed(black)
        assertFalse(d.feed(image))
        assertFalse(d.feed(black))
    }

    @Test
    fun `dark but not black frames are not flagged`() {
        val dim = IntArray(100) { 0xFF202020.toInt() }
        assertFalse(BlackFrameDetector().isBlack(dim))
    }

    @Test
    fun `small white overlay on black still counts as black`() {
        val mostlyBlack = black.copyOf().also { it[0] = 0xFFFFFFFF.toInt() }
        assertTrue(BlackFrameDetector().isBlack(mostlyBlack))
    }

    @Test
    fun `known DRM apps get a specific message`() {
        assertTrue(DrmApps.message("com.netflix.mediaclient").startsWith("Netflix"))
        assertTrue(DrmApps.message(null).contains("probably blocks screen capture"))
    }
}
