package ani.dantotsu.media.anime.mpv

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import ani.dantotsu.R
import ani.dantotsu.others.Xubtitle

/**
 * Fills [parent] with what stays Android views: the video frame, the subtitle views and the touch
 * areas the gestures listen on. [overlay] (the Compose controls) goes above the touch areas, where
 * the controller was, and the touch observer last. The ids are the ones in `ids.xml`.
 */
internal fun buildPlayerSurface(parent: FrameLayout, overlay: View) {
    val context = parent.context
    val density = context.resources.displayMetrics.density
    val match = ViewGroup.LayoutParams.MATCH_PARENT
    val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
    fun dp(value: Int) = (value * density).toInt()

    parent.addView(
        FrameLayout(context).apply {
            id = R.id.exo_content_frame
            addView(View(context).apply {
                id = R.id.exo_shutter
                setBackgroundColor(Color.parseColor("#8F000000"))
            }, FrameLayout.LayoutParams(match, match))
            addView(ImageView(context).apply {
                id = R.id.exo_artwork
                scaleType = ImageView.ScaleType.FIT_XY
            }, FrameLayout.LayoutParams(match, match))
            addView(TextView(context).apply {
                id = R.id.exo_error_message
                setBackgroundColor(context.getColor(R.color.bg))
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(16), dp(16), dp(16))
                visibility = View.GONE
            }, FrameLayout.LayoutParams(match, match, Gravity.CENTER))
        },
        FrameLayout.LayoutParams(match, match, Gravity.CENTER)
    )
    parent.addView(
        View(context).apply {
            id = R.id.exo_subtitles
            visibility = View.GONE
        },
        FrameLayout.LayoutParams(match, match, Gravity.BOTTOM).apply { bottomMargin = dp(16) }
    )
    parent.addView(
        Xubtitle(context).apply {
            id = R.id.customSubtitleView
            visibility = View.GONE
        },
        FrameLayout.LayoutParams(match, wrap, Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM)
    )

    // taps here (the top and bottom strips and the middle) toggle the controller
    parent.addView(View(context).apply { id = R.id.exo_full_area }, FrameLayout.LayoutParams(match, match))
    parent.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(View(context).apply { id = R.id.exo_rewind_area }, LinearLayout.LayoutParams(0, match, 1f))
            addView(View(context), LinearLayout.LayoutParams(dp(128), match))
            addView(View(context).apply { id = R.id.exo_forward_area }, LinearLayout.LayoutParams(0, match, 1f))
        },
        FrameLayout.LayoutParams(match, match).apply {
            topMargin = dp(64)
            bottomMargin = dp(64)
        }
    )

    parent.addView(overlay, FrameLayout.LayoutParams(match, match))
    parent.addView(View(context).apply { id = R.id.exo_touch_view }, FrameLayout.LayoutParams(match, match))
}
