package com.parkedplay.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.parkedplay.AppGraph
import com.parkedplay.BuildConfig
import com.parkedplay.core.gate.DebugOverride
import com.parkedplay.core.gate.GateRepository
import com.parkedplay.core.gate.PlaybackPolicy
import com.parkedplay.core.mirror.ForegroundApp
import com.parkedplay.core.mirror.MirrorService
import com.parkedplay.core.sources.Source
import kotlinx.coroutines.delay

@Composable
fun PhoneApp() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Text("▶") }, label = { Text("Play") })
                NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Text("⚙") }, label = { Text("Settings") })
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("ParkedPlay", style = MaterialTheme.typography.headlineMedium)
            CarStatusCard()
            if (tab == 0) PlayTab() else SettingsTab()
        }
    }
}

@Composable
private fun CarStatusCard() {
    val policy by AppGraph.guard.policy.collectAsStateWithLifecycle()
    val diag by AppGraph.gate.diagnostics.collectAsStateWithLifecycle()
    val override by AppGraph.gate.debugOverride.collectAsStateWithLifecycle()
    val color = when {
        !policy.carConnected -> MaterialTheme.colorScheme.surfaceVariant
        policy.videoAllowed -> Color(0xFF1B5E20)
        else -> Color(0xFF7F1D1D)
    }
    Card(colors = CardDefaults.cardColors(containerColor = color)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val headline = when {
                !policy.carConnected -> "Car: not connected (phone playback only)"
                policy.videoAllowed -> "Car: parked — video allowed"
                else -> "Car: ${policy.reason?.title ?: "video blocked"}"
            }
            Text(headline, fontWeight = FontWeight.Bold)
            if (policy.carConnected) {
                if (!policy.videoAllowed) Text(policy.reason?.detail.orEmpty(), style = MaterialTheme.typography.bodySmall)
                Text(diagnosticsLine(diag), style = MaterialTheme.typography.bodySmall)
            }
            if (override != DebugOverride.NONE) {
                Text("DEBUG OVERRIDE ACTIVE: $override", color = Color(0xFFFFD54F), fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun diagnosticsLine(d: GateRepository.Diagnostics): String {
    val speed = d.lastSpeedMps?.let { "%.1f km/h".format(it * 3.6f) } ?: "—"
    val age = d.lastSampleAgeMs?.let { "${it} ms ago" } ?: "never"
    return "Signal: ${d.mode ?: "-"} · speed $speed · last update $age · ${d.samplesPerMinute}/min"
}

@Composable
private fun PlayTab() {
    val context = LocalContext.current
    val player = AppGraph.player
    val source by player.source.collectAsStateWithLifecycle()
    val isPlaying by player.isPlaying.collectAsStateWithLifecycle()
    val message by player.message.collectAsStateWithLifecycle()
    val policy by AppGraph.guard.policy.collectAsStateWithLifecycle()
    val recents by AppGraph.settings.recents.collectAsStateWithLifecycle()
    val mirrorActive by AppGraph.mirror.active.collectAsStateWithLifecycle()
    var url by rememberSaveable { mutableStateOf("") }
    var urlError by remember { mutableStateOf<String?>(null) }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "Local video"
            player.open(Source.LocalFile(uri.toString(), name))
        }
    }
    val capture = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            MirrorService.start(context, result.resultCode, data)
            player.open(Source.Mirror)
        }
    }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        capture.launch(context.getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
    }

    SectionCard("Source") {
        OutlinedTextField(
            value = url,
            onValueChange = { url = it; urlError = null },
            label = { Text("YouTube / web page / video URL") },
            singleLine = true,
            isError = urlError != null,
            supportingText = urlError?.let { { Text(it) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { openUrl(url) { urlError = it } }),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { openUrl(url) { urlError = it } }) { Text("Play URL") }
            OutlinedButton(onClick = { pickFile.launch(arrayOf("video/*", "audio/*")) }) { Text("Local file") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (mirrorActive) {
                OutlinedButton(onClick = { AppGraph.mirror.stop(); if (source == Source.Mirror) player.stop() }) { Text("Stop mirroring") }
                if (source != Source.Mirror) TextButton(onClick = { player.open(Source.Mirror) }) { Text("Show mirror") }
            } else {
                OutlinedButton(onClick = {
                    val needsNotif = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    if (needsNotif) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else capture.launch(context.getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
                }) { Text("Mirror phone screen (experimental)") }
            }
        }
    }

    SectionCard("Now playing") {
        Text(source?.title ?: "Nothing selected", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
        if (policy.carConnected) {
            Text("Video is shown on the car screen. Use these controls or the car buttons.", style = MaterialTheme.typography.bodySmall)
        } else {
            VideoArea(source, policy, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Controls(isPlaying, source)
    }

    if (recents.isNotEmpty()) {
        SectionCard("Recent") {
            recents.forEach { s ->
                TextButton(onClick = { player.open(s) }) {
                    Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            TextButton(onClick = { AppGraph.settings.clearRecents() }) { Text("Clear recents") }
        }
    }
}

private fun openUrl(url: String, onError: (String) -> Unit) {
    val source = Source.fromUserInput(url)
    if (source == null) onError("Enter an http(s) link") else AppGraph.player.open(source)
}

@Composable
private fun Controls(isPlaying: Boolean, source: Source?) {
    val player = AppGraph.player
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var volume by remember { mutableFloatStateOf(player.player.volume) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    val exo = source is Source.MediaUrl || source is Source.LocalFile

    LaunchedEffect(source) {
        while (true) {
            position = player.player.currentPosition
            duration = player.player.duration.takeIf { it > 0 } ?: 0L
            delay(500)
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (exo) FilledTonalButton(onClick = { player.seekBy(-10_000) }) { Text("−10s") }
        Button(onClick = { player.togglePlayPause() }, enabled = source != null && source != Source.Mirror) {
            Text(if (isPlaying) "Pause" else "Play")
        }
        if (exo) FilledTonalButton(onClick = { player.seekBy(10_000) }) { Text("+10s") }
        OutlinedButton(onClick = { player.stop() }, enabled = source != null) { Text("Stop") }
    }
    if (exo && duration > 0) {
        Slider(
            value = dragging ?: (position.toFloat() / duration).coerceIn(0f, 1f),
            onValueChange = { dragging = it },
            onValueChangeFinished = { dragging?.let { player.seekTo((it * duration).toLong()) }; dragging = null },
        )
        Text("${formatTime(position)} / ${formatTime(duration)}", style = MaterialTheme.typography.bodySmall)
    }
    if (exo) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Volume", Modifier.width(64.dp))
            Slider(value = volume, onValueChange = { volume = it; player.setVolume(it) })
        }
    } else if (source is Source.WebPage) {
        Text("Web pages use the page's own seek/volume controls (tap on the video).", style = MaterialTheme.typography.bodySmall)
    }
}

private fun formatTime(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

@Composable
private fun SettingsTab() {
    val context = LocalContext.current
    val allowAudio by AppGraph.settings.allowAudioWhileDriving.collectAsStateWithLifecycle()
    val override by AppGraph.gate.debugOverride.collectAsStateWithLifecycle()
    var usageAccess by remember { mutableStateOf(ForegroundApp.hasUsageAccess(context)) }
    var locationGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
    }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { locationGranted = it }

    SectionCard("Playback") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Keep audio playing while driving")
                Text(
                    "Video is always hidden while driving. With this on, sound continues. " +
                        "It never continues when speed data is missing.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(checked = allowAudio, onCheckedChange = { AppGraph.settings.setAllowAudioWhileDriving(it) })
        }
    }

    SectionCard("Permissions") {
        Text("Location (phone GPS speed) — needed only for the Android 17 parked-video mode (Path D).", style = MaterialTheme.typography.bodySmall)
        if (locationGranted) Text("✓ Granted") else OutlinedButton(onClick = { locationLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION) }) { Text("Grant location") }
        HorizontalDivider()
        Text("Usage access — optional, lets the DRM message in mirror mode name the app (e.g. Netflix).", style = MaterialTheme.typography.bodySmall)
        if (usageAccess) Text("✓ Granted") else OutlinedButton(onClick = {
            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }) { Text("Open usage access settings") }
        TextButton(onClick = { usageAccess = ForegroundApp.hasUsageAccess(context) }) { Text("Refresh") }
    }

    if (AppGraph.gate.debugOverrideAvailable) {
        SectionCard("Debug: simulate car state") {
            Text(
                "For testing the safety gate in the Desktop Head Unit. Resets every time the car connects. " +
                    "A real speed reading above ~1 km/h always wins over \"Simulate parked\".",
                style = MaterialTheme.typography.bodySmall,
            )
            DebugOverride.entries.forEach { option ->
                Row(
                    Modifier.fillMaxWidth().selectable(selected = override == option, onClick = { AppGraph.gate.setDebugOverride(option) }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = override == option, onClick = { AppGraph.gate.setDebugOverride(option) })
                    Text(
                        when (option) {
                            DebugOverride.NONE -> "Off (use real car data)"
                            DebugOverride.SIMULATE_PARKED -> "Simulate parked"
                            DebugOverride.SIMULATE_DRIVING -> "Simulate driving"
                        },
                    )
                }
            }
        }
    }

    Text("ParkedPlay ${BuildConfig.VERSION_NAME} (${if (BuildConfig.DEBUG) "debug" else "release"})", style = MaterialTheme.typography.bodySmall)
    Spacer(Modifier.padding(8.dp))
}

@Composable
fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}
