package ani.dantotsu.ui.tv

import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2

/**
 * Keeps D-pad focus off the pages a pager holds ready beside the one on screen, where it would
 * move about unseen.
 */
fun ViewPager2.keepFocusOnCurrentPage() {
    val pages = getChildAt(0) as? RecyclerView ?: return
    // the list of pages fills the screen; focus on it would leave the D-pad nowhere to go
    pages.isFocusable = false
    fun update(page: View) {
        val current = pages.getChildAdapterPosition(page) == currentItem
        (page as? ViewGroup)?.descendantFocusability =
            if (current) ViewGroup.FOCUS_AFTER_DESCENDANTS else ViewGroup.FOCUS_BLOCK_DESCENDANTS
    }

    fun updateAll() {
        for (i in 0 until pages.childCount) update(pages.getChildAt(i))
    }
    pages.addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
        override fun onChildViewAttachedToWindow(view: View) = update(view)
        override fun onChildViewDetachedFromWindow(view: View) {}
    })
    registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) = updateAll()
    })
    updateAll()
}
