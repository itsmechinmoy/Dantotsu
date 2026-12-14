package ani.dantotsu.ui.tv

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.core.view.descendants
import androidx.recyclerview.widget.RecyclerView

/**
 * D-pad movement between a page and the bar floating over it. They overlap, and a Compose page is
 * one view filling the screen, so focus search finds neither from the other.
 *
 * Down (once the page has nowhere further to go), Menu and Back reach the bar; Up returns.
 */
class FloatingBarFocus(
    private val activity: ComponentActivity,
    private val bar: View,
    private val selectedTab: () -> Int,
    private val page: () -> View?,
) {
    /**
     * Gives a remote's Back to the bar before whatever Back does otherwise. Call after the screen's
     * own back callback is added.
     */
    fun takeBack() {
        val toBar = activity.onBackPressedDispatcher.addCallback(activity, enabled = false) { focusBar() }
        val observer: ViewTreeObserver = bar.rootView.viewTreeObserver
        fun update(inTouchMode: Boolean) {
            toBar.isEnabled = !inTouchMode && bar.isShown && !bar.hasFocus()
        }
        observer.addOnGlobalFocusChangeListener { _, _ -> update(bar.isInTouchMode) }
        observer.addOnTouchModeChangeListener(::update)
        update(bar.isInTouchMode)
    }

    /** Call with whether the screen used the key; returns true if it was used here or there. */
    fun dispatch(event: KeyEvent, used: Boolean): Boolean {
        if (used || event.action != KeyEvent.ACTION_DOWN || !bar.isShown) return used
        return when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_DOWN -> !bar.hasFocus() && !canMove(View.FOCUS_DOWN) && focusBar()
            KeyEvent.KEYCODE_DPAD_UP ->
                bar.hasFocus() && !canMove(View.FOCUS_UP) && page()?.requestFocus(View.FOCUS_UP) == true
            KeyEvent.KEYCODE_MENU -> focusBar()
            else -> false
        }
    }

    private fun canMove(direction: Int): Boolean {
        val focused = activity.currentFocus ?: return false
        val next = focused.focusSearch(direction)
        return next != null && next !== focused
    }

    /** Lands on the tab of the page being shown, so pressing OK by mistake changes nothing. */
    private fun focusBar(): Boolean {
        val tabs = (bar as? ViewGroup)?.descendants?.filterIsInstance<RecyclerView>()?.firstOrNull()
        val selected = tabs?.findViewHolderForAdapterPosition(selectedTab())?.itemView
        return selected?.requestFocus() == true || bar.requestFocus()
    }
}
