package ani.dantotsu.extensions.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.extensions.ExtensionLibraryStore
import ani.dantotsu.connections.extensions.LibraryDisplayMode
import ani.dantotsu.connections.extensions.LibraryEntry
import ani.dantotsu.media.manga.contentRatingRank
import ani.dantotsu.media.manga.contentRatingShortBadge
import ani.dantotsu.parsers.novel.LnReaderInstalledPlugin
import ani.dantotsu.parsers.novel.LnReaderNovelParser
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.uniqueKeys
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import eu.kanade.tachiyomi.AppInfo
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilter
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.ResolvableSource
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.UriType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import eu.kanade.tachiyomi.source.online.ResolvableSource as LegacyResolvableSource

/** Full Mihon / Animiru-style source catalog screen (Popular / Latest / Search + Filter sheet + pagination). */
class SourceCatalogActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        val sourceId = intent.getLongExtra(EXTRA_SOURCE_ID, 0L)
        val isAnime = intent.getBooleanExtra(EXTRA_IS_ANIME, false)
        val isNovel = intent.getBooleanExtra(EXTRA_IS_NOVEL, false)
        val novelPluginId = intent.getStringExtra(EXTRA_NOVEL_PLUGIN_ID)
        val startLatest = intent.getBooleanExtra(EXTRA_START_LATEST, false)

        val novelPlugin = if (isNovel && !novelPluginId.isNullOrBlank()) {
            Injekt.get<NovelExtensionManager>().lnReaderManager.installedPluginsFlow.value
                .firstOrNull { it.id == novelPluginId }
        } else null

        val mangaSource = when {
            isNovel && novelPlugin == null ->
                Injekt.get<NovelExtensionManager>().tsundokuManager.sourcesFlow.value
                    .filterIsInstance<CatalogueSource>()
                    .firstOrNull { it.id == sourceId }
            !isAnime && !isNovel ->
                Injekt.get<MangaExtensionManager>().installedExtensionsFlow.value
                    .asSequence()
                    .flatMap { it.sources.asSequence() }
                    .filterIsInstance<CatalogueSource>()
                    .firstOrNull { it.id == sourceId }
            else -> null
        }

        val animeSource = if (isAnime) {
            Injekt.get<AnimeExtensionManager>().installedExtensionsFlow.value
                .asSequence()
                .flatMap { it.sources.asSequence() }
                .filterIsInstance<AnimeCatalogueSource>()
                .firstOrNull { it.id == sourceId }
        } else null

        if (mangaSource == null && animeSource == null && novelPlugin == null) {
            finish()
            return
        }

        setContent {
            DantotsuTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    SourceCatalogScreen(
                        mangaSource = mangaSource,
                        animeSource = animeSource,
                        novelPlugin = novelPlugin,
                        isNovel = isNovel,
                        startLatest = startLatest,
                        onBack = { finish() },
                    )
                }
            }
        }
    }

    companion object {
        private const val EXTRA_SOURCE_ID = "source_id"
        private const val EXTRA_IS_ANIME = "is_anime"
        private const val EXTRA_IS_NOVEL = "is_novel"
        private const val EXTRA_NOVEL_PLUGIN_ID = "novel_plugin_id"
        private const val EXTRA_START_LATEST = "start_latest"

        fun launch(
            context: Context,
            sourceId: Long,
            isAnime: Boolean,
            startLatest: Boolean = false,
            isNovel: Boolean = false,
            novelPluginId: String? = null,
        ) {
            val intent = Intent(context, SourceCatalogActivity::class.java)
                .putExtra(EXTRA_SOURCE_ID, sourceId)
                .putExtra(EXTRA_IS_ANIME, isAnime)
                .putExtra(EXTRA_IS_NOVEL, isNovel)
                .putExtra(EXTRA_START_LATEST, startLatest)
            if (!novelPluginId.isNullOrBlank()) intent.putExtra(EXTRA_NOVEL_PLUGIN_ID, novelPluginId)
            context.startActivity(intent)
        }
    }
}

private data class SourceCatalogMeta(
    val id: Long,
    val name: String,
    val lang: String,
    val supportsLatest: Boolean,
)

