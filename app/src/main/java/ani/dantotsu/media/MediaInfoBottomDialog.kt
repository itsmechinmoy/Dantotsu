package ani.dantotsu.media

import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.unit.dp
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import ani.dantotsu.R
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.MediaInfoCard
import ani.dantotsu.ui.components.ListSheetFrame
import java.text.SimpleDateFormat
import java.util.Locale

class MediaInfoBottomDialog : ComposeBottomSheetFragment() {

    private var dialogTitle: String = ""
    private var watchOrders: ArrayList<MediaDetailsViewModel.WatchOrderItem>? = null
    private var newsItems: ArrayList<MediaDetailsViewModel.NewsItem>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {
            dialogTitle = it.getString(ARG_TITLE, "")
            @Suppress("DEPRECATION")
            watchOrders = it.getSerializable(ARG_WATCH_ORDER) as? ArrayList<MediaDetailsViewModel.WatchOrderItem>
            @Suppress("DEPRECATION")
            newsItems = it.getSerializable(ARG_NEWS) as? ArrayList<MediaDetailsViewModel.NewsItem>
        }
    }

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val dateFormat = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
        ListSheetFrame(title = dialogTitle) {
            LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 16.dp)) {
                watchOrders?.let { list ->
                    itemsIndexed(list) { i, item ->
                        MediaInfoCard(R.drawable.ic_round_movie_filter_24, item.name, item.relationType.ifBlank { "Anime" }, i, list.size) {
                            val anilistId = item.anilistId.toIntOrNull()
                            if (anilistId != null && anilistId > 0) {
                                context.startActivity(
                                    Intent(context, MediaDetailsActivity::class.java).putExtra("mediaId", anilistId)
                                )
                                dismiss()
                            }
                        }
                    }
                } ?: newsItems?.let { list ->
                    itemsIndexed(list) { i, item ->
                        val dateStr = item.date?.let { dateFormat.format(it) } ?: ""
                        val read = context.getString(R.string.read_article)
                        MediaInfoCard(
                            R.drawable.ic_round_menu_book_24, item.title,
                            if (dateStr.isNotEmpty()) "$dateStr • $read" else read,
                            i, list.size,
                        ) {
                            if (item.url.isNotBlank()) {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url))) }
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        private const val ARG_TITLE = "arg_title"
        private const val ARG_WATCH_ORDER = "arg_watch_order"
        private const val ARG_NEWS = "arg_news"

        fun newWatchOrderInstance(
            title: String,
            items: List<MediaDetailsViewModel.WatchOrderItem>
        ): MediaInfoBottomDialog {
            return MediaInfoBottomDialog().apply {
                arguments = Bundle().apply {
                    putString(ARG_TITLE, title)
                    putSerializable(ARG_WATCH_ORDER, ArrayList(items))
                }
            }
        }

        fun newNewsInstance(
            title: String,
            items: List<MediaDetailsViewModel.NewsItem>
        ): MediaInfoBottomDialog {
            return MediaInfoBottomDialog().apply {
                arguments = Bundle().apply {
                    putString(ARG_TITLE, title)
                    putSerializable(ARG_NEWS, ArrayList(items))
                }
            }
        }
    }
}
