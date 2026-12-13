package ani.dantotsu.media.novel

import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.media.PosterCard
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.ui.components.ComposeItemHolder

class NovelSearchResultAdapter(
    private val results: List<ShowResponse>,
    private val onClick: (ShowResponse) -> Unit
) : RecyclerView.Adapter<ComposeItemHolder>() {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        ComposeItemHolder.create(parent, matchWidth = false)

    override fun onBindViewHolder(holder: ComposeItemHolder, position: Int) {
        val item = results[position]
        holder.show {
            var expanded by remember(item) { mutableStateOf(false) }
            PosterCard(
                marquee = true,
                image = item.coverUrl.url, title = item.name, expanded = expanded,
                onClick = { onClick(item) },
                onLongClick = { expanded = !expanded },
            )
        }
    }

    override fun getItemCount(): Int = results.size
}
