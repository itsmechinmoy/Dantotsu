package ani.dantotsu.media

import ani.dantotsu.setAnimation
import android.content.Intent
import android.view.ViewGroup
import androidx.compose.ui.platform.LocalContext
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.copyToClipboard
import ani.dantotsu.ui.components.ComposeItemHolder
import java.io.Serializable

class StudioAdapter(
    private val studioList: MutableList<Studio>
) : RecyclerView.Adapter<ComposeItemHolder>() {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        ComposeItemHolder.create(parent, matchWidth = false)

    override fun onBindViewHolder(holder: ComposeItemHolder, position: Int) {
        setAnimation(holder.itemView.context, holder.itemView)
        val studio = studioList.getOrNull(position) ?: return
        holder.show {
            val context = LocalContext.current
            PosterCard(
                image = studio.imageUrl, title = studio.name,
                onClick = { context.startActivity(Intent(context, StudioActivity::class.java).putExtra("studio", studio as Serializable)) },
                onLongClick = { copyToClipboard(studio.name) },
            )
        }
    }

    override fun getItemCount(): Int = studioList.size
}
