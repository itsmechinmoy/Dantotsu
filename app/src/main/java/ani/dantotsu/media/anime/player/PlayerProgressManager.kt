package ani.dantotsu.media.anime.player

import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.updateProgress
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.media.anime.mpv.MpvVideoView
import ani.dantotsu.media.anime.mpv.PlaybackState
import ani.dantotsu.notifications.subscription.SubscriptionHelper
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import ani.dantotsu.util.customAlertDialog
import ani.dantotsu.widgets.continue_widget.ContinueWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class PlayerProgressManager(
    private val activity: AppCompatActivity,
    private val model: MediaDetailsViewModel,
    private val getPlayer: () -> MpvVideoView?,
    private val isPlayerInitialized: () -> Boolean,
    /** The server name and video playing now, to preload the same stream of the next episode. */
    private val currentStream: () -> Pair<String?, ani.dantotsu.parsers.Video?> = { null to null },
) {

    private val handler = Handler(Looper.getMainLooper())
    private var preloading = false
    private var lastSubscriptionPromptEpisode: String? = null
    private var isTrackingProgress = false
    private var isProgressSavedForCurrentEpisode = false

    private val progressRunnable = object : Runnable {
        override fun run() {
            checkAndPreloadProgress()
            if (isTrackingProgress) {
                handler.postDelayed(this, 2500)
            }
        }
    }

    var episodeLength: Float = 0f
    var currentEpisodeIndex: Int = 0
    var episodeArr: List<String> = emptyList()
    var episodes: MutableMap<String, Episode> = mutableMapOf()
    var episodeTitleArr: ArrayList<String> = arrayListOf()
    var media: Media? = null

    fun startTracking() {
        isTrackingProgress = true
        preloading = false
        isProgressSavedForCurrentEpisode = false
        handler.removeCallbacks(progressRunnable)
        handler.post(progressRunnable)
        updateWidgetState(isExiting = false)
    }

    fun stopTracking() {
        isTrackingProgress = false
        handler.removeCallbacks(progressRunnable)
        updateWidgetState(isExiting = true)
    }

    fun updateWidgetState(isExiting: Boolean) {
        val m = media ?: return
        val currentEpTitle = episodeTitleArr.getOrNull(currentEpisodeIndex)
        ContinueWidget.updatePlaybackState(
            activity,
            m.userPreferredName,
            m.cover,
            currentEpTitle,
            isExiting = isExiting
        )
    }

    private fun checkAndPreloadProgress() {
        val player = getPlayer() ?: return
        val m = media ?: return
        val dur = player.duration.value
        if (!isPlayerInitialized() || dur <= 0L) return

        val duration = if (episodeLength > 0f) episodeLength else dur.toFloat()
        if (duration <= 0f) return

        val watchRatio = player.currentPosition.value.toFloat() / duration
        val watchPercentage = PrefManager.getVal<Float>(PrefName.WatchPercentage)

        if (watchRatio > watchPercentage) {
            if (!isProgressSavedForCurrentEpisode) {
                isProgressSavedForCurrentEpisode = true
                updateAniProgress()
            }
            if (!preloading) {
                preloading = true
                nextEpisode(false) { i ->
                    val nextKey = episodeArr.getOrNull(currentEpisodeIndex + i) ?: return@nextEpisode
                    val ep = episodes[nextKey] ?: return@nextEpisode
                    val selected = m.selected ?: return@nextEpisode
                    val (server, video) = currentStream()
                    val durationSec = duration / 1000.0
                    activity.lifecycleScope.launch(Dispatchers.IO) {
                        if (selected.server != null) {
                            model.loadEpisodeSingleVideo(ep, selected, false)
                        } else {
                            model.loadEpisodeVideos(ep, selected.sourceIndex, false)
                        }
                        // the links are in, now the first minute of the video itself
                        NextEpisodePreloader.preload(activity, ep, server, video, durationSec)
                    }
                }
            }
        }
    }

    fun updateAniProgress(forceComplete: Boolean = false) {
        val player = getPlayer() ?: return
        val m = media ?: return
        val incognito = PrefManager.getVal<Boolean>(PrefName.Incognito)
        val duration = if (episodeLength > 0f) episodeLength else player.duration.value.toFloat()

        val episodeEnd = forceComplete ||
                player.playbackState.value == PlaybackState.ENDED ||
                (duration > 0f && player.currentPosition.value.toFloat() / duration > PrefManager.getVal<Float>(PrefName.WatchPercentage))
        val episode0 = currentEpisodeIndex == 0 && PrefManager.getVal<Boolean>(PrefName.ChapterZeroPlayer)

        if (shouldSaveProgress(m, episodeEnd, episode0, incognito)) {
            val epNum = resolveEpisodeProgressNumber(m, episode0 && !episodeEnd)
            updateProgress(m, epNum)
        }
        maybeHandleSubscriptionAfterEpisodeCompletion(episodeEnd, incognito)
    }

    private fun shouldSaveProgress(m: Media, episodeEnd: Boolean, episode0: Boolean, incognito: Boolean): Boolean {
        if (incognito || (!episodeEnd && !episode0)) return false
        val isExt = m.origin == ani.dantotsu.connections.MediaServiceType.EXTENSIONS.id
        val hasTracker = Anilist.userid != null ||
            ani.dantotsu.connections.mal.MAL.token != null ||
            ani.dantotsu.connections.comick.Comick.token != null
        if (!isExt && !hasTracker) return false
        val saveAllowed = PrefManager.getCustomVal("${m.id}_save_progress", true)
        val adultAllowed = if (m.isAdult) PrefManager.getVal(PrefName.UpdateForHPlayer) else true
        return saveAllowed && adultAllowed
    }

    private fun resolveEpisodeProgressNumber(m: Media, isZeroOnly: Boolean): String {
        if (isZeroOnly) return "0"
        val epKey = episodeArr.getOrNull(currentEpisodeIndex)
        return epKey?.let { episodes[it]?.number }
            ?: epKey
            ?: m.anime?.selectedEpisode
            ?: "1"
    }

    private fun maybeHandleSubscriptionAfterEpisodeCompletion(episodeEnd: Boolean, incognito: Boolean) {
        if (!episodeEnd || incognito) return
        val m = media ?: return
        val epKey = episodeArr.getOrNull(currentEpisodeIndex)
        val currentEpisode = epKey?.let { episodes[it]?.number }
            ?: epKey
            ?: m.anime?.selectedEpisode
            ?: return
        if (lastSubscriptionPromptEpisode == currentEpisode) return
        lastSubscriptionPromptEpisode = currentEpisode

        val subscriptionsEnabled = PrefManager.getVal<Boolean>(PrefName.SubscriptionPromptAtEnd)
        if (!subscriptionsEnabled) return

        val isCompleted = isAnimeCompleted(m)
        val alreadySubscribed = SubscriptionHelper.getSubscriptions().containsKey(m.id)
        if (isCompleted) {
            if (alreadySubscribed) {
                SubscriptionHelper.saveSubscription(m, false)
                toast(activity.getString(R.string.unsubscribed_notification))
            }
            return
        }
        if (alreadySubscribed) return
        if (PrefManager.getCustomVal("${m.id}_subscription_declined", false)) return

        val caughtUp = episodeArr.getOrNull(currentEpisodeIndex + 1) == null
        if (!caughtUp) return

        activity.customAlertDialog().apply {
            setTitle(activity.getString(R.string.subscribe_prompt_title))
            setMessage(activity.getString(R.string.subscribe_prompt_anime_message, m.userPreferredName))
            setPosButton(R.string.yes) {
                SubscriptionHelper.saveSubscription(m, true)
                toast(activity.getString(R.string.subscribed_notification, activity.getString(R.string.anime)))
            }
            setNegButton(R.string.no) {
                PrefManager.setCustomVal("${m.id}_subscription_declined", true)
            }
            show()
        }
    }

    private fun isAnimeCompleted(m: Media): Boolean {
        if (m.status == "FINISHED") return true
        if (m.userStatus == "COMPLETED") return true
        val totalEpisodes = m.anime?.totalEpisodes ?: return false
        val currentEpisodeNumber = m.anime.selectedEpisode?.toFloatOrNull() ?: return false
        return currentEpisodeNumber >= totalEpisodes
    }

    fun nextEpisode(
        showToast: Boolean = true,
        runnable: (Int) -> Unit
    ) {
        var isFiller = true
        var i = 1
        while (isFiller) {
            if (episodeArr.size > currentEpisodeIndex + i) {
                isFiller = if (PrefManager.getVal(PrefName.AutoSkipFiller)) {
                    episodes[episodeArr[currentEpisodeIndex + i]]?.filler ?: false
                } else {
                    false
                }
                if (!isFiller) runnable.invoke(i)
                i++
            } else {
                if (showToast) {
                    toast(activity.getString(R.string.no_next_episode))
                }
                isFiller = false
            }
        }
    }
}