private fun resolveCatalogMeta(
    mangaSource: CatalogueSource?,
    animeSource: AnimeCatalogueSource?,
    novelPlugin: LnReaderInstalledPlugin?,
): SourceCatalogMeta = when {
    mangaSource != null -> SourceCatalogMeta(mangaSource.id, mangaSource.name, mangaSource.lang, mangaSource.supportsLatest)
    animeSource != null -> SourceCatalogMeta(animeSource.id, animeSource.name, animeSource.lang, animeSource.supportsLatest)
    novelPlugin != null -> SourceCatalogMeta(
        novelPlugin.id.hashCode().toLong(),
        novelPlugin.name,
        novelPlugin.lang,
        false,
    )
    else -> SourceCatalogMeta(0L, "", "", false)
}

private fun nextCatalogDisplayMode(current: LibraryDisplayMode): LibraryDisplayMode = when (current) {
    LibraryDisplayMode.CompactGrid -> LibraryDisplayMode.ComfortableGrid
    LibraryDisplayMode.ComfortableGrid -> LibraryDisplayMode.List
    else -> LibraryDisplayMode.CompactGrid
}

@Composable
private fun SourceCatalogScreen(
    mangaSource: CatalogueSource?,
    animeSource: AnimeCatalogueSource?,
    novelPlugin: LnReaderInstalledPlugin?,
    isNovel: Boolean,
    startLatest: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snapshot by ExtensionLibraryStore.state.collectAsState()
    val inLibIds = remember(snapshot.entries) { snapshot.entries.mapTo(HashSet()) { it.id } }
    val meta = remember(mangaSource, animeSource, novelPlugin) { resolveCatalogMeta(mangaSource, animeSource, novelPlugin) }

    var modeTab by rememberSaveable { mutableIntStateOf(if (startLatest && meta.supportsLatest) 1 else 0) }
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showFilterDialog by remember { mutableStateOf(false) }
    var showBrowsePrefs by remember { mutableStateOf(false) }
    var displayMode by rememberSaveable { mutableStateOf(LibraryDisplayMode.CompactGrid) }
    var maxRating by remember { mutableIntStateOf(PrefManager.getVal(PrefName.ExtMaxContentRating)) }
    var showRatingBadge by remember { mutableStateOf<Boolean>(PrefManager.getVal(PrefName.ExtShowContentRatingBadge)) }
    var hideInLibrary by remember { mutableStateOf<Boolean>(PrefManager.getVal(PrefName.ExtHideInLibrary)) }
    var deeplinkChapters by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var mangaFilters by remember { mutableStateOf(mangaSource?.getFilterList() ?: FilterList()) }
    var animeFilters by remember { mutableStateOf(animeSource?.getFilterList() ?: AnimeFilterList()) }

    var items by remember { mutableStateOf<List<LibraryEntry>>(emptyList()) }
    var page by remember { mutableIntStateOf(1) }
    var hasNextPage by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }

    fun loadPage(targetPage: Int, reset: Boolean) {
        scope.launch {
            loading = true
            val result = withContext(Dispatchers.IO) {
                fetchCatalogEntries(
                    mangaSource = mangaSource,
                    animeSource = animeSource,
                    novelPlugin = novelPlugin,
                    isNovel = isNovel,
                    sourceId = meta.id,
                    sourceName = meta.name,
                    sourceLang = meta.lang,
                    modeTab = modeTab,
                    targetPage = targetPage,
                    query = searchQuery.trim(),
                    mangaFilters = mangaFilters,
                    animeFilters = animeFilters,
                )
            }
            deeplinkChapters = if (reset) result.deeplinks else deeplinkChapters + result.deeplinks
            items = if (reset) result.entries else (items + result.entries).distinctBy { it.id }
            page = targetPage
            hasNextPage = result.hasMore
            loading = false
        }
    }

    val visibleItems = remember(items, inLibIds, hideInLibrary, maxRating) {
        filterCatalogEntries(items, inLibIds, hideInLibrary, maxRating)
    }

    val gridState = rememberLazyGridState()
    CatalogPaginationEffect(
        modeTab = modeTab,
        searchQuery = searchQuery,
        hasFilters = mangaFilters.isNotEmpty() || animeFilters.isNotEmpty(),
        hasNextPage = hasNextPage,
        loading = loading,
        itemCount = items.size,
        page = page,
        gridState = gridState,
        onLoadPage = ::loadPage,
    )

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        SourceCatalogTopBar(
            sourceName = meta.name,
            hasFilters = mangaFilters.isNotEmpty() || animeFilters.isNotEmpty(),
            searchVisible = searchVisible,
            searchQuery = searchQuery,
            onBack = onBack,
            onToggleSearch = { searchVisible = !searchVisible },
            onSearchQueryChange = { searchQuery = it },
            onSubmitSearch = { modeTab = 2; loadPage(1, reset = true) },
            onOpenFilters = { showFilterDialog = true },
            onCycleDisplayMode = { displayMode = nextCatalogDisplayMode(displayMode) },
            onOpenBrowsePrefs = { showBrowsePrefs = true },
        )

        CatalogModeTabs(modeTab = modeTab, supportsLatest = meta.supportsLatest, onSelect = { modeTab = it })

        if (loading && items.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())

        SourceCatalogResults(
            loading = loading,
            visibleItems = visibleItems,
            displayMode = displayMode,
            gridState = gridState,
            inLibIds = inLibIds,
            showRatingBadge = showRatingBadge,
            deeplinkChapters = deeplinkChapters,
            onOpenEntry = { entry -> openExtensionMediaDetails(context, entry, deeplinkChapters[entry.id]) },
            onToggleLibrary = { entry -> scope.launch { toggleEntryLibrary(context, entry) } },
            modifier = Modifier.weight(1f),
        )
        if (loading && items.isNotEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
    }

    SourceCatalogDialogs(
        showBrowsePrefs = showBrowsePrefs,
        showFilterDialog = showFilterDialog,
        maxRating = maxRating,
        showRatingBadge = showRatingBadge,
        hideInLibrary = hideInLibrary,
        mangaSource = mangaSource,
        animeSource = animeSource,
        mangaFilters = mangaFilters,
        animeFilters = animeFilters,
        onUpdateMaxRating = { v -> maxRating = v; PrefManager.setVal(PrefName.ExtMaxContentRating, v) },
        onToggleRatingBadge = { v -> showRatingBadge = v; PrefManager.setVal(PrefName.ExtShowContentRatingBadge, v) },
        onToggleHideInLibrary = { v -> hideInLibrary = v; PrefManager.setVal(PrefName.ExtHideInLibrary, v) },
        onDismissBrowsePrefs = { showBrowsePrefs = false },
        onResetFilters = {
            mangaSource?.let { mangaFilters = it.getFilterList() }
            animeSource?.let { animeFilters = it.getFilterList() }
        },
        onApplyFilters = { showFilterDialog = false; modeTab = 2; loadPage(1, reset = true) },
        onDismissFilter = { showFilterDialog = false },
    )
}

