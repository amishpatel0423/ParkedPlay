package com.parkedplay.car

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.AppManager
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MessageInfo
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.versioning.CarAppApiLevels
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.parkedplay.AppGraph
import com.parkedplay.R
import com.parkedplay.core.gate.DebugOverride
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * The main car screen. A NavigationTemplate is used only because it is the template that hands us
 * the full-screen Surface; the map area shows our video. Buttons: play/pause, sources, back, and
 * (debug builds) the parked/driving simulator.
 */
class VideoScreen(carContext: CarContext) : Screen(carContext) {

    private val renderer = CarSurfaceRenderer(carContext)

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                carContext.getCarService(AppManager::class.java).setSurfaceCallback(renderer)
            }

            override fun onDestroy(owner: LifecycleOwner) {
                carContext.getCarService(AppManager::class.java).setSurfaceCallback(null)
                renderer.release()
            }
        })
        lifecycleScope.launch {
            combine(
                AppGraph.guard.policy,
                AppGraph.player.isPlaying,
                AppGraph.player.source,
                AppGraph.gate.debugOverride,
            ) { a, b, c, d -> listOf(a, b, c, d) }.collect { invalidate() }
        }
    }

    override fun onGetTemplate(): Template {
        val policy = AppGraph.guard.policy.value
        val playing = AppGraph.player.isPlaying.value
        val source = AppGraph.player.source.value

        val strip = ActionStrip.Builder()
            .addAction(iconAction(if (playing) R.drawable.ic_pause else R.drawable.ic_play) {
                AppGraph.player.togglePlayPause()
                AppGraph.player.message.value?.let { CarToast.makeText(carContext, it, CarToast.LENGTH_LONG).show() }
            })
            .addAction(iconAction(R.drawable.ic_list) { screenManager.push(SourcePickerScreen(carContext)) })
            .addAction(iconAction(R.drawable.ic_back) {
                if (AppGraph.player.source.value != null) AppGraph.player.stop() else carContext.finishCarApp()
            })
        if (AppGraph.gate.debugOverrideAvailable) {
            strip.addAction(iconAction(R.drawable.ic_bug) {
                AppGraph.gate.cycleDebugOverride()
                val label = when (AppGraph.gate.debugOverride.value) {
                    DebugOverride.NONE -> "Debug: real car data"
                    DebugOverride.SIMULATE_PARKED -> "Debug: simulate PARKED"
                    DebugOverride.SIMULATE_DRIVING -> "Debug: simulate DRIVING"
                }
                CarToast.makeText(carContext, label, CarToast.LENGTH_SHORT).show()
            })
        }

        val builder = NavigationTemplate.Builder().setActionStrip(strip.build())
        if (carContext.carAppApiLevel >= CarAppApiLevels.LEVEL_2) {
            // Pan mode lets the user scroll web pages on the car screen (SurfaceCallback.onScroll).
            builder.setMapActionStrip(ActionStrip.Builder().addAction(Action.PAN).build())
            builder.setPanModeListener { }
        }
        if (source != null && !policy.videoAllowed) {
            val reason = policy.reason
            val info = MessageInfo.Builder(reason?.title ?: "Video paused while driving")
            val text = buildString {
                append(reason?.detail.orEmpty())
                if (policy.audioAllowed) append(" Audio continues.")
            }.trim()
            if (text.isNotEmpty()) info.setText(text)
            builder.setNavigationInfo(info.build())
        }
        return builder.build()
    }

    private fun iconAction(icon: Int, onClick: () -> Unit): Action =
        Action.Builder()
            .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, icon)).build())
            .setOnClickListener(onClick)
            .build()
}
