package ani.dantotsu.media

import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.ui.components.ComposeItemHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

abstract class SourceAdapter(
    private val sources: List<ShowResponse>,
    private val dialogFragment: SourceSearchDialogFragment,
    private val scope: CoroutineScope
) : RecyclerView.Adapter<ComposeItemHolder>() {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        ComposeItemHolder.create(parent, matchWidth = false)

    override fun onBindViewHolder(holder: ComposeItemHolder, position: Int) {
        val source = sources[position]
        holder.show {
            var expanded by remember(source) { mutableStateOf(false) }
            PosterCard(
                marquee = true,
                image = source.coverUrl.url, title = source.name, expanded = expanded,
                onClick = {
                    dialogFragment.dismiss()
                    scope.launch(Dispatchers.IO) { onItemClick(source) }
                },
                onLongClick = { expanded = !expanded },
            )
        }
    }

    override fun getItemCount(): Int = sources.size

    abstract suspend fun onItemClick(source: ShowResponse)
}
