package ani.dantotsu.media.anime.mpv

import android.graphics.Bitmap
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import ani.dantotsu.R
import ani.dantotsu.ui.components.IconHandle
import ani.dantotsu.ui.components.SliderHandle
import ani.dantotsu.ui.components.SpinnerHandle
import ani.dantotsu.ui.components.TextHandle
import ani.dantotsu.ui.components.ViewHandle

/** A handle whose margins the activity sets in pixels, as it did through `updateLayoutParams`. */
@Stable
open class MarginsHandle(visible: Boolean = true) : ViewHandle(visible) {
    var marginStart by mutableIntStateOf(0)
    var marginEnd by mutableIntStateOf(0)
    var topMargin by mutableIntStateOf(0)
    var bottomMargin by mutableIntStateOf(0)
}

/**
 * The circle that floods one half of the player on a double tap. [circularReveal] opens it from the
 * tap the way `View.circularReveal` did.
 */
@Stable
class RevealHandle : ViewHandle() {
    /** Where the card sits in the player, as the old view's `x`/`y`. */
    internal var x = 0f
    internal var y = 0f
    internal var revealCenter by mutableStateOf(Offset.Zero)
    internal var revealDuration = 0L
    internal var revealRun by mutableIntStateOf(0)

    fun circularReveal(ex: Int, ey: Int, subX: Boolean, time: Long) {
        revealCenter = Offset(if (subX) ex - x else ex.toFloat(), ey - y)
        revealDuration = time
        revealRun++
    }
}

/** The seek preview frame over the time bar. */
@Stable
class SeekFrameHandle : ViewHandle(visible = false) {
    var bitmap: Bitmap? by mutableStateOf(null)
    var frameWidth by mutableIntStateOf(0)
    var frameHeight by mutableIntStateOf(0)
}

/** The cast button's state; the `MediaRouteButton` itself stays an Android view. */
@Stable
class CastSlot {
    var visibility by mutableIntStateOf(android.view.View.GONE)
}

/**
 * Every control of the player, under the names of the old `exo_*` views. The player view, its
 * activity and the compact player in the details page drive these; [PlayerControlsOverlay] draws them.
 */
@Stable
class PlayerControls {
    var isCompact by mutableStateOf(false)

    // --- double tap feedback ---
    val fastRewind = RevealHandle().apply { alpha = 0f }
    val fastForward = RevealHandle().apply { alpha = 0f }
    val fastRewindAnim = IconTextHandle(R.drawable.anim_rewind, "-10")
    val fastForwardAnim = IconTextHandle(R.drawable.anim_skip, "10+")

    // --- controller ---
    val controller = ViewHandle()
    val blackScreen = ViewHandle()
    val controllerMargin = MarginsHandle()
    val controllerCont = ViewHandle()
    val topCont = ViewHandle()
    val bottomCont = ViewHandle()
    val timelineCont = ViewHandle()

    val back = IconHandle(R.drawable.ic_round_arrow_back_ios_new_24)
    val episodeSelect = SpinnerHandle()
    val animeTitle = TextHandle().apply { alpha = 0.75f }
    val together = IconHandle(R.drawable.ic_round_groups_24)
    val playbackSpeed = IconHandle(R.drawable.ic_round_slow_motion_video_24)
    val lock = IconHandle(R.drawable.ic_round_lock_open_24)
    val videoInfo = TextHandle().apply { alpha = 0.75f }

    val prevEp = IconHandle(R.drawable.ic_round_skip_previous_24)
    val fastRewindButtonCont = ViewHandle(visible = false)
    val fastRewindButton = IconHandle(R.drawable.ic_round_fast_rewind_24)
    val play = IconHandle(R.drawable.anim_play_to_pause).apply { setAnimatedImageResource(R.drawable.anim_play_to_pause) }
    val fastForwardButtonCont = ViewHandle(visible = false)
    val fastForwardButton = IconHandle(R.drawable.ic_round_fast_forward_24)
    val nextEp = IconHandle(R.drawable.ic_round_skip_next_24)

    val skip = ViewHandle()
    val skipTime = TextHandle("85")
    val settings = IconHandle(R.drawable.ic_round_video_settings_24)
    val source = IconHandle(R.drawable.ic_round_source_24)
    val sub = IconHandle(R.drawable.ic_round_subtitles_24, visible = false).apply { scaleX = -1f }
    val audio = IconHandle(R.drawable.ic_round_audiotrack_24, visible = false)
    val chapters = ViewHandle(visible = false)
    val chapterTime = TextHandle()
    val chapterBullet = TextHandle(" • ")
    val chapterName = TextHandle(visible = false)
    val rotate = IconHandle(R.drawable.ic_round_screen_rotation_alt_24, visible = false)
    val cast = CastSlot()
    val screenshot = IconHandle(R.drawable.ic_round_screenshot_24)
    val pip = IconHandle(R.drawable.ic_round_picture_in_picture_alt_24)
    val skipOpEd = IconHandle(R.drawable.ic_round_play_disabled_24, visible = false)
    val screen = IconHandle(R.drawable.ic_round_fullscreen_24)

    val position = TextHandle()
    val duration = TextHandle()
    val timeStampText = TextHandle()
    val progress = DantotsuTimeBar()
    val unlock = IconHandle(R.drawable.ic_round_lock_24, visible = false)

    // --- over the controller ---
    val fastForwardText = TextHandle(visible = false)
    val skipTimestamp = ViewHandle(visible = false)
    val skipTimestampText = TextHandle()
    val brightnessCont = MarginsHandle(visible = false)
    val brightness = SliderHandle(0f, 10f).apply { value = 2f }
    val volumeCont = MarginsHandle(visible = false)
    val volume = SliderHandle(0f, 10f).apply { value = 2f }
    val buffering = ViewHandle()
    val seekFrame = SeekFrameHandle()

    /** Whether anything focusable in the overlay holds focus, as the old views' `focusedChild`. */
    fun hasFocusedControl(): Boolean = controller.hasFocusState || skipTimestamp.hasFocusState ||
        brightnessCont.hasFocusState || volumeCont.hasFocusState
}

/** A `TextView` with an animated drawable above its text, like the double tap "+10" labels. */
@Stable
class IconTextHandle(icon: Int, text: CharSequence) : ViewHandle() {
    val label = TextHandle(text)
    val icon = IconHandle(icon).apply { setAnimatedImageResource(icon) }

    var text: CharSequence?
        get() = label.text
        set(value) {
            label.text = value
        }

    init {
        alpha = 0f
    }
}
