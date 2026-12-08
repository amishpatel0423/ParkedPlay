package com.parkedplay

import android.os.Bundle
import android.util.Log
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.core.content.ContextCompat
import com.parkedplay.core.gate.GateTicker
import com.parkedplay.core.gate.SignalMode
import com.parkedplay.parked.CarDisplayScreen
import com.parkedplay.parked.PhoneGpsSpeed
import com.parkedplay.ui.PhoneApp

/**
 * Phone UI, and — when Android Auto projects this activity onto the car display (Path D,
 * Android 17+ parked video apps) — the large-target car layout.
 */
class MainActivity : ComponentActivity() {

    private var onCarDisplay = false
    private var gps: PhoneGpsSpeed? = null
    private var ticker: GateTicker? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onCarDisplay = ContextCompat.getDisplayOrDefault(this).displayId != Display.DEFAULT_DISPLAY
        if (onCarDisplay) {
            Log.i("ParkedGate", "MainActivity running on car display -> Path D")
            AppGraph.gate.onCarSessionStarted(SignalMode.SYSTEM_AND_PHONE_GPS)
            gps = PhoneGpsSpeed(this, AppGraph.gate)
            ticker = GateTicker(AppGraph.gate)
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface {
                    if (onCarDisplay) CarDisplayScreen(onBack = { finish() }) else PhoneApp()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        gps?.start()
        ticker?.start()
    }

    override fun onResume() {
        super.onResume()
        // Path D assumption: Android Auto only lets a parked video app be visible/resumed when parked.
        if (onCarDisplay) AppGraph.gate.onSystemRestriction(active = false)
    }

    override fun onPause() {
        if (onCarDisplay) {
            AppGraph.gate.onSystemRestriction(active = true)
            AppGraph.player.pause()
        }
        super.onPause()
    }

    override fun onStop() {
        gps?.stop()
        ticker?.stop()
        super.onStop()
    }

    override fun onDestroy() {
        if (onCarDisplay && !isChangingConfigurations) {
            AppGraph.gate.onCarSessionEnded()
        }
        super.onDestroy()
    }
}
