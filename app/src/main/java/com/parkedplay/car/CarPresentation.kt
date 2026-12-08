package com.parkedplay.car

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.parkedplay.AppGraph
import com.parkedplay.core.gate.DebugOverride
import com.parkedplay.core.gate.PlaybackPolicy
import com.parkedplay.core.mirror.BlackFrameDetector
import com.parkedplay.core.mirror.DrmApps
import com.parkedplay.core.mirror.ForegroundApp
import com.parkedplay.core.player.WebCommand
import com.parkedplay.core.sources.Source
import com.parkedplay.core.web.WebViews
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * What the car screen shows (Path A). Everything that can show video is hidden — and ExoPlayer is
 * detached from its surface — whenever the playback policy says video is not allowed.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class CarPresentation(outerContext: Context, display: Display) :
    Presentation(outerContext, display, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen) {

    private val scope = MainScope()
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var playerView: PlayerView
    private lateinit var webContainer: FrameLayout
    private lateinit var mirrorView: SurfaceView
    private lateinit var chrome: FrameLayout
    private lateinit var overlay: LinearLayout
    private lateinit var overlayTitle: TextView
    private lateinit var overlayDetail: TextView
    private lateinit var banner: TextView
    private lateinit var notice: TextView
    private lateinit var bigPlay: TextView

    private var webView: WebView? = null
    private var webUrl: String? = null
    private var mirrorSurfaceReady = false
    private var drmMessage: String? = null
    private val blackFrames = BlackFrameDetector()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(context).apply { setBackgroundColor(Color.BLACK) }

        playerView = PlayerView(context).apply {
            useController = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setShutterBackgroundColor(Color.BLACK)
        }
        webContainer = FrameLayout(context)
        mirrorView = SurfaceView(context).apply { holder.addCallback(mirrorCallback) }
        root.addView(playerView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(webContainer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(mirrorView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        // Overlays live in "chrome", padded to the area not covered by Android Auto's own buttons.
        chrome = FrameLayout(context)
        overlayTitle = text(40f, Color.WHITE)
        overlayDetail = text(24f, Color.LTGRAY).apply { setPadding(0, dp(12), 0, 0) }
        overlay = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            isClickable = true // swallow taps so nothing underneath can be operated while blocked
            setPadding(dp(32), dp(32), dp(32), dp(32))
            addView(overlayTitle)
            addView(overlayDetail)
        }
        banner = text(20f, Color.BLACK).apply {
            setBackgroundColor(Color.rgb(0xFF, 0xD5, 0x4F))
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        notice = text(20f, Color.WHITE).apply {
            setBackgroundColor(Color.argb(0xCC, 0x7F, 0x1D, 0x1D))
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }
        bigPlay = text(48f, Color.WHITE).apply {
            setBackgroundColor(Color.argb(0x99, 0, 0, 0))
            minWidth = dp(120)
            minHeight = dp(120)
            isClickable = true
            setOnClickListener { AppGraph.player.togglePlayPause() }
        }
        chrome.addView(overlay, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        chrome.addView(banner, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        chrome.addView(notice, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
        chrome.addView(bigPlay, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.START).apply {
            setMargins(dp(24), dp(24), dp(24), dp(24))
        })
        root.addView(chrome, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        setContentView(root)

        scope.launch {
            combine(
                AppGraph.guard.policy,
                AppGraph.player.source,
                AppGraph.player.isPlaying,
                AppGraph.player.message,
                AppGraph.gate.debugOverride,
            ) { _, _, _, _, _ -> Unit }.collect { render() }
        }
        scope.launch { AppGraph.mirror.active.collect { render() } }
        scope.launch {
            AppGraph.player.webCommands.collect { cmd -> webView?.let { WebViews.apply(it, cmd) } }
        }
        handler.post(drmCheck)
    }

    override fun onStop() {
        scope.cancel()
        handler.removeCallbacksAndMessages(null)
        playerView.player = null
        AppGraph.mirror.detachOutput()
        destroyWeb()
        super.onStop()
    }

    fun setVisibleArea(area: Rect) {
        if (!::chrome.isInitialized) return
        val w = window?.decorView?.width ?: return
        val h = window?.decorView?.height ?: return
        chrome.setPadding(area.left, area.top, (w - area.right).coerceAtLeast(0), (h - area.bottom).coerceAtLeast(0))
    }

    /** Taps on the car screen (SurfaceCallback.onClick) are replayed into our view hierarchy. */
    fun dispatchTap(x: Float, y: Float) {
        val decor = window?.decorView ?: return
        val t = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(t, t + 50, MotionEvent.ACTION_UP, x, y, 0)
        decor.dispatchTouchEvent(down)
        decor.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
    }

    fun scrollBy(dx: Float, dy: Float) {
        webView?.let { WebViews.scrollBy(it, dx, dy) }
    }

    private fun render() {
        if (!::playerView.isInitialized) return
        val policy: PlaybackPolicy = AppGraph.guard.policy.value
        val source = AppGraph.player.source.value
        val playing = AppGraph.player.isPlaying.value
        val showVideo = policy.videoAllowed && source != null
        val exo = source is Source.MediaUrl || source is Source.LocalFile

        // ExoPlayer: detaching the player releases its video surface; audio is governed by PlaybackGuard.
        playerView.player = if (showVideo && exo) AppGraph.player.player else null
        playerView.visibility = if (showVideo && exo) View.VISIBLE else View.GONE

        if (source is Source.WebPage) {
            ensureWeb(source.url)
            webContainer.visibility = if (showVideo) View.VISIBLE else View.INVISIBLE
            // Blocked without audio: suspend the page entirely so autoplay (e.g. YouTube's next video) can't
            // restart sound. enforceWebSilence() re-checks every second as a backstop.
            if (!policy.videoAllowed && !policy.audioAllowed) webView?.onPause() else webView?.onResume()
        } else {
            destroyWeb()
            webContainer.visibility = View.GONE
        }

        val mirror = source == Source.Mirror && showVideo && AppGraph.mirror.active.value
        mirrorView.visibility = if (mirror) View.VISIBLE else View.GONE
        if (mirror) attachMirror() else {
            AppGraph.mirror.detachOutput()
            drmMessage = null
            blackFrames.reset()
        }

        when {
            source == null -> showOverlay("Pick a source", "Tap the list button, or choose one in ParkedPlay on your phone.")
            !policy.videoAllowed -> showOverlay(
                policy.reason?.title ?: "Video paused while driving",
                (policy.reason?.detail.orEmpty() + if (policy.audioAllowed) "\nAudio continues." else "").trim(),
            )
            source == Source.Mirror && !AppGraph.mirror.active.value ->
                showOverlay("Mirroring stopped", "Start it again from ParkedPlay on your phone.")
            else -> overlay.visibility = View.GONE
        }

        val override = AppGraph.gate.debugOverride.value
        banner.visibility = if (override != DebugOverride.NONE) View.VISIBLE else View.GONE
        banner.text = if (override == DebugOverride.SIMULATE_PARKED) "SIMULATED PARKED (debug)" else "SIMULATED DRIVING (debug)"

        val msg = if (showVideo) (drmMessage ?: AppGraph.player.message.value) else null
        notice.visibility = if (msg != null) View.VISIBLE else View.GONE
        notice.text = msg

        bigPlay.visibility = if (showVideo && exo) View.VISIBLE else View.GONE
        bigPlay.text = if (playing) "❚❚" else "▶"
    }

    private fun showOverlay(title: String, detail: String) {
        overlay.visibility = View.VISIBLE
        overlayTitle.text = title
        overlayDetail.text = detail
        overlayDetail.visibility = if (detail.isBlank()) View.GONE else View.VISIBLE
    }

    private fun ensureWeb(url: String) {
        if (webView != null && webUrl == url) return
        destroyWeb()
        webView = WebViews.create(context).also {
            webContainer.addView(it, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            it.loadUrl(url)
        }
        webUrl = url
    }

    private fun destroyWeb() {
        webView?.let {
            webContainer.removeView(it)
            it.destroy()
        }
        webView = null
        webUrl = null
    }

    private fun attachMirror() {
        if (!mirrorSurfaceReady) return
        val holder = mirrorView.holder
        AppGraph.mirror.attachOutput(holder.surface, mirrorView.width, mirrorView.height, context.resources.displayMetrics.densityDpi)
    }

    private val mirrorCallback = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) = Unit
        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            mirrorSurfaceReady = true
            render()
        }
        override fun surfaceDestroyed(holder: SurfaceHolder) {
            mirrorSurfaceReady = false
            AppGraph.mirror.detachOutput()
        }
    }

    /** Once a second, check whether the mirrored picture is solid black (DRM / secure window). */
    private val drmCheck = object : Runnable {
        override fun run() {
            handler.postDelayed(this, 1_000)
            enforceWebSilence()
            if (mirrorView.visibility != View.VISIBLE || !mirrorSurfaceReady) return
            val bmp = Bitmap.createBitmap(96, 54, Bitmap.Config.ARGB_8888)
            runCatching {
                PixelCopy.request(mirrorView, bmp, { result ->
                    if (result == PixelCopy.SUCCESS) {
                        val pixels = IntArray(bmp.width * bmp.height)
                        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                        val suspected = blackFrames.feed(pixels)
                        val newMessage = if (suspected) DrmApps.message(ForegroundApp.current(context)) else null
                        if (newMessage != drmMessage) {
                            drmMessage = newMessage
                            render()
                        }
                    }
                    bmp.recycle()
                }, handler)
            }.onFailure { bmp.recycle() }
        }
    }

    private fun enforceWebSilence() {
        val policy = AppGraph.guard.policy.value
        val web = webView ?: return
        if (!policy.videoAllowed && !policy.audioAllowed) WebViews.apply(web, WebCommand.PAUSE)
    }

    private fun text(sizeSp: Float, color: Int) = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        gravity = Gravity.CENTER
    }

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()
}