@Composable
private fun CatalogModeTabs(modeTab: Int, supportsLatest: Boolean, onSelect: (Int) -> Unit) {
    val tabModes = if (supportsLatest) listOf(0, 1, 2) else listOf(0, 2)
    val selectedIdx = tabModes.indexOf(modeTab).coerceAtLeast(0)
    PrimaryTabRow(selectedTabIndex = selectedIdx) {
        Tab(modeTab == 0, { onSelect(0) }, text = { Text(stringResource(R.string.ext_popular), fontFamily = PoppinsFamily) })
        if (supportsLatest) {
            Tab(modeTab == 1, { onSelect(1) }, text = { Text(stringResource(R.string.ext_latest), fontFamily = PoppinsFamily) })
        }
        Tab(modeTab == 2, { onSelect(2) }, text = { Text(stringResource(R.string.search), fontFamily = PoppinsFamily) })
    }
}

@Composable
private fun CatalogPaginationEffect(
    modeTab: Int,
    searchQuery: String,
    hasFilters: Boolean,
    hasNextPage: Boolean,
    loading: Boolean,
    itemCount: Int,
    page: Int,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    onLoadPage: (Int, Boolean) -> Unit,
) {
    LaunchedEffect(modeTab) {
        if (modeTab != 2 || searchQuery.isNotBlank() || hasFilters) {
            onLoadPage(1, true)
        }
    }
    val shouldLoadMore by remember {
        derivedStateOf {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            hasNextPage && !loading && itemCount > 0 && last >= itemCount - 6
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadPage(page + 1, false)
    }
}

private data class CatalogFetchResult(
    val entries: List<LibraryEntry> = emptyList(),
    val hasMore: Boolean = false,
    val deeplinks: Map<String, String> = emptyMap(),
)

private suspend fun fetchCatalogEntries(
    mangaSource: CatalogueSource?,
    animeSource: AnimeCatalogueSource?,
    novelPlugin: LnReaderInstalledPlugin?,
    isNovel: Boolean,
    sourceId: Long,
    sourceName: String,
    sourceLang: String,
    modeTab: Int,
    targetPage: Int,
    query: String,
    mangaFilters: FilterList,
    animeFilters: AnimeFilterList,
): CatalogFetchResult = runCatching {
    if (novelPlugin != null) {
        val list = LnReaderNovelParser(novelPlugin).search(if (modeTab == 2) query else "")
        CatalogFetchResult(
            entries = list.map { resp ->
                ExtensionLibraryStore.fromNovel(
                    sourceId = sourceId,
                    sourceName = sourceName,
                    sourceLang = sourceLang,
                    pluginId = novelPlugin.id,
                    title = resp.name,
                    url = resp.link,
                    coverUrl = resp.coverUrl.url,
                )
            },
            hasMore = false,
        )
    } else if (mangaSource != null) {
        val isUrl = modeTab == 2 && (query.startsWith("http://") || query.startsWith("https://"))
        if (isUrl) return@runCatching resolveCatalogUrl(mangaSource, sourceId, sourceName, sourceLang, query, isNovel)
        val mp = when (modeTab) {
            1 -> mangaSource.getLatestUpdates(targetPage)
            2 -> mangaSource.getSearchManga(targetPage, query, mangaFilters)
            else -> mangaSource.getPopularManga(targetPage)
        }
        CatalogFetchResult(
            entries = mp.mangas.map { m ->
                if (isNovel) {
                    ExtensionLibraryStore.fromNovel(
                        sourceId = sourceId,
                        sourceName = sourceName,
                        sourceLang = sourceLang,
                        pluginId = null,
                        title = m.title,
                        url = m.url,
                        coverUrl = m.thumbnail_url.orEmpty(),
                        sManga = m,
                    )
                } else {
                    ExtensionLibraryStore.fromSManga(sourceId, sourceName, sourceLang, m)
                }
            },
            hasMore = mp.hasNextPage,
        )
    } else if (animeSource != null) {
        val ap = when (modeTab) {
            1 -> animeSource.getLatestUpdates(targetPage)
            2 -> animeSource.getSearchAnime(targetPage, query, animeFilters)
            else -> animeSource.getPopularAnime(targetPage)
        }
        CatalogFetchResult(
            entries = ap.animes.map { ExtensionLibraryStore.fromSAnime(sourceId, sourceName, sourceLang, it) },
            hasMore = ap.hasNextPage,
        )
    } else {
        CatalogFetchResult()
    }
}.getOrDefault(CatalogFetchResult())

private suspend fun resolveCatalogUrl(
    mangaSource: CatalogueSource,
    sourceId: Long,
    sourceName: String,
    sourceLang: String,
    url: String,
    isNovel: Boolean = false,
): CatalogFetchResult {
    var chapterUrl: String? = null
    val resolved = when {
        mangaSource is ResolvableSource && mangaSource.isResolvable(url) -> {
            (mangaSource.resolve(url) as? ResolvableSource.Resource.Manga)?.also {
                chapterUrl = it.chapter?.url
            }?.manga
        }
        mangaSource is LegacyResolvableSource && mangaSource.getUriType(url) == UriType.Manga ->
            mangaSource.getManga(url)
        mangaSource is LegacyResolvableSource && mangaSource.getUriType(url) == UriType.Chapter ->
            mangaSource.getChapter(url)?.let { ch ->
                chapterUrl = ch.url
                SManga.create().apply {
                    this.url = ch.url
                    title = ch.name
                    thumbnail_url = ch.thumbnail?.url
                }
            }
        else -> null
    } ?: return CatalogFetchResult()
    val entry = if (isNovel) {
        ExtensionLibraryStore.fromNovel(
            sourceId = sourceId,
            sourceName = sourceName,
            sourceLang = sourceLang,
            pluginId = null,
            title = resolved.title,
            url = resolved.url,
            coverUrl = resolved.thumbnail_url.orEmpty(),
            sManga = resolved,
        )
    } else {
        ExtensionLibraryStore.fromSManga(sourceId, sourceName, sourceLang, resolved)
    }
    val links = if (!chapterUrl.isNullOrBlank()) mapOf(entry.id to chapterUrl!!) else emptyMap()
    return CatalogFetchResult(listOf(entry), false, links)
}

private fun filterCatalogEntries(
    items: List<LibraryEntry>,
    inLibIds: Set<String>,
    hideInLibrary: Boolean,
    maxRating: Int,
): List<LibraryEntry> {
    val effectiveMax = minOf(maxRating, contentRatingRank(AppInfo.getMaxContentRating()))
    return items.filter { entry ->
        if (hideInLibrary && entry.id in inLibIds) return@filter false
        val rating = entry.contentRating?.let { name -> SManga.ContentRating.entries.firstOrNull { it.name == name } }
        contentRatingRank(rating) <= effectiveMax
    }
}

@Composable
private fun SourceCatalogTopBar(
    sourceName: String,
    hasFilters: Boolean,
    searchVisible: Boolean,
    searchQuery: String,
    onBack: () -> Unit,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onOpenFilters: () -> Unit,
    onCycleDisplayMode: () -> Unit,
    onOpenBrowsePrefs: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.ic_round_arrow_back_ios_new_24), contentDescription = null)
        }
        Text(
            text = sourceName,
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onToggleSearch) {
            Icon(painterResource(R.drawable.ic_round_search_24), contentDescription = stringResource(R.string.search))
        }
        if (hasFilters) {
            IconButton(onClick = onOpenFilters) {
                Icon(painterResource(R.drawable.ic_round_filter_list_24), contentDescription = stringResource(R.string.filter))
            }
        }
        IconButton(onClick = onCycleDisplayMode) {
            Icon(painterResource(R.drawable.ic_round_grid_view_24), contentDescription = stringResource(R.string.ext_display_mode))
        }
        IconButton(onClick = onOpenBrowsePrefs) {
            Icon(painterResource(R.drawable.ic_round_settings_24), contentDescription = stringResource(R.string.ext_browse_settings))
        }
    }
    if (searchVisible) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text(stringResource(R.string.search), fontFamily = PoppinsFamily) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f),
            )
            Button(onClick = onSubmitSearch) { Text(stringResource(R.string.search), fontFamily = PoppinsFamily) }
        }
    }
}

