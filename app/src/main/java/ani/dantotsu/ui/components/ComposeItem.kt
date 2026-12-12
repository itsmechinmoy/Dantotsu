package ani.dantotsu.ui.components

import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.ui.theme.DantotsuTheme

/** A RecyclerView row drawn by a composable; rebind by calling [show] again. */
class ComposeItemHolder private constructor(private val view: ComposeView) : RecyclerView.ViewHolder(view) {
    fun show(content: @Composable () -> Unit) {
        view.setContent { DantotsuTheme { content() } }
    }

    companion object {
        fun create(parent: ViewGroup, matchWidth: Boolean = true, matchHeight: Boolean = false): ComposeItemHolder {
            val view = ComposeView(parent.context).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                layoutParams = RecyclerView.LayoutParams(
                    if (matchWidth) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT,
                    if (matchHeight) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            }
            return ComposeItemHolder(view)
        }
    }
}
