package com.parkedplay.car

import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.car.app.CarContext
import androidx.car.app.hardware.CarHardwareManager
import androidx.car.app.hardware.common.CarValue
import androidx.car.app.hardware.common.OnCarDataAvailableListener
import androidx.car.app.hardware.info.CarInfo
import androidx.car.app.hardware.info.Speed
import com.parkedplay.core.gate.GateRepository
import com.parkedplay.core.gate.SpeedSample

/**
 * Feeds CarHardwareManager speed into the gate. Android Auto exposes speed to Car App Library apps,
 * but not gear, parking brake or a driving state, so speed is the only signal (see KNOWN_LIMITATIONS.md).
 */
class SpeedMonitor(private val carContext: CarContext, private val gate: GateRepository) {

    private var carInfo: CarInfo? = null

    private val listener = OnCarDataAvailableListener<Speed> { speed ->
        gate.onSpeed(SpeedSample(speed.toMetersPerSecond(), SystemClock.elapsedRealtime()))
    }

    fun start() {
        if (carContext.checkSelfPermission(CAR_SPEED) == PackageManager.PERMISSION_GRANTED) {
            register()
            return
        }
        runCatching {
            carContext.requestPermissions(listOf(CAR_SPEED)) { granted, _ ->
                if (CAR_SPEED in granted) register() else gate.onPermissionDenied()
            }
        }.onFailure {
            Log.e(TAG, "requestPermissions failed", it)
            gate.onPermissionDenied()
        }
    }

    private fun register() {
        runCatching {
            val info = carContext.getCarService(CarHardwareManager::class.java).carInfo
            info.addSpeedListener(carContext.mainExecutor, listener)
            carInfo = info
            Log.i(TAG, "speed listener registered")
        }.onFailure {
            // Gate stays at NO_DATA -> video stays blocked (fail safe).
            Log.e(TAG, "speed unavailable", it)
        }
    }

    fun stop() {
        runCatching { carInfo?.removeSpeedListener(listener) }
        carInfo = null
    }

    private fun Speed.toMetersPerSecond(): Float? =
        rawSpeedMetersPerSecond.successValue() ?: displaySpeedMetersPerSecond.successValue()

    private fun CarValue<Float>.successValue(): Float? =
        if (status == CarValue.STATUS_SUCCESS) value else null

    private companion object {
        const val TAG = "ParkedGate"
        const val CAR_SPEED = "com.google.android.gms.permission.CAR_SPEED"
    }
}
