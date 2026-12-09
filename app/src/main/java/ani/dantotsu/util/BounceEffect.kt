package ani.dantotsu.util

import android.view.View
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/** Applies the user's "Bounce effect" preference to a scrollable view (list, scroll view, pager child). */
object BounceEffect {
    fun apply(view: View?) {
        view ?: return
        view.overScrollMode = if (PrefManager.getVal<Boolean>(PrefName.BounceEffect)) {
            View.OVER_SCROLL_ALWAYS
        } else {
            View.OVER_SCROLL_NEVER
        }
    }
}
