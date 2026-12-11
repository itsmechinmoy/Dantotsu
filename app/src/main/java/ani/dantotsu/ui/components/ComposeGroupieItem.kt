package ani.dantotsu.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import ani.dantotsu.R
import ani.dantotsu.ui.theme.DantotsuTheme
import com.xwray.groupie.GroupieViewHolder
import com.xwray.groupie.Item

/**
 * A Groupie row drawn by a composable. Groupie needs a layout resource to inflate, so every subclass
 * shares the single ComposeView host layout.
 */
abstract class ComposeGroupieItem : Item<GroupieViewHolder>() {
    @Composable
    abstract fun Content()

    override fun getLayout(): Int = R.layout.item_compose_host

    override fun bind(viewHolder: GroupieViewHolder, position: Int) {
        (viewHolder.itemView as ComposeView).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { DantotsuTheme { this@ComposeGroupieItem.Content() } }
        }
    }
}
