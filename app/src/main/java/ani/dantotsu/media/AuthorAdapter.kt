package ani.dantotsu.media

import android.widget.ImageView
import ani.dantotsu.ui.components.startWithSharedImage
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
            var cover: ImageView? = null
            PosterCard(
                transitionName = "characterCover",
                onImage = { cover = it },
                image = author.image, title = author.name, subtitle = author.role,
                onClick = {
                    val slug = author.slug
                    if (slug != null) ani.dantotsu.media.comick.ComickPersonActivity.open(context, slug, author.name)
                    else if (clickEnabled) startWithSharedImage(
                        context, Intent(context, AuthorActivity::class.java).putExtra("author", author as Serializable), cover
                    )
                },
            )
        }
    }

    override fun getItemCount(): Int = authorList.size
}
