package ani.dantotsu.media.comick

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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.text.HtmlCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import ani.dantotsu.R
import ani.dantotsu.connections.comick.Comick
import ani.dantotsu.connections.comick.ComickChapterUpdate
import ani.dantotsu.connections.comick.ComickEpisodeActivity
import ani.dantotsu.connections.comick.ComickGenre
import ani.dantotsu.connections.comick.ComickPerson
import ani.dantotsu.connections.comick.ComickQueries
import ani.dantotsu.home.openMedia
import ani.dantotsu.initActivity
import ani.dantotsu.media.SearchActivity
import ani.dantotsu.media.mangabaka.PagedFeedViewModel
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.ScreenTopBar
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opens a title Comick gave by slug only, fetching its hid first. */
private fun AppCompatActivity.openBySlug(slug: String, mediaType: String) {
    lifecycleScope.launch {
        val media = withContext(Dispatchers.IO) { Comick.query.titleBySlug(slug, mediaType) }
        if (media != null) openMedia(this@openBySlug, media) else snackString(getString(R.string.comick_open_failed))
    }
}

private fun ago(ms: Long?): String? =
    ms?.let { DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString() }

@Composable
private fun Loading() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }

@Composable
private fun Message(text: String) = Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A cover, a bold title and up to two lines under it. */
@Composable
private fun TitleRow(cover: String?, title: String, lines: List<String>, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)
            .background(MaterialTheme.colorScheme.surfaceVariant).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(48.dp).height(68.dp).clip(RoundedCornerShape(8.dp))) { NetworkImage(cover, Modifier.fillMaxSize()) }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(
                title, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
            )
            lines.filter { it.isNotBlank() }.forEach { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, maxLines = 2) }
        }
    }
}

// ---- Author / artist ----

class ComickPersonViewModel : ViewModel() {
    val person = MutableStateFlow<ComickPerson?>(null)
    val failed = MutableStateFlow(false)
    private var started = false

    fun load(slug: String) {
        if (started) return
        started = true
        viewModelScope.launch(Dispatchers.IO) {
            val p = Comick.query.person(slug)
            person.value = p
            failed.value = p == null
        }
    }
}

/** A Comick author or artist: picture, other names, biography and every work, most followed first. */
class ComickPersonActivity : AppCompatActivity() {
    private val model: ComickPersonViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        val slug = intent.getStringExtra(EXTRA_SLUG) ?: return finish()
        model.load(slug)
        setContent {
            DantotsuTheme {
                val person by model.person.collectAsState()
                val failed by model.failed.collectAsState()
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    ScreenTopBar(person?.name ?: intent.getStringExtra(EXTRA_NAME) ?: "", onBack = { onBackPressedDispatcher.onBackPressed() })
                    val p = person
                    when {
                        p != null -> Body(p)
                        failed -> Message(getString(R.string.comick_open_failed))
                        else -> Loading()
                    }
                }
            }
        }
    }

    @Composable
    private fun Body(p: ComickPerson) {
        LazyColumn(
            Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (p.image != null) Box(Modifier.size(72.dp).clip(CircleShape)) { NetworkImage(p.image, Modifier.fillMaxSize()) }
                    Column(Modifier.padding(start = if (p.image != null) 16.dp else 0.dp).weight(1f)) {
                        Text(
                            p.name, color = MaterialTheme.colorScheme.primary,
                            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp),
                        )
                        if (p.alternateNames.isNotEmpty()) {
                            Text(p.alternateNames.joinToString(", "), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                        }
                        Text(
                            getString(R.string.view_on_site, "Comick"), color = MaterialTheme.colorScheme.primary, fontSize = 13.sp,
                            modifier = Modifier.clickable { openLinkInBrowser("https://comick.dev/people/${p.slug}") }.padding(vertical = 4.dp),
                        )
                    }
                }
            }
            p.biographyHtml?.let { html ->
                item {
                    Text(
                        HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim(),
                        color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp,
                    )
                }
            }
            item {
                Text(
                    getString(R.string.works), color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 8.dp),
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                )
            }
            items(p.works, key = { it.slug }) { w ->
                TitleRow(w.cover, w.title, listOfNotNull(listOfNotNull(w.role, w.year?.toString()).joinToString(" • "))) {
                    openBySlug(w.slug, ComickQueries.MANGA)
                }
            }
        }
    }

    companion object {
        const val EXTRA_SLUG = "slug"
        const val EXTRA_NAME = "name"

        fun open(context: Context, slug: String, name: String?) {
            context.startActivity(Intent(context, ComickPersonActivity::class.java).putExtra(EXTRA_SLUG, slug).putExtra(EXTRA_NAME, name))
        }
    }
}

// ---- Genres and categories ----

class ComickBrowseViewModel : ViewModel() {
    val genres = MutableStateFlow<List<ComickGenre>?>(null)
    val categories = MutableStateFlow<List<ComickGenre>?>(null)
    private var started = false

    fun load() {
        if (started) return
        started = true
        viewModelScope.launch(Dispatchers.IO) { genres.value = Comick.query.genres() }
        viewModelScope.launch(Dispatchers.IO) { categories.value = Comick.query.categories() }
    }
}

