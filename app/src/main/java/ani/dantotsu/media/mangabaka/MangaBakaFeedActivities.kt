package ani.dantotsu.media.mangabaka

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.DateUtils
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.dantotsu.R
import ani.dantotsu.connections.mangabaka.Change
import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.connections.mangabaka.MangaBakaActivity
import ani.dantotsu.connections.mangabaka.MangaBakaNews
import ani.dantotsu.home.openMedia
import ani.dantotsu.initActivity
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.ScreenTopBar
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import kotlin.math.roundToInt

/** A list that loads page by page; [load] fetches the page after [cursor]. */
open class PagedFeedViewModel<T, C>(private val load: suspend (C?) -> Pair<List<T>, C?>) : ViewModel() {
    data class State<T>(val items: List<T> = emptyList(), val loading: Boolean = false, val done: Boolean = false, val loaded: Boolean = false)

    private val _state = MutableStateFlow(State<T>())
    val state: StateFlow<State<T>> = _state
    private var cursor: C? = null

    fun more() {
        val s = _state.value
        if (s.loading || s.done) return
        _state.value = s.copy(loading = true)
        viewModelScope.launch(Dispatchers.IO) {
            var (items, next) = load(cursor)
            // A page can come back empty with more after it, when every item on it was filtered
            // out (adult titles hidden); a few more pages are tried before the feed shows as done.
            var tries = 0
            while (items.isEmpty() && next != null && tries++ < 5) {
                val more = load(next)
                items = more.first
                next = more.second
            }
            cursor = next
            _state.value = State(_state.value.items + items, loading = false, done = next == null || items.isEmpty(), loaded = true)
        }
    }
}

class NewsViewModel : PagedFeedViewModel<MangaBakaNews, Int>({ page ->
    val p = page ?: 1
    val (items, hasNext) = MangaBaka.feeds.news(p)
    items to (p + 1).takeIf { hasNext }
}) {
    /** One series' news, a single unpaged list; null until loaded. */
    val seriesNews = MutableStateFlow<List<MangaBakaNews>?>(null)
    private var seriesStarted = false

    fun loadSeries(seriesId: Long) {
        if (seriesStarted) return
        seriesStarted = true
        viewModelScope.launch(Dispatchers.IO) { seriesNews.value = MangaBaka.feeds.newsFor(seriesId) }
    }
}

/** MangaBaka's news feed (Anime News Network articles); one series' news when [EXTRA_SERIES] is set. */
class MangaBakaNewsActivity : AppCompatActivity() {
    private val model: NewsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        val seriesId = intent.getLongExtra(EXTRA_SERIES, 0L)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: getString(R.string.news)
        if (seriesId > 0) model.loadSeries(seriesId)
        setContent {
            DantotsuTheme {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    ScreenTopBar(title, onBack = { onBackPressedDispatcher.onBackPressed() })
                    if (seriesId > 0) {
                        val list by model.seriesNews.collectAsState()
                        FeedList(list.orEmpty(), loading = list == null, loaded = list != null, onEnd = {}) { NewsRow(it) }
                    } else {
                        val state by model.state.collectAsState()
                        LaunchedEffect(Unit) { if (!state.loaded) model.more() }
                        FeedList(state.items, state.loading, state.loaded, onEnd = { model.more() }) { NewsRow(it) }
                    }
                }
            }
        }
    }

    @Composable
    private fun NewsRow(n: MangaBakaNews) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { openLinkInBrowser(n.url) }
                .background(MaterialTheme.colorScheme.surfaceVariant).padding(12.dp),
        ) {
            Text(
                n.title, color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
            )
            val meta = listOfNotNull(
                n.type.takeIf { it != "default" }?.replaceFirstChar(Char::titlecase),
                n.author, ago(n.publishedAt),
            ).joinToString(" • ")
            if (meta.isNotEmpty()) Text(meta, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        }
    }

    companion object {
        const val EXTRA_SERIES = "series"
        const val EXTRA_TITLE = "title"

        fun open(context: Context, seriesId: Long? = null, title: String? = null) {
            context.startActivity(
                Intent(context, MangaBakaNewsActivity::class.java)
                    .putExtra(EXTRA_SERIES, seriesId ?: 0L).putExtra(EXTRA_TITLE, title)
            )
        }
    }
}

/** Pages one user's activity; the username comes from the screen's intent (null: your own). */
class ActivityFeedViewModel(saved: androidx.lifecycle.SavedStateHandle) : PagedFeedViewModel<MangaBakaActivity, String>({ cursor ->
    val page = MangaBaka.feeds.activity(saved.get<String>(MangaBakaActivityFeedActivity.EXTRA_USERNAME), cursor)
    page.items to page.cursor
})

