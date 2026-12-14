package ani.dantotsu.media.anime.mpv

import android.view.KeyEvent
import android.view.View
import androidx.core.view.isVisible
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.tv.isConfirmKey

/**
 * What a TV remote does to the player, shared by the full screen and the compact player.
 *
 * With the controls hidden the D-pad drives playback; with them showing it moves between them.
 */
internal class PlayerRemoteKeys(private val player: DantotsuPlayerView) {

    /** Keys whose press was used here, so their release must not reach anything else. */
    private val consumed = mutableSetOf<Int>()

    /** False leaves the key to the controls, for focus movement and clicks. */
    fun handle(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return consumed.remove(event.keyCode)
        val used = when {
            isTransportKey(event.keyCode) -> {
                if (event.repeatCount == 0 || isSeekKey(event.keyCode)) onTransportKey(event.keyCode)
                true
            }
            else -> onPadKey(event)
        }
        if (used) consumed += event.keyCode
        return used
    }

    private fun onTransportKey(keyCode: Int) {
        val playing = player.mpvView.isPlaying.value
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> togglePlayback()
            KeyEvent.KEYCODE_MEDIA_PLAY -> if (!playing) togglePlayback()
            KeyEvent.KEYCODE_MEDIA_PAUSE -> if (playing) togglePlayback()
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> seek(forward = true)
            KeyEvent.KEYCODE_MEDIA_REWIND -> seek(forward = false)
            KeyEvent.KEYCODE_MEDIA_NEXT -> click(R.id.exo_next_ep)
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> click(R.id.exo_prev_ep)
            KeyEvent.KEYCODE_CAPTIONS -> click(R.id.exo_sub)
            KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK -> click(R.id.exo_audio)
            KeyEvent.KEYCODE_INFO -> showControls(R.id.exo_play)
            KeyEvent.KEYCODE_MENU ->
                if (player.isControllerFullyVisible) player.hideController() else showControls(R.id.exo_play)
        }
    }

    private fun onPadKey(event: KeyEvent): Boolean {
        val unlock = player.findViewById<View>(R.id.exo_unlock)
        return when {
            unlock?.isVisible == true -> onLockedKey(event, unlock)
            !player.isControllerFullyVisible -> onHiddenKey(event)
            else -> {
                player.showController() // restarts the auto hide timer
                if (player.focusedChild != null) false else showControls(R.id.exo_play)
            }
        }
    }

    /** While locked the only thing to reach is the unlock button. */
    private fun onLockedKey(event: KeyEvent, unlock: View): Boolean {
        player.showController()
        if (unlock.isFocused) return !event.isConfirmKey()
        unlock.requestFocus()
        return true
    }

    private fun onHiddenKey(event: KeyEvent): Boolean {
        val confirm = event.isConfirmKey()
        // the compact player sits in a page, so the arrows have to be able to leave it
        if (player.isCompact) return confirm && showControls(R.id.exo_play)
        val keyCode = event.keyCode
        return when {
            keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                seek(forward = keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)
                showControls(R.id.exo_progress)
            }
            confirm -> {
                if (event.repeatCount == 0) onConfirm()
                true
            }
            else -> showControls(R.id.exo_play)
        }
    }

    /** OK skips the opening or ending while its button is up, and otherwise plays or pauses. */
    private fun onConfirm() {
        val skip = player.findViewById<View>(R.id.exo_skip_timestamp)
        if (skip?.isVisible == true) {
            skip.performClick()
            return
        }
        togglePlayback()
        showControls(R.id.exo_play)
    }

    private fun togglePlayback() {
        player.playPauseButton?.performClick()
    }

    private fun seek(forward: Boolean) {
        val step = PrefManager.getVal<Int>(PrefName.SeekTime) * 1000L
        val mpv = player.mpvView
        mpv.seekTo(mpv.currentPosition.value + if (forward) step else -step)
        player.scheduleAutoHideIfVisible()
    }

    private fun click(id: Int) {
        player.findViewById<View>(id)?.takeIf { it.isVisible && it.isEnabled }?.performClick()
    }

    private fun showControls(focus: Int): Boolean {
        player.showController()
        player.findViewById<View>(focus)?.requestFocus()
        return true
    }

    companion object {
        private fun isSeekKey(keyCode: Int) =
            keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || keyCode == KeyEvent.KEYCODE_MEDIA_REWIND

        /** Playback buttons, which work wherever focus is. */
        fun isTransportKey(keyCode: Int) = when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK,
            KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_REWIND,
            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_CAPTIONS, KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK,
            KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_MENU,
            -> true
            else -> false
        }

        private fun isPadKey(event: KeyEvent) = event.isConfirmKey() || when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            -> true
            else -> false
        }

        fun handles(event: KeyEvent) = isTransportKey(event.keyCode) || isPadKey(event)
    }
}
