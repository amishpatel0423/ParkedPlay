package com.parkedplay.parked

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.parkedplay.AppGraph
import com.parkedplay.core.gate.DebugOverride
import com.parkedplay.ui.VideoArea

/**
 * Path D: the layout used when Android Auto projects ParkedPlay's activity onto the car display
 * (Android 17+ parked video apps). Large touch targets (≥ 76 dp), play/pause, back, sources.
 */
@Composable
fun CarDisplayScreen(onBack: () -> Unit) {
    val player = AppGraph.player
    val source by player.source.collectAsStateWithLifecycle()
    val isPlaying by player.isPlaying.collectAsStateWithLifecycle()
    val policy by AppGraph.guard.policy.collectAsStateWithLifecycle()
    val recents by AppGraph.settings.recents.collectAsStateWithLifecycle()
    val override by AppGraph.gate.debugOverride.collectAsStateWithLifecycle()
    var showSources by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        VideoArea(source, policy, Modifier.fillMaxSize(), bigText = true)

        if (showSources) {
            Column(
                Modifier.fillMaxSize().background(Color(0xEE000000)).padding(24.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Sources", color = Color.White, fontSize = 32.sp)
                if (recents.isEmpty()) Text("Add sources on your phone first.", color = Color.White, fontSize = 22.sp)
                recents.forEach { s ->
                    BigButton(s.title, Modifier.fillMaxWidth()) { player.open(s); showSources = false }
                }
                BigButton("Close", Modifier.fillMaxWidth()) { showSources = false }
            }
        }

        if (policy.simulated || override == DebugOverride.SIMULATE_PARKED) {
            Text(
                "SIMULATED ${if (policy.videoAllowed) "PARKED" else "DRIVING"} (debug)",
                color = Color.Black, fontSize = 18.sp,
                modifier = Modifier.align(Alignment.TopCenter).background(Color(0xFFFFD54F)).padding(8.dp),
            )
        }

        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x99000000)).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        ) {
            BigButton("Back") { if (source != null) player.stop() else onBack() }
            BigButton(if (isPlaying) "Pause" else "Play") { player.togglePlayPause() }
            BigButton("Sources") { showSources = true }
        }
    }
}

@Composable
private fun BigButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = modifier.heightIn(min = 76.dp).widthIn(min = 140.dp)) {
        Text(label, fontSize = 26.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
