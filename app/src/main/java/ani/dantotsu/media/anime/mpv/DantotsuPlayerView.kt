package ani.dantotsu.media.anime.mpv

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.ContextThemeWrapper
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import ani.dantotsu.media.anime.CustomCastButton
import ani.dantotsu.others.Xubtitle
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.parsers.VideoServer
import ani.dantotsu.media.anime.SeekThumbnailPreview
import ani.dantotsu.ui.tv.isFromRemote
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.core.view.isVisible
import ani.dantotsu.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Dantotsu's player: the [MpvVideoView] surface and subtitle views, with the controls drawn in
 * Compose over them ([PlayerControlsOverlay]) and driven through [controls]. No Media3 dependency.
 */
class DantotsuPlayerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    fun interface ControllerVisibilityListener {
        fun onVisibilityChanged(visibility: Int)
    }

    val mpvView: MpvVideoView
    val contentFrame: FrameLayout
    val shutterView: View?
    val subtitleView: View?

    /** The controls drawn in Compose over the video, under the old `exo_*` view names. */
    val controls = PlayerControls()

    /** The Cast button; a `MediaRouteButton`, so it stays an Android view inside the controls. */
    val castButton = CustomCastButton(ContextThemeWrapper(context, R.style.ThemeOverlay_Dantotsu_Player)).apply {
        backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
        visibility = View.GONE
        onVisibilityChanged = { controls.cast.visibility = it }
    }
    val customSubtitleView: Xubtitle
    private val overlay = ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent { DantotsuTheme { PlayerControlsOverlay(controls, castButton) } }
    }

    /** A control has D-pad focus; the overlay itself holding focus with nothing in it does not count. */
    internal val hasFocusedControl: Boolean
        get() = focusedChild != null && (focusedChild !== overlay || controls.hasFocusedControl())
    private val controllerView get() = controls.controller
    val bufferingView get() = controls.buffering
    val timeBar get() = controls.progress
    val positionView get() = controls.position
    val durationView get() = controls.duration
    val playPauseButton get() = controls.play

    val videoSurfaceView: View get() = mpvView

    var useController: Boolean = true
        set(value) {
            field = value
            if (!value) hideController()
        }

    var controllerShowTimeoutMs: Int = 5000

    var resizeMode: Int = 0
        set(value) {
            field = value
            val mode = when (value) {
                3 -> VideoScaleMode.STRETCH
                4 -> VideoScaleMode.ZOOM
                else -> VideoScaleMode.FIT
            }
            mpvView.setVideoScaleMode(mode)
        }

    val isControllerFullyVisible: Boolean
        get() = controllerView.isVisible

    private var visibilityListener: ControllerVisibilityListener? = null
    private val hideHandler = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable { hideController() }
    private var uiScope: CoroutineScope? = null
    private var isScrubbing = false
    var isCompact = false
        private set
    private val remoteKeys = PlayerRemoteKeys(this)

    /** Told whenever the controls appear or go away, for the activity's back handling. */
    var onControllerShownChanged: ((Boolean) -> Unit)? = null
    private var isResolvingStream = false

    // a switch to a preloaded episode blacks the video out and keeps the spinner hidden for a moment
    private val switchCover = View(context).apply {
        setBackgroundColor(0xFF000000.toInt())
        visibility = View.GONE
    }
    private var quietSwitch = false
    private val endQuietRunnable = Runnable {
        quietSwitch = false
        updateBufferingView()
    }
    private val releaseCoverRunnable = Runnable { releaseSwitchCover() }
    private var seekPreview: SeekThumbnailPreview? = null
    private var seekPreviewServer: VideoServer? = null
    private var seekPreviewJob: Job? = null
    private var seekFrameJob: Job? = null
    private val seekFrame get() = controls.seekFrame

    init {
        setBackgroundColor(0xFF000000.toInt())
        buildPlayerSurface(this, overlay)

        contentFrame = findViewById(R.id.exo_content_frame)
        shutterView = findViewById(R.id.exo_shutter)
        subtitleView = findViewById(R.id.exo_subtitles)
        customSubtitleView = findViewById(R.id.customSubtitleView)

        mpvView = MpvVideoView(context)
        contentFrame.addView(
            mpvView,
            0,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
        contentFrame.addView(switchCover, 1, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        timeBar.addListener(object : DantotsuTimeBar.OnScrubListener {
            override fun onScrubStart(timeBar: DantotsuTimeBar, position: Long) {
                isScrubbing = true
                cancelAutoHide()
                positionView.text = formatTime(position)
                showSeekFrame(position)
            }

            override fun onScrubMove(timeBar: DantotsuTimeBar, position: Long) {
                positionView.text = formatTime(position)
                showSeekFrame(position)
            }

            override fun onScrubStop(timeBar: DantotsuTimeBar, position: Long, canceled: Boolean) {
                isScrubbing = false
                hideSeekFrame()
                if (!canceled) mpvView.seekTo(position)
                scheduleAutoHide()
            }
        })

        playPauseButton.setOnClickListener {
            mpvView.togglePlayPause()
            scheduleAutoHide()
        }

        bindStateFlows()
    }

    /** Loads the seek thumbnails for the stream now playing; extensions without any show none. */
    fun setSeekPreviewSource(server: VideoServer?) {
        if (server != null && server === seekPreviewServer) return
        seekPreviewServer = server
        seekPreviewJob?.cancel()
        hideSeekFrame()
        seekPreview?.release()
        seekPreview = null
        if (server == null) return
        seekPreviewJob = uiScope?.launch { seekPreview = SeekThumbnailPreview.fetch(server) }
    }

    private fun showSeekFrame(position: Long) {
        val preview = seekPreview ?: return
        val bar = timeBar
        val tile = preview.tileAt(position) ?: return hideSeekFrame()
        val duration = mpvView.duration.value
        if (duration <= 0L || tile.width <= 0) return hideSeekFrame()

        val density = resources.displayMetrics.density
        val frameWidth = ((if (isCompact) 112 else 176) * density).toInt()
        val frameHeight = frameWidth * tile.height / tile.width
        val barAt = IntArray(2).also { bar.getLocationInWindow(it) }
        val viewAt = IntArray(2).also { getLocationInWindow(it) }
        val thumb = barAt[0] - viewAt[0] + bar.width * (position.toFloat() / duration).coerceIn(0f, 1f)

        seekFrame.frameWidth = frameWidth
        seekFrame.frameHeight = frameHeight
        seekFrame.translationX = (thumb - frameWidth / 2f).coerceIn(0f, (width - frameWidth).coerceAtLeast(0).toFloat())
        seekFrame.translationY = (barAt[1] - viewAt[1] - frameHeight - 8 * density).coerceAtLeast(0f)

        seekFrameJob?.cancel()
        val ready = preview.cached(tile)
        if (ready != null) {
            seekFrame.bitmap = ready
            seekFrame.isVisible = true
        } else {
            seekFrameJob = uiScope?.launch {
                val bitmap = preview.load(tile) ?: return@launch
                seekFrame.bitmap = bitmap
                seekFrame.isVisible = true
            }
        }
    }

    private fun hideSeekFrame() {
        seekFrameJob?.cancel()
        seekFrame.isVisible = false
        seekFrame.bitmap = null
    }

    private fun bindStateFlows() {
        uiScope?.cancel()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        uiScope = scope

        scope.launch {
            mpvView.currentPosition.collectLatest { pos ->
                if (!isScrubbing) {
                    timeBar.setPosition(pos)
                    positionView.text = formatTime(pos)
                }
            }
        }
        scope.launch {
            mpvView.duration.collectLatest { dur ->
                timeBar.setDuration(dur)
                durationView.text = formatTime(dur)
            }
        }
        scope.launch {
            mpvView.bufferedPosition.collectLatest { buf ->
                timeBar.setBufferedPosition(buf)
            }
        }
        scope.launch {
            mpvView.playbackState.collectLatest { state ->
                updateBufferingView()
                if (state == PlaybackState.PLAYING) releaseSwitchCover()
                shutterView?.isVisible = state == PlaybackState.IDLE
                updatePlayPauseIcon(state == PlaybackState.PLAYING)
                if (state == PlaybackState.PLAYING && isControllerFullyVisible) {
                    scheduleAutoHide(forceIfPlaying = true)
                } else if (state == PlaybackState.PAUSED) {
                    cancelAutoHide()
                }
            }
        }
    }

    private fun updatePlayPauseIcon(isPlaying: Boolean) {
        playPauseButton.setImageResource(
            if (isPlaying) R.drawable.ic_round_pause_24 else R.drawable.ic_round_play_arrow_24
        )
    }

    fun setControllerVisibilityListener(listener: ControllerVisibilityListener?) {
        this.visibilityListener = listener
    }

    fun showController() {
        if (!useController) return
        controllerView.alpha = 1f
        controls.topCont.translationY = 0f
        controls.bottomCont.translationY = 0f
        controls.timelineCont.translationY = 0f
        if (!controllerView.isVisible) {
            controllerView.isVisible = true
            visibilityListener?.onVisibilityChanged(View.VISIBLE)
            onControllerShownChanged?.invoke(true)
        }
        scheduleAutoHide()
    }

    fun setResolving(resolving: Boolean) {
        isResolvingStream = resolving
        updateBufferingView()
    }

    private fun updateBufferingView() {
        bufferingView.isVisible = !quietSwitch &&
            (isResolvingStream || mpvView.playbackState.value == PlaybackState.BUFFERING)
    }

    /**
     * Keeps the video area black while the next episode opens, instead of the old episode's last
     * frame, and holds the spinner back for [quietMs]; it shows after that if the next episode is
     * still loading. The black goes away once the next episode plays.
     */
    fun blackOutForSwitch(quietMs: Long = 1000L) {
        quietSwitch = true
        removeCallbacks(endQuietRunnable)
        removeCallbacks(releaseCoverRunnable)
        postDelayed(endQuietRunnable, quietMs)
        postDelayed(releaseCoverRunnable, 15_000L)
        updateBufferingView()
        switchCover.animate().cancel()
        switchCover.alpha = 1f
        switchCover.isVisible = true
    }

    private fun releaseSwitchCover() {
        removeCallbacks(releaseCoverRunnable)
        if (quietSwitch) {
            removeCallbacks(endQuietRunnable)
            quietSwitch = false
            updateBufferingView()
        }
        if (!switchCover.isVisible) return
        switchCover.animate().alpha(0f).setDuration(150L).withEndAction {
            switchCover.isVisible = false
            switchCover.alpha = 1f
        }.start()
    }

    fun scheduleAutoHideIfVisible() {
        if (useController && isControllerFullyVisible) {
            scheduleAutoHide()
        }
    }

    fun hideController() {
        cancelAutoHide()
        if (controllerView.isVisible) {
            controllerView.isVisible = false
            visibilityListener?.onVisibilityChanged(View.GONE)
            onControllerShownChanged?.invoke(false)
        }
    }

    fun toggleController() {
        if (isControllerFullyVisible) hideController() else showController()
    }

    fun setExtraAdGroupMarkers(extraAdGroupTimesMs: LongArray?, extraPlayedAdGroups: BooleanArray?) {
        timeBar.setAdGroupTimesMs(extraAdGroupTimesMs, extraPlayedAdGroups, extraAdGroupTimesMs?.size ?: 0)
    }

    fun setCompactMode(compact: Boolean) {
        isCompact = compact
        // in a page the player itself has to take D-pad focus, or hidden controls can't be reopened
        isFocusable = compact
        controls.prevEp.isVisible = !compact
        controls.nextEp.isVisible = !compact
        controls.lock.isVisible = !compact
        if (compact) controls.rotate.isVisible = false
        controls.screenshot.isVisible = !compact
        controls.pip.isVisible = !compact
        controls.audio.isVisible = !compact
        if (compact) controls.chapters.isVisible = false
        controls.episodeSelect.isVisible = !compact
        controls.videoInfo.isVisible = !compact
        // the timeline sits 42dp up in the compact player and 36dp in full screen
        controls.isCompact = compact
    }

    private var compactDownX = 0f
    private var compactDownY = 0f
    private var compactTrackingTap = false

    private fun scheduleAutoHide(forceIfPlaying: Boolean = false) {
        cancelAutoHide()
        val isPlayingNow = forceIfPlaying ||
            mpvView.isPlaying.value ||
            mpvView.playbackState.value == PlaybackState.PLAYING
        if (controllerShowTimeoutMs > 0 && isPlayingNow) {
            hideHandler.postDelayed(hideRunnable, controllerShowTimeoutMs.toLong())
        }
    }

    private fun cancelAutoHide() {
        hideHandler.removeCallbacks(hideRunnable)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (useController && ev.actionMasked == MotionEvent.ACTION_DOWN) {
            cancelAutoHide()
        }
        val handled = super.dispatchTouchEvent(ev)
        if (
            useController &&
            isControllerFullyVisible &&
            !isScrubbing &&
            (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL)
        ) {
            scheduleAutoHide()
        }
        return handled
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isCompact && useController) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    compactDownX = event.x
                    compactDownY = event.y
                    compactTrackingTap = true
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (compactTrackingTap) {
                        val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
                        if (kotlin.math.hypot(
                                (event.x - compactDownX).toDouble(),
                                (event.y - compactDownY).toDouble()
                            ) > slop
                        ) {
                            compactTrackingTap = false
                        }
                    }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    compactTrackingTap = false
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    val wasTap = compactTrackingTap
                    compactTrackingTap = false
                    if (wasTap) {
                        toggleController()
                    }
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (PlayerRemoteKeys.handles(event) && event.isFromRemote(context)) {
            return remoteKeys.handle(event) || super.dispatchKeyEvent(event)
        }
        return mpvView.handleKeyEvent(event) || super.dispatchKeyEvent(event)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cancelAutoHide()
        uiScope?.cancel()
        uiScope = null
    }

    companion object {
        fun formatTime(ms: Long): String {
            val totalSeconds = ms.coerceAtLeast(0L) / 1000L
            val hours = totalSeconds / 3600L
            val minutes = totalSeconds % 3600L / 60L
            val seconds = totalSeconds % 60L
            return if (hours > 0L) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%02d:%02d", minutes, seconds)
            }
        }
    }
}
