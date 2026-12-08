package com.parkedplay

import android.app.Application
import com.parkedplay.core.gate.GateRepository
import com.parkedplay.core.mirror.MirrorController
import com.parkedplay.core.player.PlaybackGuard
import com.parkedplay.core.player.PlayerController
import com.parkedplay.core.settings.SettingsRepository
import kotlinx.coroutines.MainScope

/** Tiny manual dependency graph: one instance of each, shared by phone and car UIs. */
object AppGraph {
    lateinit var app: Application
        private set
    lateinit var settings: SettingsRepository
        private set
    lateinit var gate: GateRepository
        private set
    lateinit var guard: PlaybackGuard
        private set
    lateinit var player: PlayerController
        private set
    lateinit var mirror: MirrorController
        private set

    val scope = MainScope()

    fun init(app: Application) {
        this.app = app
        settings = SettingsRepository(app, scope)
        gate = GateRepository()
        mirror = MirrorController(app)
        guard = PlaybackGuard(gate, settings, scope)
        player = PlayerController(app, guard::currentPolicy, onOpened = settings::addRecent)
        guard.player = player
        guard.mirror = mirror
    }
}

class ParkedPlayApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppGraph.init(this)
    }
}
