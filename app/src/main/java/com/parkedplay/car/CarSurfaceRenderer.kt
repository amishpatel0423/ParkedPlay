package com.parkedplay.car

import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.util.Log
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer

/**
 * Bridges the car's Surface to ordinary Android views: a private VirtualDisplay renders into the
 * car Surface, and a Presentation (CarPresentation) shows our video/web/mirror views on it.
 */
class CarSurfaceRenderer(private val carContext: CarContext) : SurfaceCallback {

    private var virtualDisplay: VirtualDisplay? = null
    private var presentation: CarPresentation? = null

    override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
        val surface = surfaceContainer.surface ?: return
        release()
        val dm = carContext.getSystemService(DisplayManager::class.java)
        val vd = dm.createVirtualDisplay(
            "ParkedPlayCar",
            surfaceContainer.width,
            surfaceContainer.height,
            surfaceContainer.dpi,
            surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
        )
        virtualDisplay = vd
        presentation = CarPresentation(carContext, vd.display).also { p ->
            runCatching { p.show() }.onFailure { Log.e(TAG, "presentation failed", it) }
        }
        Log.i(TAG, "car surface ${surfaceContainer.width}x${surfaceContainer.height} @${surfaceContainer.dpi}dpi")
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        presentation?.setVisibleArea(visibleArea)
    }

    override fun onStableAreaChanged(stableArea: Rect) = Unit

    override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) = release()

    override fun onClick(x: Float, y: Float) {
        presentation?.dispatchTap(x, y)
    }

    override fun onScroll(distanceX: Float, distanceY: Float) {
        presentation?.scrollBy(distanceX, distanceY)
    }

    fun release() {
        presentation?.let { runCatching { it.dismiss() } }
        presentation = null
        virtualDisplay?.release()
        virtualDisplay = null
    }

    private companion object {
        const val TAG = "CarSurface"
    }
}
