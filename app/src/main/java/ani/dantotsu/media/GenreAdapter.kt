package ani.dantotsu.media

import android.content.Intent
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.currActivity
import ani.dantotsu.ui.components.ComposeItemHolder

class GenreAdapter(
    private val type: String,
    private val big: Boolean = false
) : RecyclerView.Adapter<ComposeItemHolder>() {
    var genres = mutableMapOf<String, String>()
    var pos = arrayListOf<String>()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        ComposeItemHolder.create(parent, matchWidth = false)

    override fun onBindViewHolder(holder: ComposeItemHolder, position: Int) {
        if (pos.size <= position) return
        val name = pos[position]
        holder.show {
            val context = LocalContext.current
            GenreCard(name, genres[name], if (big) 72.dp else 46.dp) {
                ContextCompat.startActivity(
                    context,
                    Intent(context, SearchActivity::class.java)
                        .putExtra("type", type)
                        .putExtra("genre", name)
                        .putExtra("sortBy", Anilist.sortBy[2])
                        .putExtra("search", true)
                        .also {
                            if (name.lowercase() == "hentai") {
                                if (!Anilist.adult) Toast.makeText(
                                    context, currActivity()?.getString(R.string.content_18), Toast.LENGTH_SHORT
                                ).show()
                                it.putExtra("hentai", true)
                            }
                        },
                    null
                )
            }
        }
    }

    override fun getItemCount(): Int = genres.size

    fun addGenre(genre: Pair<String, String>) {
        genres[genre.first] = genre.second
        pos.add(genre.first)
        notifyItemInserted(pos.size - 1)
    }
}
