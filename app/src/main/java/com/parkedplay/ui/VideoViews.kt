package com.parkedplay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.parkedplay.AppGraph
import com.parkedplay.core.gate.PlaybackPolicy
import com.parkedplay.core.player.WebCommand
import kotlinx.coroutines.delay
import com.parkedplay.core.sources.Source
import com.parkedplay.core.web.WebViews

/** ExoPlayer output. When [attached] is false the view lets go of the player (video hidden, audio unaffected). */
@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun ExoVideo(attached: Boolean, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            }
        },
        update = { it.player = if (attached) AppGraph.player.player else null },
        onRelease = { it.player = null },
    )
}

/** Web page player. Kept composed while blocked (so audio-only can continue) but made invisible. */
@Composable
fun WebVideo(url: String, policy: PlaybackPolicy, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val webView = remember(url) { WebViews.create(context).apply { loadUrl(url) } }
    DisposableEffect(webView) { onDispose { webView.destroy() } }
    LaunchedEffect(webView) {
        AppGraph.player.webCommands.collect { WebViews.apply(webView, it) }
    }
    val silenced = !policy.videoAllowed && !policy.audioAllowed
    LaunchedEffect(webView, silenced) {
        if (!silenced) {
            webView.onResume()
            return@LaunchedEffect
        }
        // Suspend the page and keep re-pausing so autoplay can't restart sound while blocked.
        webView.onPause()
        while (true) {
            WebViews.apply(webView, WebCommand.PAUSE)
            delay(1_000)
        }
    }
    AndroidView(factory = { webView }, modifier = modifier.alpha(if (policy.videoAllowed) 1f else 0f))
}

/** The video area used by the phone and by the Path D car layout. */
@Composable
fun VideoArea(
    source: Source?,
    policy: PlaybackPolicy,
    modifier: Modifier = Modifier,
    bigText: Boolean = false,
) {
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        when (source) {
            is Source.MediaUrl, is Source.LocalFile ->
                ExoVideo(attached = policy.videoAllowed, modifier = Modifier.fillMaxSize())
            is Source.WebPage ->
                WebVideo(source.url, policy, modifier = Modifier.fillMaxSize())
            Source.Mirror -> CenterMessage(
                "Mirroring is shown on the car screen (Android Auto).", null, bigText,
            )
            null -> CenterMessage("Pick a source", "Paste a URL, choose a local file, or mirror your screen.", bigText)
        }
        if (!policy.videoAllowed && source != null) {
            val reason = policy.reason
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                CenterMessage(
                    reason?.title ?: "Video paused while driving",
                    buildString {
                        append(reason?.detail.orEmpty())
                        if (policy.audioAllowed) append("\nAudio continues (Settings → audio while driving).")
                    },
                    bigText,
                )
            }
        }
    }
}

@Composable
fun CenterMessage(title: String, detail: String?, bigText: Boolean) {
    val titleSize: TextUnit = if (bigText) 40.sp else 20.sp
    val detailSize: TextUnit = if (bigText) 24.sp else 14.sp
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, color = Color.White, fontSize = titleSize, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineSmall)
        if (!detail.isNullOrBlank()) {
            Text(detail, color = Color(0xFFBBBBBB), fontSize = detailSize, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
        }
    }
}