/** Reading activity on MangaBaka: the signed-in user's own, or another user's public activity. */
class MangaBakaActivityFeedActivity : AppCompatActivity() {
    private val model: ActivityFeedViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        setContent {
            DantotsuTheme {
                val state by model.state.collectAsState()
                LaunchedEffect(Unit) { if (!state.loaded) model.more() }
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    ScreenTopBar(intent.getStringExtra(EXTRA_TITLE) ?: getString(R.string.activity), onBack = { onBackPressedDispatcher.onBackPressed() })
                    FeedList(state.items, state.loading, state.loaded, onEnd = { model.more() }) { ActivityRow(it) }
                }
            }
        }
    }

    @Composable
    private fun ActivityRow(a: MangaBakaActivity) {
        when (a) {
            is MangaBakaActivity.Bulk -> Text(
                getString(
                    when (a.action) {
                        "added" -> R.string.activity_bulk_added
                        "removed" -> R.string.activity_bulk_removed
                        else -> R.string.activity_bulk_updated
                    },
                    a.seriesCount,
                ) + (ago(a.endedAt)?.let { " • $it" } ?: ""),
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant).padding(12.dp),
            )
            is MangaBakaActivity.Series -> Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { openMedia(this, a.media) }
                    .background(MaterialTheme.colorScheme.surfaceVariant).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(48.dp).height(68.dp).clip(RoundedCornerShape(8.dp))) { NetworkImage(a.media.cover, Modifier.fillMaxSize()) }
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(
                        a.media.userPreferredName, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                    )
                    describe(a).forEach { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp) }
                    val meta = listOfNotNull(ago(a.endedAt), getString(R.string.list_private).takeIf { a.isPrivate }).joinToString(" • ")
                    if (meta.isNotEmpty()) Text(meta, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                }
            }
        }
    }

    /** One line per thing that changed in the session. */
    private fun describe(a: MangaBakaActivity.Series): List<String> = listOfNotNull(
        a.state?.let { s ->
            when {
                s.from == null -> getString(R.string.activity_added_as, stateName(s.to))
                s.to == null -> getString(R.string.activity_removed)
                else -> "${stateName(s.from)} → ${stateName(s.to)}"
            }
        },
        a.chapter?.let { range(getString(R.string.activity_chapters), it) },
        a.volume?.let { range(getString(R.string.volumes), it) },
        a.rating?.let { r ->
            r.to?.let { getString(R.string.activity_rated, number(it / 10.0)) } ?: getString(R.string.activity_rating_removed)
        },
    )

    private fun range(label: String, c: Change<Double>): String =
        if (c.from == null || c.from == 0.0) "$label ${number(c.to ?: 0.0)}" else "$label ${number(c.from)} → ${number(c.to ?: 0.0)}"

    private fun number(v: Double) = if (v % 1.0 == 0.0) v.roundToInt().toString() else String.format(java.util.Locale.getDefault(), "%.1f", v)

    private fun stateName(state: String?) = when (state) {
        "plan_to_read" -> getString(R.string.planning)
        "considering" -> getString(R.string.considering)
        "rereading" -> getString(R.string.rereading)
        null -> ""
        else -> state.replaceFirstChar(Char::titlecase)
    }

    companion object {
        const val EXTRA_USERNAME = "username"
        const val EXTRA_TITLE = "title"

        /** [username] null opens the signed-in user's own activity. */
        fun open(context: Context, username: String? = null, title: String? = null) {
            context.startActivity(
                Intent(context, MangaBakaActivityFeedActivity::class.java)
                    .putExtra(EXTRA_USERNAME, username).putExtra(EXTRA_TITLE, title)
            )
        }
    }
}

/** A list that asks for more when its end comes into view. */
@Composable
private fun <T> FeedList(items: List<T>, loading: Boolean, loaded: Boolean, onEnd: () -> Unit, row: @Composable (T) -> Unit) {
    Box(Modifier.fillMaxSize()) {
        if (loaded && items.isEmpty() && !loading) {
            Text(
                androidx.compose.ui.res.stringResource(R.string.nothing_here), color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center).padding(32.dp),
            )
        }
        LazyColumn(
            Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(items) { row(it) }
            item {
                LaunchedEffect(items.size) { if (items.isNotEmpty()) onEnd() }
                if (loading) Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
        }
    }
}

/** "3 hours ago" for an ISO date-time, or null. */
private fun ago(iso: String?): String? {
    val ms = iso?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: return null
    return DateUtils.getRelativeTimeSpanString(ms, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
}
