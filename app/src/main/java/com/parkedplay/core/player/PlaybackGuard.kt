package com.parkedplay.core.player

import android.util.Log
import com.parkedplay.core.gate.GateRepository
import com.parkedplay.core.gate.PlaybackPolicy
import com.parkedplay.core.mirror.MirrorController
import com.parkedplay.core.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Enforces the playback policy on everything that can produce video/audio.
 * Screens additionally hide video views when [policy] says video is not allowed; this class
 * makes sure playback itself stops even if no screen is visible.
 */
class PlaybackGuard(
    private val gate: GateRepository,
    private val settings: SettingsRepository,
    scope: CoroutineScope,
) {
    lateinit var player: PlayerController
    lateinit var mirror: MirrorController

    /** Synchronous read for decisions that can't wait for a flow emission (e.g. pressing play). */
    fun currentPolicy(): PlaybackPolicy = PlaybackPolicy.from(
        carConnected = gate.carConnected.value,
        gate = gate.state.value,
        allowAudioWhileDriving = settings.allowAudioWhileDriving.value,
    )

    val policy: StateFlow<PlaybackPolicy> =
        combine(gate.carConnected, gate.state, settings.allowAudioWhileDriving) { connected, state, audio ->
            PlaybackPolicy.from(connected, state, audio)
        }.stateIn(scope, SharingStarted.Eagerly, currentPolicy())

    init {
        scope.launch {
            policy.collect { p -> enforce(p) }
        }
    }

    private fun enforce(p: PlaybackPolicy) {
        if (p.videoAllowed) return
        Log.i("ParkedGate", "enforcing block: reason=${p.reason} audioAllowed=${p.audioAllowed}")
        if (!p.audioAllowed) player.pause()
        // Mirroring has no "audio only" mode we control: always cut the picture.
        mirror.detachOutput()
    }
}
