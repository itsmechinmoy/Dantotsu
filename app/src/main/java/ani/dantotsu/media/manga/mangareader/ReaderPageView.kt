package ani.dantotsu.media.manga.mangareader

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ProgressBar
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.NoGestureSubsamplingImageView
import ani.dantotsu.R
import com.alexvasilkov.gestures.views.GestureFrameLayout

/**
 * Builds one reader page: a zoomable frame holding the image, its loading spinner and a cover view.
 * Child ids match what the reader code looks up with `findViewById`.
 */
fun readerPageView(context: Context): GestureFrameLayout {
    val matchParent = ViewGroup.LayoutParams.MATCH_PARENT
    return GestureFrameLayout(context).apply {
        layoutParams = RecyclerView.LayoutParams(matchParent, matchParent)
        controller.settings.apply {
            disableGestures()
            doubleTapZoom = 1.5f
            maxZoom = 6f
            isRestrictRotation = true
            isRotationEnabled = true
        }
        addView(
            FrameLayout(context).apply {
                addView(
                    NoGestureSubsamplingImageView(context, null).apply {
                        id = R.id.imgProgImageNoGestures
                        isFocusable = false
                        isPanEnabled = false
                        isZoomEnabled = false
                    },
                    FrameLayout.LayoutParams(matchParent, matchParent, Gravity.CENTER)
                )
                addView(
                    ProgressBar(context).apply { id = R.id.imgProgProgress },
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
                    )
                )
                addView(View(context).apply { id = R.id.imgProgCover }, FrameLayout.LayoutParams(matchParent, matchParent))
            },
            FrameLayout.LayoutParams(matchParent, matchParent)
        )
    }
}