@Composable
private fun SourceCatalogResults(
    loading: Boolean,
    visibleItems: List<LibraryEntry>,
    displayMode: LibraryDisplayMode,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    inLibIds: Set<String>,
    showRatingBadge: Boolean,
    deeplinkChapters: Map<String, String>,
    onOpenEntry: (LibraryEntry) -> Unit,
    onToggleLibrary: (LibraryEntry) -> Unit,
    modifier: Modifier,
) {
    if (!loading && visibleItems.isEmpty()) {
        Box(modifier = modifier.fillMaxWidth()) {
            EmptyStateMessage(R.drawable.ic_round_search_24, stringResource(R.string.no_results_found))
        }
        return
    }
    val keys = remember(visibleItems) { visibleItems.uniqueKeys { it.id } }
    if (displayMode == LibraryDisplayMode.List) {
        LazyColumn(
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = modifier,
        ) {
            items(visibleItems.size, key = { i -> keys[i] }) { i ->
                val entry = visibleItems[i]
                CatalogListItem(
                    entry = entry,
                    inLibrary = entry.id in inLibIds,
                    showRatingBadge = showRatingBadge,
                    onClick = { onOpenEntry(entry) },
                    onLongClick = { onToggleLibrary(entry) },
                )
            }
        }
    } else {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = 112.dp),
            contentPadding = PaddingValues(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = modifier,
        ) {
            itemsIndexed(visibleItems, key = { i, _ -> keys[i] }) { _, entry ->
                CatalogGridItem(
                    entry = entry,
                    inLibrary = entry.id in inLibIds,
                    comfortable = displayMode == LibraryDisplayMode.ComfortableGrid,
                    showRatingBadge = showRatingBadge,
                    onClick = { onOpenEntry(entry) },
                    onLongClick = { onToggleLibrary(entry) },
                )
            }
        }
    }
}

