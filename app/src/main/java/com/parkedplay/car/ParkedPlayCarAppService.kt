package com.parkedplay.car

import android.content.Intent
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.SessionInfo
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.parkedplay.AppGraph
import com.parkedplay.BuildConfig
import com.parkedplay.core.gate.GateTicker
import com.parkedplay.core.gate.SignalMode

/**
 * Path A entry point. Declared in the NAVIGATION category because the navigation templates are the
 * only Car App Library templates that give an app a raw drawing Surface. See KNOWN_LIMITATIONS.md.
 */
class ParkedPlayCarAppService : CarAppService() {

    override fun createHostValidator(): HostValidator =
        if (BuildConfig.DEBUG) {
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            HostValidator.Builder(applicationContext)
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
                .build()
        }

    override fun onCreateSession(sessionInfo: SessionInfo): Session = ParkedPlaySession()
}

class ParkedPlaySession : Session() {

    private var speedMonitor: SpeedMonitor? = null
    private val ticker = GateTicker(AppGraph.gate)

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                AppGraph.gate.onCarSessionStarted(SignalMode.CAR_SPEED)
                speedMonitor = SpeedMonitor(carContext, AppGraph.gate).also { it.start() }
                ticker.start()
            }

            override fun onDestroy(owner: LifecycleOwner) {
                speedMonitor?.stop()
                ticker.stop()
                AppGraph.player.pause()
                AppGraph.mirror.detachOutput()
                AppGraph.gate.onCarSessionEnded()
            }
        })
    }

    override fun onCreateScreen(intent: Intent): Screen = VideoScreen(carContext)
}
