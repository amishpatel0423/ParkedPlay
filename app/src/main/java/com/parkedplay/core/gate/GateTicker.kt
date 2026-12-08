package com.parkedplay.core.gate

import android.os.Handler
import android.os.Looper

/** Re-evaluates the gate several times a second so time-based rules (stale data, stop confirmation) apply. */
class GateTicker(private val gate: GateRepository, private val intervalMs: Long = 250) {
    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            gate.tick()
            handler.postDelayed(this, intervalMs)
        }
    }

    fun start() {
        if (running) return
        running = true
        handler.post(tick)
    }

    fun stop() {
        running = false
        handler.removeCallbacks(tick)
    }
}
