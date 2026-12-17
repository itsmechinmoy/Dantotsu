package ani.dantotsu.ui.tv

import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import ani.dantotsu.ui.components.RailState

/**
 * D-pad movement between a page and the side menu beside it. The page is a view inside Compose, so
 * neither finds the other by focus search.
 *
 * Left (once the page has nowhere further to go), Menu and Back reach the menu; Right returns.
 */
class RailFocus(
    private val activity: ComponentActivity,
    private val rail: RailState,
    private val page: () -> View?,
) {
    /**
     * Gives a remote's Back to the menu before whatever Back does otherwise. Call after the screen's
     * own back callback is added.
     */
    fun takeBack(root: View) {
        val toRail = activity.onBackPressedDispatcher.addCallback(activity, enabled = false) { rail.requestFocus() }
        val observer: ViewTreeObserver = root.viewTreeObserver
        fun update(inTouchMode: Boolean) {
            toRail.isEnabled = !inTouchMode && !rail.hasFocus
        }
        observer.addOnGlobalFocusChangeListener { _, _ -> update(root.isInTouchMode) }
        observer.addOnTouchModeChangeListener(::update)
        update(root.isInTouchMode)
    }

    /** Call with whether the screen used the key; returns true if it was used here or there. */
    fun dispatch(event: KeyEvent, used: Boolean): Boolean {
        if (used || event.action != KeyEvent.ACTION_DOWN) return used
        return when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> !rail.hasFocus && !canMove(View.FOCUS_LEFT) && rail.requestFocus()
            KeyEvent.KEYCODE_DPAD_RIGHT -> rail.hasFocus && focusPage()
            KeyEvent.KEYCODE_MENU -> !rail.hasFocus && rail.requestFocus()
            else -> false
        }
    }

    /** Moves focus to the page, as choosing a section in the menu does on a TV. */
    fun focusPage(): Boolean = page()?.requestFocus(View.FOCUS_RIGHT) == true

    private fun canMove(direction: Int): Boolean {
        val focused = activity.currentFocus ?: return false
        val next = focused.focusSearch(direction)
        return next != null && next !== focused
    }
}
