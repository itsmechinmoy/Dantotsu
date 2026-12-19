package ani.dantotsu.media.anime.player

import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.media.AudioManager
import android.media.AudioManager.STREAM_MUSIC
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.animation.AnimationUtils
import androidx.appcompat.app.AppCompatActivity
import androidx.core.math.MathUtils.clamp
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.GesturesListener
import ani.dantotsu.R
import ani.dantotsu.brightnessConverter
import ani.dantotsu.dp
import ani.dantotsu.getCurrentBrightnessValue
import ani.dantotsu.hideSystemBars
import ani.dantotsu.hideSystemBarsExtendView
import ani.dantotsu.media.anime.mpv.DantotsuPlayerView
import ani.dantotsu.media.anime.mpv.MpvVideoView
import ani.dantotsu.others.ResettableTimer
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toPx
import ani.dantotsu.media.anime.mpv.MarginsHandle
import ani.dantotsu.ui.components.SliderHandle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class PlayerGestureManager(
    private val activity: AppCompatActivity,
    private val playerView: DantotsuPlayerView,
    private val exoBrightnessCont: MarginsHandle,
    private val exoVolumeCont: MarginsHandle,
    private val exoBrightness: SliderHandle,
    private val exoVolume: SliderHandle,
    private val getPlayer: () -> MpvVideoView?,
    private val isPlayerInitialized: () -> Boolean
) {

    private val handler = Handler(Looper.getMainLooper())
    private val controls get() = playerView.controls
    private var notchHeight = 0
    var isLocked = false
    private var isSeeking = false
    private var isFastForwarding = false
    private var seekTimesF = 0
    private var seekTimesR = 0
    private val seekTimerF = ResettableTimer()
    private val seekTimerR = ResettableTimer()

    private var fastForwardStartX = 0f
    private var fastForwardInitialSpeed = 1f
    private var fastForwardOriginalSpeed = 1f
    private var lastFastForwardSpeed = 1f

    private val minLongPressSpeed = 0.25f
    private val maxLongPressSpeed = 4f
    private val dragSpeedSensitivity = 4f
    private val minSpeedUpdateDelta = 0.01f
    private val horizontalDeadZoneRatio = 0.03f

    fun updateNotchHeight(height: Int) {
        this.notchHeight = height
        checkNotch()
    }

    fun checkNotch() {
        if (notchHeight != 0) {
            val orientation = activity.resources.configuration.orientation
            controls.controllerMargin.apply {
                if (orientation == Configuration.ORIENTATION_LANDSCAPE) {
                    marginStart = notchHeight
                    marginEnd = notchHeight
                    topMargin = 0
                } else {
                    topMargin = notchHeight
                    marginStart = 0
                    marginEnd = 0
                }
            }
            controls.buffering.translationY =
                (if (orientation == Configuration.ORIENTATION_LANDSCAPE) 0 else notchHeight + 8.toPx).dp
            exoBrightnessCont.marginEnd = if (orientation == Configuration.ORIENTATION_LANDSCAPE) notchHeight else 0
            exoVolumeCont.marginStart = if (orientation == Configuration.ORIENTATION_LANDSCAPE) notchHeight else 0
        }
    }

    fun handleController() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity.isInPictureInPictureMode) {
            return
        }
        val overshoot = AnimationUtils.loadInterpolator(activity, R.anim.over_shoot)
        val controllerDuration = (300 * PrefManager.getVal<Float>(PrefName.AnimationSpeed)).toLong()

        if (playerView.isControllerFullyVisible) {
            ObjectAnimator.ofFloat(controls.controller, "alpha", 1f, 0f)
                .setDuration(controllerDuration).start()
            ObjectAnimator.ofFloat(controls.bottomCont, "translationY", 0f, 128f).apply {
                interpolator = overshoot
                duration = controllerDuration
                start()
            }
            ObjectAnimator.ofFloat(controls.timelineCont, "translationY", 0f, 128f).apply {
                interpolator = overshoot
                duration = controllerDuration
                start()
            }
            ObjectAnimator.ofFloat(controls.topCont, "translationY", 0f, -128f).apply {
                interpolator = overshoot
                duration = controllerDuration
                start()
            }
            playerView.postDelayed({ playerView.hideController() }, controllerDuration)
        } else {
            checkNotch()
            playerView.showController()
            ObjectAnimator.ofFloat(controls.controller, "alpha", 0f, 1f)
                .setDuration(controllerDuration).start()
            ObjectAnimator.ofFloat(controls.bottomCont, "translationY", 128f, 0f).apply {
                interpolator = overshoot
                duration = controllerDuration
                start()
            }
            ObjectAnimator.ofFloat(controls.timelineCont, "translationY", 128f, 0f).apply {
                interpolator = overshoot
                duration = controllerDuration
                start()
            }
            ObjectAnimator.ofFloat(controls.topCont, "translationY", -128f, 0f).apply {
                interpolator = overshoot
                duration = controllerDuration
                start()
            }
        }
    }

    fun seek(forward: Boolean, event: MotionEvent? = null) {
        val player = getPlayer() ?: return
        val seekTime = PrefManager.getVal<Int>(PrefName.SeekTime)
        val forwardText = controls.fastForwardAnim
        val rewindText = controls.fastRewindAnim
        val fastForwardCard = controls.fastForward
        val fastRewindCard = controls.fastRewind

        val (card, text) = if (forward) {
            val t = "+${seekTime * ++seekTimesF}"
            forwardText.text = t
            handler.post { player.seekTo(player.currentPosition.value + seekTime * 1000L) }
            fastForwardCard to forwardText
        } else {
            val t = "-${seekTime * ++seekTimesR}"
            rewindText.text = t
            handler.post { player.seekTo(player.currentPosition.value - seekTime * 1000L) }
            fastRewindCard to rewindText
        }

        val showCardAnim = ObjectAnimator.ofFloat(card, "alpha", 0f, 1f).setDuration(300)
        val showTextAnim = ObjectAnimator.ofFloat(text, "alpha", 0f, 1f).setDuration(150)

        fun startAnim() {
            showTextAnim.start()
            text.icon.apply {
                if (!isIconAnimationRunning) startIconAnimation()
            }
            if (!isSeeking && event != null) {
                playerView.hideController()
                card.circularReveal(event.x.toInt(), event.y.toInt(), !forward, 800)
                showCardAnim.start()
            }
        }

        fun stopAnim() {
            handler.post {
                showCardAnim.cancel()
                showTextAnim.cancel()
                ObjectAnimator.ofFloat(card, "alpha", card.alpha, 0f).setDuration(150).start()
                ObjectAnimator.ofFloat(text, "alpha", 1f, 0f).setDuration(150).start()
            }
        }

        startAnim()
        isSeeking = true

        if (forward) {
            seekTimerR.reset(
                {
                    isSeeking = false
                    stopAnim()
                    seekTimesF = 0
                },
                850
            )
        } else {
            seekTimerF.reset(
                {
                    isSeeking = false
                    stopAnim()
                    seekTimesR = 0
                },
                850
            )
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun initGestures() {
        val audioManager = activity.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val gestureSpeed = (300 * PrefManager.getVal<Float>(PrefName.AnimationSpeed)).toLong()

        val brightnessRunnable = Runnable {
            if (exoBrightnessCont.visibility == View.VISIBLE) {
                val currentAlpha = exoBrightnessCont.alpha
                if (currentAlpha > 0f) {
                    val anim = ObjectAnimator.ofFloat(exoBrightnessCont, "alpha", currentAlpha, 0f)
                    anim.duration = gestureSpeed
                    anim.addListener(object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: android.animation.Animator) {
                            exoBrightnessCont.visibility = View.GONE
                            exoBrightnessCont.alpha = 1f
                            checkNotch()
                        }
                    })
                    anim.start()
                } else {
                    exoBrightnessCont.visibility = View.GONE
                    exoBrightnessCont.alpha = 1f
                    checkNotch()
                }
            }
        }

        val volumeRunnable = Runnable {
            if (exoVolumeCont.visibility == View.VISIBLE) {
                val currentAlpha = exoVolumeCont.alpha
                if (currentAlpha > 0f) {
                    val anim = ObjectAnimator.ofFloat(exoVolumeCont, "alpha", currentAlpha, 0f)
                    anim.duration = gestureSpeed
                    anim.addListener(object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: android.animation.Animator) {
                            exoVolumeCont.visibility = View.GONE
                            exoVolumeCont.alpha = 1f
                            checkNotch()
                        }
                    })
                    anim.start()
                } else {
                    exoVolumeCont.visibility = View.GONE
                    exoVolumeCont.alpha = 1f
                    checkNotch()
                }
            }
        }

        fun brightnessHide() {
            handler.removeCallbacks(brightnessRunnable)
            handler.postDelayed(brightnessRunnable, 3000)
        }

        fun volumeHide() {
            handler.removeCallbacks(volumeRunnable)
            handler.postDelayed(volumeRunnable, 3000)
        }

        exoBrightnessCont.visibility = View.GONE
        exoVolumeCont.visibility = View.GONE

        playerView.setControllerVisibilityListener(
            DantotsuPlayerView.ControllerVisibilityListener { visibility ->
                if (visibility == View.GONE) {
                    activity.hideSystemBarsExtendView()
                    brightnessHide()
                    volumeHide()
                }
            }
        )

        playerView.findViewById<View>(R.id.exo_full_area)?.setOnClickListener {
            handleController()
        }

        if (!PrefManager.getVal<Boolean>(PrefName.DoubleTap)) {
            controls.fastForwardButtonCont.visibility = View.VISIBLE
            controls.fastRewindButtonCont.visibility = View.VISIBLE
            controls.fastForwardButton.setOnClickListener {
                if (isPlayerInitialized()) seek(true)
            }
            controls.fastRewindButton.setOnClickListener {
                if (isPlayerInitialized()) seek(false)
            }
        }

        if (PrefManager.getVal<Boolean>(PrefName.Gestures) || PrefManager.getVal<Boolean>(PrefName.DoubleTap)) {
            setupAreaGestures(audioManager, ::brightnessHide, ::volumeHide)
        }
    }

    private fun setupAreaGestures(
        audioManager: AudioManager,
        brightnessHide: () -> Unit,
        volumeHide: () -> Unit
    ) {
        setupSliderControls(audioManager, brightnessHide, volumeHide)
        setupRewindTouchArea(brightnessHide)
        setupForwardTouchArea(volumeHide)
    }

    private fun setupSliderControls(
        audioManager: AudioManager,
        brightnessHide: () -> Unit,
        volumeHide: () -> Unit
    ) {
        exoBrightness.value = getCurrentBrightnessValue(activity) * 10f
        exoBrightness.addOnChangeListener { _, value, _ ->
            val lp = activity.window.attributes
            lp.screenBrightness = brightnessConverter((value.takeIf { !it.isNaN() } ?: 0f) / 10, false)
            activity.window.attributes = lp
            brightnessHide()
        }

        val volumeMax = audioManager.getStreamMaxVolume(STREAM_MUSIC)
        exoVolume.value = audioManager.getStreamVolume(STREAM_MUSIC).toFloat() / volumeMax * 10

        exoVolume.addOnChangeListener { _, value, _ ->
            val volume = ((value.takeIf { !it.isNaN() } ?: 0f) / 10 * volumeMax).roundToInt()
            audioManager.setStreamVolume(STREAM_MUSIC, volume, 0)
            volumeHide()
        }
    }

    private fun updateFastForwardText(speed: Float) {
        controls.fastForwardText.text = String.format(Locale.US, "%.2fx", speed)
    }

    private fun fastForward(event: MotionEvent) {
        val player = getPlayer() ?: return
        val fastForward = controls.fastForwardText
        isFastForwarding = true
        fastForwardStartX = event.rawX
        fastForwardOriginalSpeed = player.playbackSpeed.value
        fastForwardInitialSpeed = clamp(fastForwardOriginalSpeed * 2f, minLongPressSpeed, maxLongPressSpeed)
        player.setPlaybackSpeed(fastForwardInitialSpeed)
        lastFastForwardSpeed = fastForwardInitialSpeed
        fastForward.visibility = View.VISIBLE
        updateFastForwardText(player.playbackSpeed.value)
    }

    private fun updateFastForwardSpeed(event: MotionEvent) {
        val player = getPlayer() ?: return
        if (!isFastForwarding) return
        val width = playerView.width.toFloat().takeIf { it > 0f } ?: return
        val deltaX = event.rawX - fastForwardStartX
        if (abs(deltaX) < width * horizontalDeadZoneRatio) return
        val deltaRatio = deltaX / width
        val targetSpeed = clamp(
            fastForwardInitialSpeed + (deltaRatio * dragSpeedSensitivity),
            minLongPressSpeed,
            maxLongPressSpeed
        )
        if (abs(targetSpeed - lastFastForwardSpeed) < minSpeedUpdateDelta) return
        player.setPlaybackSpeed(targetSpeed)
        lastFastForwardSpeed = targetSpeed
        updateFastForwardText(player.playbackSpeed.value)
    }

    private fun stopFastForward() {
        val player = getPlayer()
        if (isFastForwarding && player != null) {
            isFastForwarding = false
            player.setPlaybackSpeed(fastForwardOriginalSpeed)
            controls.fastForwardText.visibility = View.GONE
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupRewindTouchArea(brightnessHide: () -> Unit) {
        fun doubleTap(forward: Boolean, event: MotionEvent) {
            if (!isLocked && isPlayerInitialized() && PrefManager.getVal<Boolean>(PrefName.DoubleTap)) {
                seek(forward, event)
            }
        }

        val fastRewindDetector = GestureDetector(
            activity,
            object : GesturesListener() {
                override fun onLongClick(event: MotionEvent) {
                    if (PrefManager.getVal(PrefName.FastForward)) fastForward(event)
                }

                override fun onDoubleClick(event: MotionEvent) {
                    doubleTap(false, event)
                }

                override fun onScrollYClick(y: Float) {
                    if (!isLocked && PrefManager.getVal(PrefName.Gestures)) {
                        exoBrightness.value = clamp(exoBrightness.value + y / 100, 0f, 10f)
                        exoBrightnessCont.alpha = 1f
                        if (exoBrightnessCont.visibility != View.VISIBLE) {
                            exoBrightnessCont.visibility = View.VISIBLE
                        }
                        brightnessHide()
                    }
                }

                override fun onSingleClick(event: MotionEvent) =
                    if (isSeeking) doubleTap(false, event) else handleController()
            }
        )

        val rewindArea = playerView.findViewById<View>(R.id.exo_rewind_area)
        rewindArea?.isClickable = true
        rewindArea?.setOnTouchListener { v, event ->
            fastRewindDetector.onTouchEvent(event)
            when (event.action) {
                MotionEvent.ACTION_MOVE -> updateFastForwardSpeed(event)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    stopFastForward()
                    if (exoBrightnessCont.visibility == View.VISIBLE) brightnessHide()
                }
            }
            v.performClick()
            true
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupForwardTouchArea(volumeHide: () -> Unit) {
        fun doubleTap(forward: Boolean, event: MotionEvent) {
            if (!isLocked && isPlayerInitialized() && PrefManager.getVal<Boolean>(PrefName.DoubleTap)) {
                seek(forward, event)
            }
        }

        val fastForwardDetector = GestureDetector(
            activity,
            object : GesturesListener() {
                override fun onLongClick(event: MotionEvent) {
                    if (PrefManager.getVal(PrefName.FastForward)) fastForward(event)
                }

                override fun onDoubleClick(event: MotionEvent) {
                    doubleTap(true, event)
                }

                override fun onScrollYClick(y: Float) {
                    if (!isLocked && PrefManager.getVal(PrefName.Gestures)) {
                        exoVolume.value = clamp(exoVolume.value + y / 100, 0f, 10f)
                        exoVolumeCont.alpha = 1f
                        if (exoVolumeCont.visibility != View.VISIBLE) {
                            exoVolumeCont.visibility = View.VISIBLE
                        }
                        volumeHide()
                    }
                }

                override fun onSingleClick(event: MotionEvent) =
                    if (isSeeking) doubleTap(true, event) else handleController()
            }
        )

        val forwardArea = playerView.findViewById<View>(R.id.exo_forward_area)
        forwardArea?.isClickable = true
        forwardArea?.setOnTouchListener { v, event ->
            fastForwardDetector.onTouchEvent(event)
            when (event.action) {
                MotionEvent.ACTION_MOVE -> updateFastForwardSpeed(event)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    stopFastForward()
                    if (exoVolumeCont.visibility == View.VISIBLE) volumeHide()
                }
            }
            v.performClick()
            true
        }
    }
}