@Composable
private fun SourceCatalogDialogs(
    showBrowsePrefs: Boolean,
    showFilterDialog: Boolean,
    maxRating: Int,
    showRatingBadge: Boolean,
    hideInLibrary: Boolean,
    mangaSource: CatalogueSource?,
    animeSource: AnimeCatalogueSource?,
    mangaFilters: FilterList,
    animeFilters: AnimeFilterList,
    onUpdateMaxRating: (Int) -> Unit,
    onToggleRatingBadge: (Boolean) -> Unit,
    onToggleHideInLibrary: (Boolean) -> Unit,
    onDismissBrowsePrefs: () -> Unit,
    onResetFilters: () -> Unit,
    onApplyFilters: () -> Unit,
    onDismissFilter: () -> Unit,
) {
    if (showBrowsePrefs) {
        BrowseSettingsDialog(
            maxRating = maxRating,
            showRatingBadge = showRatingBadge,
            hideInLibrary = hideInLibrary,
            onUpdateMaxRating = onUpdateMaxRating,
            onToggleRatingBadge = onToggleRatingBadge,
            onToggleHideInLibrary = onToggleHideInLibrary,
            onDismiss = onDismissBrowsePrefs,
        )
    }
    if (showFilterDialog) {
        if (mangaSource != null) {
            MangaFilterDialog(mangaFilters, onReset = onResetFilters, onApply = onApplyFilters, onDismiss = onDismissFilter)
        } else if (animeSource != null) {
            AnimeFilterDialog(animeFilters, onReset = onResetFilters, onApply = onApplyFilters, onDismiss = onDismissFilter)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CatalogListItem(
    entry: LibraryEntry,
    inLibrary: Boolean,
    showRatingBadge: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val badge = if (showRatingBadge) {
        entry.contentRating?.let { name -> SManga.ContentRating.entries.firstOrNull { it.name == name } }
            ?.let(::contentRatingShortBadge)
    } else null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .focusable()
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box {
            NetworkImage(entry.coverUrl, Modifier.size(width = 48.dp, height = 68.dp).clip(RoundedCornerShape(8.dp)))
            ExtensionOngoingDot(entry.status, Modifier.align(Alignment.TopEnd).padding(3.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                entry.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = listOfNotNull(
                if (inLibrary) stringResource(R.string.ext_in_library) else null,
                badge,
            ).joinToString(" · ")
            if (sub.isNotEmpty()) {
                Text(
                    sub,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = PoppinsFamily),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        ExtensionScoreBadge(entry.ratingScore)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CatalogGridItem(
    entry: LibraryEntry,
    inLibrary: Boolean,
    comfortable: Boolean,
    showRatingBadge: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val badge = if (showRatingBadge) {
        entry.contentRating?.let { name -> SManga.ContentRating.entries.firstOrNull { it.name == name } }
            ?.let(::contentRatingShortBadge)
    } else null
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .focusable(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            NetworkImage(entry.coverUrl, Modifier.fillMaxSize())
            if (!comfortable) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                        .align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)))),
                )
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                )
            }
            if (inLibrary) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.ext_in_library),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (badge != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.92f),
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            )
                        }
                    }
                    ExtensionOngoingDot(entry.status)
                }
                ExtensionScoreBadge(entry.ratingScore)
            }
        }
        if (comfortable) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Medium),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp, bottom = 2.dp),
            )
        }
    }
}

