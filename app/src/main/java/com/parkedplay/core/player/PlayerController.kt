package com.parkedplay.core.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.parkedplay.core.gate.PlaybackPolicy
import com.parkedplay.core.sources.Source
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class WebCommand { PLAY, PAUSE }

/**
 * The single playback controller shared by the phone UI and the car screen.
 * ExoPlayer handles direct URLs and local files. Web pages are rendered by a WebView owned by
 * whichever screen shows them; this class only sends them play/pause commands.
 * Main thread only.
 */
class PlayerController(
    context: Context,
    private val currentPolicy: () -> PlaybackPolicy,
    private val onOpened: (Source) -> Unit,
) {
    val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext).build().apply {
        setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            /* handleAudioFocus = */ true,
        )
    }

    private val _source = MutableStateFlow<Source?>(null)
    val source: StateFlow<Source?> = _source.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    /** Last error or notice to show the user (e.g. DRM, blocked by the gate). */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _webCommands = MutableSharedFlow<WebCommand>(extraBufferCapacity = 8)
    val webCommands: SharedFlow<WebCommand> = _webCommands.asSharedFlow()

    init {
        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (_source.value.isExoSource()) _isPlaying.value = playWhenReady
            }

            override fun onPlayerError(error: PlaybackException) {
                _message.value = describe(error)
                _isPlaying.value = false
            }
        })
    }

    fun open(source: Source, autoPlay: Boolean = true) {
        stopInternal()
        _message.value = null
        _source.value = source
        when (source) {
            is Source.MediaUrl, is Source.LocalFile -> {
                val uri = if (source is Source.MediaUrl) source.url else (source as Source.LocalFile).uri
                player.setMediaItem(
                    MediaItem.Builder()
                        .setUri(Uri.parse(uri))
                        .setMediaMetadata(MediaMetadata.Builder().setTitle(source.title).build())
                        .build(),
                )
                player.prepare()
            }
            is Source.WebPage, Source.Mirror -> Unit
        }
        onOpened(source)
        if (autoPlay) play()
    }

    fun play() {
        val policy = currentPolicy()
        if (!policy.videoAllowed && !policy.audioAllowed) {
            _message.value = "${policy.reason?.title ?: "Blocked"}. ${policy.reason?.detail.orEmpty()}".trim()
            return
        }
        _message.value = null
        when (_source.value) {
            is Source.MediaUrl, is Source.LocalFile -> {
                if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                if (player.playbackState == Player.STATE_IDLE) player.prepare()
                player.play()
            }
            is Source.WebPage -> {
                _webCommands.tryEmit(WebCommand.PLAY)
                _isPlaying.value = true
            }
            Source.Mirror, null -> Unit
        }
    }

    fun pause() {
        player.pause()
        if (_source.value is Source.WebPage) {
            _webCommands.tryEmit(WebCommand.PAUSE)
            _isPlaying.value = false
        }
    }

    fun togglePlayPause() = if (_isPlaying.value) pause() else play()

    fun seekTo(positionMs: Long) = player.seekTo(positionMs.coerceAtLeast(0))

    fun seekBy(deltaMs: Long) = seekTo(player.currentPosition + deltaMs)

    fun setVolume(volume: Float) {
        player.volume = volume.coerceIn(0f, 1f)
    }

    /** Stops playback and clears the current source. */
    fun stop() {
        stopInternal()
        _source.value = null
        _message.value = null
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun stopInternal() {
        if (_source.value is Source.WebPage) _webCommands.tryEmit(WebCommand.PAUSE)
        player.stop()
        player.clearMediaItems()
        _isPlaying.value = false
    }

    private fun Source?.isExoSource() = this is Source.MediaUrl || this is Source.LocalFile

    private fun describe(error: PlaybackException): String {
        val drm = error.errorCode in PlaybackException.ERROR_CODE_DRM_UNSPECIFIED..PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED
        return if (drm) {
            "This stream is DRM-protected. ParkedPlay doesn't play DRM content (no Widevine license handling, no bypass)."
        } else {
            "Playback error: ${error.errorCodeName}${error.message?.let { " — $it" } ?: ""}"
        }
    }
}
