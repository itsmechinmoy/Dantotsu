package ani.dantotsu.media

import ani.dantotsu.setAnimation
import android.content.Intent
import android.view.ViewGroup
import androidx.compose.ui.platform.LocalContext
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.ui.components.ComposeItemHolder
import java.io.Serializable

class AuthorAdapter(
    private val authorList: MutableList<Author>,
    private val clickEnabled: Boolean = true
) : RecyclerView.Adapter<ComposeItemHolder>() {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        ComposeItemHolder.create(parent, matchWidth = false)

    override fun onBindViewHolder(holder: ComposeItemHolder, position: Int) {
        setAnimation(holder.itemView.context, holder.itemView)
        val author = authorList.getOrNull(position) ?: return
        holder.show {
            val context = LocalContext.current
            PosterCard(
                image = author.image, title = author.name, subtitle = author.role,
                onClick = {
                    if (clickEnabled) context.startActivity(
                        Intent(context, AuthorActivity::class.java).putExtra("author", author as Serializable)
                    )
                },
            )
        }
    }

    override fun getItemCount(): Int = authorList.size
}