@Composable
private fun MangaFilterDialog(
    filters: FilterList,
    onReset: () -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.filter), fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold) },
        text = {
            LazyColumn(modifier = Modifier.height(340.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(filters) { f -> MangaFilterRow(f) }
            }
        },
        confirmButton = {
            Button(onClick = onApply) { Text(stringResource(R.string.filter), fontFamily = PoppinsFamily) }
        },
        dismissButton = {
            TextButton(onClick = onReset) { Text(stringResource(R.string.reset), fontFamily = PoppinsFamily) }
        },
    )
}

@Composable
private fun MangaFilterRow(filter: Filter<*>) {
    var tick by remember(filter) { mutableIntStateOf(0) }
    @Suppress("UNUSED_VARIABLE") val force = tick
    when (filter) {
        is Filter.Header -> Text(filter.name, style = MaterialTheme.typography.labelLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
        is Filter.Separator -> HorizontalDivider()
        is Filter.CheckBox -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(filter.state, { filter.state = it; tick++ })
            Text(filter.name, fontFamily = PoppinsFamily)
        }
        is Filter.TriState -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val st = when (filter.state) {
                Filter.TriState.STATE_INCLUDE -> ToggleableState.On
                Filter.TriState.STATE_EXCLUDE -> ToggleableState.Indeterminate
                else -> ToggleableState.Off
            }
            TriStateCheckbox(st, {
                filter.state = (filter.state + 1) % 3
                tick++
            })
            Text(filter.name, fontFamily = PoppinsFamily)
        }
        is Filter.Text -> OutlinedTextField(filter.state, { filter.state = it; tick++ }, label = { Text(filter.name, fontFamily = PoppinsFamily) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        is Filter.Select<*> -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(filter.name, fontFamily = PoppinsFamily, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                if (filter.values.isNotEmpty()) filter.state = (filter.state + 1) % filter.values.size
                tick++
            }) { Text(filter.values.getOrNull(filter.state)?.toString().orEmpty(), fontFamily = PoppinsFamily) }
        }
        is Filter.Sort -> Column {
            Text(filter.name, fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold)
            filter.values.forEachIndexed { idx, label ->
                val sel = filter.state
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        filter.state = Filter.Sort.Selection(idx, if (sel?.index == idx) !sel.ascending else false)
                        tick++
                    }) {
                        val arrow = if (sel?.index == idx) (if (sel.ascending) " ↑" else " ↓") else ""
                        Text("$label$arrow", fontFamily = PoppinsFamily)
                    }
                }
            }
        }
        is Filter.Group<*> -> Column(Modifier.padding(start = 8.dp)) {
            Text(filter.name, fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold)
            filter.state.filterIsInstance<Filter<*>>().forEach { MangaFilterRow(it) }
        }
    }
}

