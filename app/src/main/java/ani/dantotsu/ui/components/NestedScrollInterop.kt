package ani.dantotsu.ui.components

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection

/**
 * Lets scrolling inside a Compose screen reach a View parent such as the media details page's
 * collapsing app bar, the way the old XML RecyclerView and NestedScrollView did on their own.
 */
@Composable
fun Modifier.nestedScrollToViews(): Modifier {
    val host = LocalView.current
    SideEffect {
        var v: View? = host
        while (v != null && v !is ComposeView) v = v.parent as? View
        v?.isNestedScrollingEnabled = true
    }
    return nestedScroll(rememberNestedScrollInteropConnection())
}
