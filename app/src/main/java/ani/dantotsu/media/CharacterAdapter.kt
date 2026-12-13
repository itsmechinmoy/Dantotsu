package ani.dantotsu.media

import ani.dantotsu.setAnimation
import android.content.Intent
import android.view.ViewGroup
import androidx.compose.ui.platform.LocalContext
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.copyToClipboard
import ani.dantotsu.ui.components.ComposeItemHolder
import java.io.Serializable

class CharacterAdapter(
    private val characterList: MutableList<Character>,
    private val clickEnabled: Boolean = true
) : RecyclerView.Adapter<ComposeItemHolder>() {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        ComposeItemHolder.create(parent, matchWidth = false)

    override fun onBindViewHolder(holder: ComposeItemHolder, position: Int) {
        setAnimation(holder.itemView.context, holder.itemView)
        val character = characterList.getOrNull(position) ?: return
        holder.show {
            val context = LocalContext.current
            PosterCard(
                image = character.image, title = character.name,
                subtitle = if (character.role.lowercase() == "null") "" else character.role,
                onClick = {
                    if (clickEnabled) context.startActivity(
                        Intent(context, CharacterDetailsActivity::class.java).putExtra("character", character as Serializable)
                    )
                },
                onLongClick = { copyToClipboard(character.name ?: "") },
            )
        }
    }

    override fun getItemCount(): Int = characterList.size
}
