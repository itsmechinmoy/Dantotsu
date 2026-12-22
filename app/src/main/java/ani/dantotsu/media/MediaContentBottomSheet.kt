package ani.dantotsu.media

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.activityViewModels
import ani.dantotsu.R
import ani.dantotsu.others.getSerialized
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.InfoRow
import ani.dantotsu.ui.components.ListSheetFrame
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.parser.Parser

class MediaContentBottomSheet : ComposeBottomSheetFragment() {

    private val model: MediaDetailsViewModel by activityViewModels()

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val mode = arguments?.getString(ARG_MODE) ?: MODE_WATCH_ORDER
        val defaultTitle = if (mode == MODE_WATCH_ORDER) getString(R.string.watch_order) else getString(R.string.news)
        val title = arguments?.getString(ARG_TITLE)?.ifEmpty { defaultTitle } ?: defaultTitle
        val media: Media? = arguments?.getSerialized(ARG_MEDIA) ?: model.getMedia().value
        val passedWatchOrder: ArrayList<MediaDetailsViewModel.WatchOrderItem>? = arguments?.getSerialized(ARG_ITEMS)
        val passedNews: ArrayList<MediaDetailsViewModel.NewsItem>? = arguments?.getSerialized(ARG_ITEMS)

        var watchOrder by remember { mutableStateOf<List<MediaDetailsViewModel.WatchOrderItem>?>(passedWatchOrder.takeIf { mode == MODE_WATCH_ORDER && !it.isNullOrEmpty() }) }
        var news by remember { mutableStateOf<List<MediaDetailsViewModel.NewsItem>?>(passedNews.takeIf { mode == MODE_NEWS && !it.isNullOrEmpty() }) }
        var loading by remember { mutableStateOf(watchOrder == null && news == null && media != null) }

        LaunchedEffect(Unit) {
            if (watchOrder != null || news != null || media == null) return@LaunchedEffect
            if (mode == MODE_WATCH_ORDER) watchOrder = loadWatchOrder(media) else news = loadNews(media)
            loading = false
        }

