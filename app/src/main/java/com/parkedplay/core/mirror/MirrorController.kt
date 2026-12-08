package com.parkedplay.core.mirror

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Experimental phone-screen mirroring. Holds the MediaProjection granted by the user and a single
 * VirtualDisplay (Android 14+ allows only one per consent), whose output surface is swapped as the
 * car screen comes and goes. Main thread only.
 */
class MirrorController(private val context: Context) {

    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active.asStateFlow()

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null

    fun onProjectionGranted(mp: MediaProjection) {
        stop()
        projection = mp
        // Must be registered before createVirtualDisplay on Android 14+.
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                Log.i(TAG, "projection stopped")
                cleanup()
            }
        }, Handler(Looper.getMainLooper()))
        _active.value = true
    }

    /** Sends the mirrored screen to [surface]. */
    fun attachOutput(surface: Surface, width: Int, height: Int, dpi: Int) {
        val mp = projection ?: return
        val vd = display
        if (vd == null) {
            display = runCatching {
                mp.createVirtualDisplay(
                    "ParkedPlayMirror", width, height, dpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    surface, null, null,
                )
            }.onFailure { Log.e(TAG, "createVirtualDisplay failed", it) }.getOrNull()
        } else {
            vd.resize(width, height, dpi)
            vd.surface = surface
        }
    }

    /** Stops drawing the mirror anywhere (the projection itself stays alive). */
    fun detachOutput() {
        display?.surface = null
    }

    fun stop() {
        projection?.stop() ?: cleanup()
    }

    private fun cleanup() {
        display?.release()
        display = null
        projection = null
        _active.value = false
        context.stopService(Intent(context, MirrorService::class.java))
    }

    private companion object {
        const val TAG = "Mirror"
    }
}
