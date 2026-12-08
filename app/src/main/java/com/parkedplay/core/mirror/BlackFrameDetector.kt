package com.parkedplay.core.mirror

/**
 * Detects a mirrored screen that stays (almost) pure black, which is what FLAG_SECURE / Widevine
 * protected windows look like inside a screen capture. Detection only: nothing here tries to
 * capture protected content.
 */
class BlackFrameDetector(
    private val framesToTrigger: Int = 3,
    private val darkLuma: Int = 12,
    private val darkFraction: Float = 0.985f,
) {
    private var consecutiveBlack = 0

    /** @param pixels ARGB_8888 pixels of a downscaled frame. @return true when a protected/blank screen is suspected. */
    fun feed(pixels: IntArray): Boolean {
        consecutiveBlack = if (isBlack(pixels)) consecutiveBlack + 1 else 0
        return consecutiveBlack >= framesToTrigger
    }

    fun reset() {
        consecutiveBlack = 0
    }

    fun isBlack(pixels: IntArray): Boolean {
        if (pixels.isEmpty()) return false
        var dark = 0
        for (p in pixels) {
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val luma = (r * 299 + g * 587 + b * 114) / 1000
            if (luma < darkLuma) dark++
        }
        return dark.toFloat() / pixels.size >= darkFraction
    }
}

/** Streaming apps known to use DRM / FLAG_SECURE. Used only to word the message more precisely. */
object DrmApps {
    private val KNOWN = mapOf(
        "com.netflix.mediaclient" to "Netflix",
        "com.disney.disneyplus" to "Disney+",
        "com.amazon.avod.thirdpartyclient" to "Prime Video",
        "com.wbd.stream" to "Max",
        "com.hbo.hbonow" to "Max",
        "com.hulu.plus" to "Hulu",
        "com.peacocktv.peacockandroid" to "Peacock",
        "com.cbs.app" to "Paramount+",
        "com.apple.atve.androidtv.appletv" to "Apple TV",
        "com.apple.atve.android.appletv" to "Apple TV",
    )

    fun nameOf(packageName: String?): String? = packageName?.let { KNOWN[it] }

    fun message(foregroundPackage: String?): String {
        val name = nameOf(foregroundPackage)
        return if (name != null) {
            "$name blocks screen capture (DRM). It can't be shown on the car screen. ParkedPlay won't try to bypass this."
        } else {
            "The mirrored screen is black. The app on your phone probably blocks screen capture (DRM / secure window). " +
                "ParkedPlay won't try to bypass this."
        }
    }
}
