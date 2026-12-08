package com.parkedplay.core.gate

/** What playback is allowed to do right now, combining car connection, gate state and settings. */
data class PlaybackPolicy(
    val carConnected: Boolean,
    val videoAllowed: Boolean,
    val audioAllowed: Boolean,
    val reason: BlockReason?,
    val simulated: Boolean,
) {
    companion object {
        val PHONE_ONLY = PlaybackPolicy(
            carConnected = false, videoAllowed = true, audioAllowed = true, reason = null, simulated = false,
        )

        fun from(carConnected: Boolean, gate: GateState, allowAudioWhileDriving: Boolean): PlaybackPolicy {
            if (!carConnected) return PHONE_ONLY
            return when (gate) {
                is GateState.Parked -> PlaybackPolicy(
                    carConnected = true, videoAllowed = true, audioAllowed = true,
                    reason = null, simulated = gate.simulated,
                )
                is GateState.Blocked -> PlaybackPolicy(
                    carConnected = true,
                    videoAllowed = false,
                    audioAllowed = gate.audioAllowed(allowAudioWhileDriving),
                    reason = gate.reason,
                    simulated = gate.reason == BlockReason.SIMULATED_DRIVING,
                )
            }
        }
    }
}
