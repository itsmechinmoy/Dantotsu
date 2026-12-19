package ani.dantotsu.media.anime.player

import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import ani.dantotsu.R
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.media.anime.mpv.DantotsuPlayerView
import ani.dantotsu.media.anime.mpv.MpvVideoView
import ani.dantotsu.ui.components.IconHandle
import ani.dantotsu.ui.components.TextHandle
import ani.dantotsu.ui.components.ViewHandle
import ani.dantotsu.media.anime.mpv.PlaybackState
import ani.dantotsu.others.AniSkip
import ani.dantotsu.others.AniSkip.getType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString

class PlayerAniSkipManager(
    private val activity: AppCompatActivity,
    private val playerView: DantotsuPlayerView,
    private val model: MediaDetailsViewModel,
    private val exoSkipOpEd: IconHandle,
    private val exoSkip: ViewHandle,
    private val skipTimeButton: ViewHandle,
    private val skipTimeText: TextHandle,
    private val timeStampText: TextHandle,
    private val getPlayer: () -> MpvVideoView?
) {

    private val handler = Handler(Looper.getMainLooper())
    private var isUpdating = false
    private var currentTimeStamp: AniSkip.Stamp? = null
    private val skippedTimeStamps: MutableList<AniSkip.Stamp> = mutableListOf()
    private var countDownTimer: CountDownTimer? = null
    private var disappeared = false
    private var functionStarted = false
    var isTimeStampsLoaded = false

    private val updateRunnable = object : Runnable {
        override fun run() {
            updateTimeStamp()
            if (isUpdating) {
                handler.postDelayed(this, 500)
            }
        }
    }

    fun init() {
        setupTimeStampsObserver()
        setupSkipOpEdButton()
        if (PrefManager.getVal(PrefName.TimeStampsEnabled)) {
            startTracking()
        }
    }

    private fun setupTimeStampsObserver() {
        model.timeStamps.observe(activity) { stamps ->
            if (!stamps.isNullOrEmpty()) {
                isTimeStampsLoaded = true
                val adGroups = stamps.flatMap {
                    listOf(
                        (it.interval.startTime * 1000).toLong(),
                        (it.interval.endTime * 1000).toLong()
                    )
                }.toLongArray()
                val playedAdGroups = stamps.flatMap {
                    listOf(false, false)
                }.toBooleanArray()
                playerView.setExtraAdGroupMarkers(adGroups, playedAdGroups)
                exoSkipOpEd.visibility = View.VISIBLE
            } else {
                isTimeStampsLoaded = false
                exoSkipOpEd.visibility = View.GONE
                playerView.setExtraAdGroupMarkers(longArrayOf(), booleanArrayOf())
            }
        }
    }

    private fun setupSkipOpEdButton() {
        exoSkipOpEd.alpha = if (PrefManager.getVal(PrefName.AutoSkipOPED)) 1f else 0.3f
        exoSkipOpEd.setOnClickListener {
            val enabled = PrefManager.getVal<Boolean>(PrefName.AutoSkipOPED)
            if (enabled) {
                snackString(activity.getString(R.string.disabled_auto_skip), activity)
                PrefManager.setVal(PrefName.AutoSkipOPED, false)
            } else {
                snackString(activity.getString(R.string.auto_skip), activity)
                PrefManager.setVal(PrefName.AutoSkipOPED, true)
            }
            exoSkipOpEd.alpha = if (PrefManager.getVal(PrefName.AutoSkipOPED)) 1f else 0.3f
        }
    }

    fun startTracking() {
        isUpdating = true
        handler.removeCallbacks(updateRunnable)
        handler.post(updateRunnable)
    }

    fun stopTracking() {
        isUpdating = false
        handler.removeCallbacks(updateRunnable)
        cancelTimer()
    }

    fun resetForNewEpisode() {
        disappeared = false
        functionStarted = false
        isTimeStampsLoaded = false
        skippedTimeStamps.clear()
        cancelTimer()
    }

    fun skipCurrentInterval() {
        val new = currentTimeStamp ?: return
        val player = getPlayer() ?: return
        player.seekTo((new.interval.endTime * 1000).toLong())
    }

    private fun cancelTimer() {
        countDownTimer?.cancel()
        countDownTimer = null
    }

    private fun updateTimeStamp() {
        val player = getPlayer() ?: return
        if (player.playbackState.value == PlaybackState.IDLE) return

        val playerCurrentTime = player.currentPosition.value / 1000.0
        currentTimeStamp = model.timeStamps.value?.find { timestamp ->
            timestamp.interval.startTime <= playerCurrentTime &&
                    playerCurrentTime < timestamp.interval.endTime - 1
        }

        val new = currentTimeStamp
        timeStampText.text = if (new != null) {
            fun disappearSkip() {
                functionStarted = true
                skipTimeButton.visibility = View.VISIBLE
                exoSkip.visibility = View.GONE
                skipTimeText.text = new.displayLabel()
                skipTimeButton.setOnClickListener {
                    player.seekTo((new.interval.endTime * 1000).toLong())
                }

                cancelTimer()
                countDownTimer = object : CountDownTimer(5000, 1000) {
                    override fun onTick(millisUntilFinished: Long) {
                        if (currentTimeStamp == null) {
                            skipTimeButton.visibility = View.GONE
                            exoSkip.isVisible = PrefManager.getVal<Int>(PrefName.SkipTime) > 0
                            disappeared = false
                            functionStarted = false
                            cancelTimer()
                        }
                    }

                    override fun onFinish() {
                        skipTimeButton.visibility = View.GONE
                        exoSkip.isVisible = PrefManager.getVal<Int>(PrefName.SkipTime) > 0
                        disappeared = true
                        functionStarted = false
                        cancelTimer()
                    }
                }.start()
            }

            if (PrefManager.getVal(PrefName.ShowTimeStampButton)) {
                if (!functionStarted && !disappeared && PrefManager.getVal(PrefName.AutoHideTimeStamps)) {
                    disappearSkip()
                } else if (!PrefManager.getVal<Boolean>(PrefName.AutoHideTimeStamps)) {
                    skipTimeButton.visibility = View.VISIBLE
                    exoSkip.visibility = View.GONE
                    skipTimeText.text = new.displayLabel()
                    skipTimeButton.setOnClickListener {
                        player.seekTo((new.interval.endTime * 1000).toLong())
                    }
                }
            }

            if (PrefManager.getVal(PrefName.AutoSkipOPED) &&
                (new.skipType == "op" || new.skipType == "ed") &&
                !skippedTimeStamps.contains(new)
            ) {
                player.seekTo((new.interval.endTime * 1000).toLong())
                skippedTimeStamps.add(new)
            }

            if (PrefManager.getVal(PrefName.AutoSkipRecap) &&
                new.skipType == "recap" &&
                !skippedTimeStamps.contains(new)
            ) {
                player.seekTo((new.interval.endTime * 1000).toLong())
                skippedTimeStamps.add(new)
            }

            new.displayLabel()
        } else {
            disappeared = false
            functionStarted = false
            skipTimeButton.visibility = View.GONE
            exoSkip.isVisible = PrefManager.getVal<Int>(PrefName.SkipTime) > 0
            ""
        }
    }
}
