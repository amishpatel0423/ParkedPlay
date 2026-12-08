package com.parkedplay.parked

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.parkedplay.core.gate.GateRepository
import com.parkedplay.core.gate.SpeedSample

/**
 * Path D speed signal: the phone's own GPS speed. Android Auto does not give activity-based
 * (non Car App Library) apps the car's speed, so this is the only independent motion signal.
 * No permission or no fix -> no samples -> the gate stays blocked (fail safe).
 */
class PhoneGpsSpeed(private val context: Context, private val gate: GateRepository) {

    private val lm = context.getSystemService(LocationManager::class.java)

    private val listener = LocationListener { location: Location ->
        val mps = if (location.hasSpeed()) location.speed else null
        gate.onSpeed(SpeedSample(mps, SystemClock.elapsedRealtime()))
    }

    @SuppressLint("MissingPermission")
    fun start() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) {
            gate.onPermissionDenied()
            return
        }
        runCatching {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, listener, Looper.getMainLooper())
        }.onFailure { Log.e("ParkedGate", "GPS updates unavailable", it) }
    }

    fun stop() {
        lm.removeUpdates(listener)
    }
}