@Composable
private fun AnimeFilterDialog(
    filters: AnimeFilterList,
    onReset: () -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.filter), fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold) },
        text = {
            LazyColumn(modifier = Modifier.height(340.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(filters) { f -> AnimeFilterRow(f) }
            }
        },
        confirmButton = {
            Button(onClick = onApply) { Text(stringResource(R.string.filter), fontFamily = PoppinsFamily) }
        },
        dismissButton = {
            TextButton(onClick = onReset) { Text(stringResource(R.string.reset), fontFamily = PoppinsFamily) }
        },
    )
}

@Composable
private fun AnimeFilterRow(filter: AnimeFilter<*>) {
    var tick by remember(filter) { mutableIntStateOf(0) }
    @Suppress("UNUSED_VARIABLE") val force = tick
    when (filter) {
        is AnimeFilter.Header -> Text(filter.name, style = MaterialTheme.typography.labelLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
        is AnimeFilter.Separator -> HorizontalDivider()
        is AnimeFilter.CheckBox -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(filter.state, { filter.state = it; tick++ })
            Text(filter.name, fontFamily = PoppinsFamily)
        }
        is AnimeFilter.TriState -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val st = when (filter.state) {
                AnimeFilter.TriState.STATE_INCLUDE -> ToggleableState.On
                AnimeFilter.TriState.STATE_EXCLUDE -> ToggleableState.Indeterminate
                else -> ToggleableState.Off
            }
            TriStateCheckbox(st, {
                filter.state = (filter.state + 1) % 3
                tick++
            })
            Text(filter.name, fontFamily = PoppinsFamily)
        }
        is AnimeFilter.Text -> OutlinedTextField(filter.state, { filter.state = it; tick++ }, label = { Text(filter.name, fontFamily = PoppinsFamily) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        is AnimeFilter.Select<*> -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(filter.name, fontFamily = PoppinsFamily, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                if (filter.values.isNotEmpty()) filter.state = (filter.state + 1) % filter.values.size
                tick++
            }) { Text(filter.values.getOrNull(filter.state)?.toString().orEmpty(), fontFamily = PoppinsFamily) }
        }
        is AnimeFilter.Sort -> Column {
            Text(filter.name, fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold)
            filter.values.forEachIndexed { idx, label ->
                val sel = filter.state
                TextButton(onClick = {
                    filter.state = AnimeFilter.Sort.Selection(idx, if (sel?.index == idx) !sel.ascending else false)
                    tick++
                }) {
                    val arrow = if (sel?.index == idx) (if (sel.ascending) " ↑" else " ↓") else ""
                    Text("$label$arrow", fontFamily = PoppinsFamily)
                }
            }
        }
        is AnimeFilter.Group<*> -> Column(Modifier.padding(start = 8.dp)) {
            Text(filter.name, fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold)
            filter.state.filterIsInstance<AnimeFilter<*>>().forEach { AnimeFilterRow(it) }
        }
    }
}