        val empty = !loading && watchOrder == null && news == null
        ListSheetFrame(
            title = title,
            loading = loading,
            emptyText = if (empty) getString(if (mode == MODE_WATCH_ORDER) R.string.no_watch_order_found else R.string.no_news_found) else null,
        ) {
            watchOrder?.let { WatchOrderList(it, media) }
            news?.let { NewsList(it) }
        }
    }

    private suspend fun loadWatchOrder(media: Media) =
        withContext(Dispatchers.IO) { model.getWatchOrder(media) }.takeIf { it.isNotEmpty() }

    private suspend fun loadNews(media: Media): List<MediaDetailsViewModel.NewsItem>? {
        val isAnime = media.anime != null || media.format in listOf("TV", "TV_SHORT", "MOVIE", "SPECIAL", "OVA", "ONA", "MUSIC")
        return withContext(Dispatchers.IO) {
            if (isAnime) model.getAnimeNews(media) else model.getMangaNovelNews(media)
        }.takeIf { it.isNotEmpty() }
    }

    @Composable
    private fun WatchOrderList(items: List<MediaDetailsViewModel.WatchOrderItem>, media: Media?) {
        val context = LocalContext.current
        val state = rememberLazyListState()
        LaunchedEffect(items) {
            val currentIndex = items.indexOfFirst { it.isCurrent }
            if (currentIndex != -1) state.scrollToItem(currentIndex)
        }
        LazyColumn(state = state) {
            items(items.size) { i ->
                WatchOrderCard(items[i], media) { openWatchOrderItem(context, items[i]) }
            }
        }
    }

    private fun openWatchOrderItem(context: android.content.Context, item: MediaDetailsViewModel.WatchOrderItem) {
        if (!item.isCurrent) {
            val anilistId = item.anilistId.toIntOrNull()
            if (anilistId != null && anilistId != 0) {
                context.startActivity(Intent(context, MediaDetailsActivity::class.java).putExtra("mediaId", anilistId))
            } else {
                context.startActivity(
                    Intent(context, SearchActivity::class.java)
                        .putExtra("type", "ANIME").putExtra("query", item.name).putExtra("search", true)
                )
            }
        }
        dismissAllowingStateLoss()
    }

    @Composable
    private fun NewsList(items: List<MediaDetailsViewModel.NewsItem>) {
        val context = LocalContext.current
        val readArticle = getString(R.string.read_article)
        LazyColumn {
            items(items.size) { i ->
                val item = items[i]
                val timeAgo = item.date?.let { formatTimeAgo(it.time) }
                InfoRow(
                    R.drawable.ic_round_notifications_active_24,
                    Parser.unescapeEntities(item.title, false),
                    if (timeAgo != null) "$timeAgo • $readArticle" else readArticle,
                    index = i, count = items.size,
                ) {
                    if (item.url.isNotEmpty()) {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url))) }
                    }
                }
            }
        }
    }

    private fun formatTimeAgo(timeMs: Long): String {
        val diff = System.currentTimeMillis() - timeMs
        val seconds = diff / 1000
        val minutes = seconds / 60
        val hours = minutes / 60
        val days = hours / 24
        return when {
            days > 0 -> "${days}d ago"
            hours > 0 -> "${hours}h ago"
            minutes > 0 -> "${minutes}m ago"
            else -> "Just now"
        }
    }

    @Composable
    private fun WatchOrderCard(item: MediaDetailsViewModel.WatchOrderItem, currentMedia: Media?, onClick: () -> Unit) {
        val primary = MaterialTheme.colorScheme.primary
        Card(
            onClick = onClick,
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (item.isCurrent) primary.copy(alpha = 35f / 255f) else MaterialTheme.colorScheme.surfaceVariant
            ),
            border = BorderStroke(if (item.isCurrent) 2.dp else 0.5.dp, if (item.isCurrent) primary else MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                NetworkImage(
                    if (item.image.isNotEmpty()) item.image else currentMedia?.cover,
                    Modifier.size(width = 60.dp, height = 85.dp).clip(RoundedCornerShape(12.dp)),
                )
                Column(Modifier.weight(1f).padding(start = 12.dp, end = 6.dp)) {
                    Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Badge(item.relationType.ifEmpty { "Entry" }, MaterialTheme.colorScheme.primaryContainer, primary)
                        if (item.isCurrent) {
                            Box(Modifier.padding(start = 6.dp)) {
                                Badge(getString(R.string.current), primary, MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                    }
                    Text(
                        item.name, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                    )
                    val meta = listOf(item.mediaType.ifEmpty { "Anime" }, item.airDate, item.episodes).filter { it.isNotEmpty() }
                    Text(
                        meta.joinToString(" • "), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp), modifier = Modifier.padding(top = 4.dp),
                    )
                }
                Icon(
                    painterResource(R.drawable.ic_round_arrow_forward_ios_24), null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp).size(16.dp),
                )
            }
        }
    }

    @Composable
    private fun Badge(text: String, container: androidx.compose.ui.graphics.Color, content: androidx.compose.ui.graphics.Color) {
        Text(
            text.uppercase(), color = content,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp),
            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(container).padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }

    companion object {
        private const val ARG_TITLE = "arg_title"
        private const val ARG_MODE = "arg_mode"
        private const val ARG_ITEMS = "arg_items"
        private const val ARG_MEDIA = "arg_media"

        const val MODE_WATCH_ORDER = "watch_order"
        const val MODE_NEWS = "news"

        fun newWatchOrderInstance(media: Media): MediaContentBottomSheet {
            return MediaContentBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_MODE, MODE_WATCH_ORDER)
                    putSerializable(ARG_MEDIA, media)
                }
            }
        }

        fun newNewsInstance(media: Media): MediaContentBottomSheet {
            return MediaContentBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_MODE, MODE_NEWS)
                    putSerializable(ARG_MEDIA, media)
                }
            }
        }

        fun newWatchOrderInstance(
            title: String,
            items: List<MediaDetailsViewModel.WatchOrderItem>
        ): MediaContentBottomSheet {
            return MediaContentBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_TITLE, title)
                    putString(ARG_MODE, MODE_WATCH_ORDER)
                    putSerializable(ARG_ITEMS, ArrayList(items))
                }
            }
        }

        fun newNewsInstance(
            title: String,
            items: List<MediaDetailsViewModel.NewsItem>
        ): MediaContentBottomSheet {
            return MediaContentBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_TITLE, title)
                    putString(ARG_MODE, MODE_NEWS)
                    putSerializable(ARG_ITEMS, ArrayList(items))
                }
            }
        }
    }
}
