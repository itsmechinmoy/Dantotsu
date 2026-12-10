package ani.dantotsu.download.anime


import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.cardview.widget.CardView
import ani.dantotsu.R
import ani.dantotsu.download.OfflineCardData
import ani.dantotsu.download.offlineCell
import ani.dantotsu.loadImage
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName


class OfflineAnimeAdapter(
    private val context: Context,
    private var items: List<OfflineAnimeModel>,
    private val searchListener: OfflineAnimeSearchListener
) : BaseAdapter() {
    private val inflater: LayoutInflater =
        context.getSystemService(Context.LAYOUT_INFLATER_SERVICE) as LayoutInflater
    private var originalItems: List<OfflineAnimeModel> = items
    private var style: Int = PrefManager.getVal(PrefName.OfflineView)

    override fun getCount(): Int {
        return items.size
    }

    override fun getItem(position: Int): Any {
        return items[position]
    }

    override fun getItemId(position: Int): Long {
        return position.toLong()
    }

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val item = getItem(position) as OfflineAnimeModel
        val large = style == 0
        val icon = if (item.episodes.contains("Episode", ignoreCase = true)) {
            R.drawable.ic_round_movie_filter_24
        } else {
            R.drawable.ic_round_import_contacts_24
        }
        val data = OfflineCardData(
            title = item.title, score = item.score, image = item.image?.toString(),
            banner = item.banner?.toString(), type = item.type, typeIcon = icon, ongoing = item.isOngoing,
            total = if (large) item.totalEpisodeList else context.getString(R.string.total_divider, item.totalEpisode),
            progress = if (large) null else item.watchedEpisode,
            countLabel = if (large) item.episodes else "",
        )
        return context.offlineCell(convertView, parent, large, data)
    }

    fun onSearchQuery(query: String) {
       
        items = if (query.isEmpty()) {
            
            originalItems
        } else {
           
            originalItems.filter { it.title.contains(query, ignoreCase = true) }
        }
        notifyDataSetChanged() 
    }

    fun setItems(items: List<OfflineAnimeModel>) {
        this.items = items
        this.originalItems = items
        notifyDataSetChanged()
    }

    fun notifyNewGrid() {
        style = PrefManager.getVal(PrefName.OfflineView)
        notifyDataSetChanged()
    }
}