/** Comick's genres (by group) and most used categories; each opens a search filtered on it. */
class ComickBrowseActivity : AppCompatActivity() {
    private val model: ComickBrowseViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        val type = intent.getStringExtra(EXTRA_TYPE) ?: "MANGA"
        model.load()
        setContent {
            DantotsuTheme {
                var tab by rememberSaveable { mutableIntStateOf(0) }
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    ScreenTopBar(getString(R.string.genres), onBack = { onBackPressedDispatcher.onBackPressed() })
                    TabRow(tab) {
                        Tab(tab == 0, { tab = 0 }, text = { Text(getString(R.string.genres)) })
                        Tab(tab == 1, { tab = 1 }, text = { Text(getString(R.string.categories)) })
                    }
                    val genres by model.genres.collectAsState()
                    val categories by model.categories.collectAsState()
                    val list = if (tab == 0) genres else categories
                    when {
                        list == null -> Loading()
                        list.isEmpty() -> Message(getString(R.string.nothing_here))
                        else -> Chips(list, isGenre = tab == 0, type = type)
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Chips(list: List<ComickGenre>, isGenre: Boolean, type: String) {
        LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(), contentPadding = PaddingValues(16.dp)) {
            list.groupBy { it.group }.forEach { (group, items) ->
                if (isGenre) item(key = "h:$group") {
                    Text(
                        group, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                    )
                }
                item(key = "c:$group") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items.sortedBy { it.name.lowercase() }.forEach { g ->
                            FilterChip(false, {
                                // The search screen maps the name back to the Comick slug.
                                startActivity(
                                    Intent(this@ComickBrowseActivity, SearchActivity::class.java)
                                        .putExtra("type", type)
                                        .putExtra(if (isGenre) "genre" else "tag", g.name)
                                        .putExtra("search", true)
                                )
                            }, label = { Text("${g.name} (${g.count})") })
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_TYPE = "type"

        /** [type] is "MANGA" or "ANIME", the search the chips open. */
        fun open(context: Context, type: String) {
            context.startActivity(Intent(context, ComickBrowseActivity::class.java).putExtra(EXTRA_TYPE, type))
        }
    }
}

// ---- Latest chapters ----

class ComickChaptersViewModel : PagedFeedViewModel<ComickChapterUpdate, Int>({ page ->
    val p = page ?: 1
    // English plus the device language, so the feed is not every translation of every chapter.
    val langs = listOf("en", java.util.Locale.getDefault().language).distinct()
    val (items, more) = Comick.query.latestChapters(p, langs)
    items to (p + 1).takeIf { more }
})

/** Newest chapter uploads on Comick, newest first. */
class ComickChaptersActivity : AppCompatActivity() {
    private val model: ComickChaptersViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        setContent {
            DantotsuTheme {
                val state by model.state.collectAsState()
                LaunchedEffect(Unit) { if (!state.loaded) model.more() }
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    ScreenTopBar(getString(R.string.latest_chapters), onBack = { onBackPressedDispatcher.onBackPressed() })
                    when {
                        !state.loaded -> Loading()
                        state.items.isEmpty() -> Message(getString(R.string.nothing_here))
                        else -> LazyColumn(
                            Modifier.fillMaxSize().navigationBarsPadding(),
                            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(state.items) { u -> ChapterRow(u) }
                            item {
                                LaunchedEffect(state.items.size) { model.more() }
                                if (state.loading) Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ChapterRow(u: ComickChapterUpdate) {
        val chapter = listOfNotNull(
            u.volume?.let { getString(R.string.volume_short, it) },
            u.chapter?.let { getString(R.string.chapter_short, it) },
            u.title?.takeIf { it.isNotBlank() },
        ).joinToString(" ")
        val meta = listOfNotNull(u.group, u.lang?.uppercase(), ago(u.at)).joinToString(" • ")
        TitleRow(u.media.cover, u.media.userPreferredName, listOf(chapter, meta)) { openMedia(this, u.media) }
    }

    companion object {
        fun open(context: Context) = context.startActivity(Intent(context, ComickChaptersActivity::class.java))
    }
}

// ---- Anime episode activity ----

class ComickEpisodesViewModel : ViewModel() {
    val feed = MutableStateFlow<Pair<List<ComickEpisodeActivity>, List<ComickEpisodeActivity>>?>(null)
    private var started = false

    fun load() {
        if (started) return
        started = true
        viewModelScope.launch(Dispatchers.IO) { feed.value = Comick.query.episodeActivity() }
    }
}

/** Anime episodes recently added to Comick, and recently rated by its users. */
class ComickEpisodesActivity : AppCompatActivity() {
    private val model: ComickEpisodesViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        model.load()
        setContent {
            DantotsuTheme {
                var tab by rememberSaveable { mutableIntStateOf(0) }
                val feed by model.feed.collectAsState()
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    ScreenTopBar(getString(R.string.episode_activity), onBack = { onBackPressedDispatcher.onBackPressed() })
                    TabRow(tab) {
                        Tab(tab == 0, { tab = 0 }, text = { Text(getString(R.string.recently_added)) })
                        Tab(tab == 1, { tab = 1 }, text = { Text(getString(R.string.recently_rated)) })
                    }
                    val f = feed
                    val list = if (tab == 0) f?.first else f?.second
                    when {
                        list == null -> Loading()
                        list.isEmpty() -> Message(getString(R.string.nothing_here))
                        else -> LazyColumn(
                            Modifier.fillMaxSize().navigationBarsPadding(),
                            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(list) { e ->
                                val episode = listOfNotNull(
                                    e.episode?.let { getString(R.string.episode_short, it) },
                                    e.episodeTitle?.takeIf { it.isNotBlank() && it != e.episode },
                                ).joinToString(" • ")
                                val meta = listOfNotNull(
                                    e.rating?.let { r -> e.user?.let { getString(R.string.rated_by, r, it) } ?: "$r/10" },
                                    ago(e.at),
                                ).joinToString(" • ")
                                TitleRow(e.cover, e.showTitle, listOf(episode, meta)) { openBySlug(e.slug, ComickQueries.ANIME) }
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        fun open(context: Context) = context.startActivity(Intent(context, ComickEpisodesActivity::class.java))
    }
}
