package ani.dantotsu.extensions.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import ani.dantotsu.others.webview.CookieCatcher
import ani.dantotsu.parsers.novel.LnReaderInstalledPlugin
import ani.dantotsu.parsers.novel.LnReaderNovelParser
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.ScreenTopBar
import ani.dantotsu.ui.components.uniqueKeys
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import eu.kanade.tachiyomi.AppInfo
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilter
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.online.ResolvableAnimeSource
import eu.kanade.tachiyomi.animesource.online.UriType as AnimeUriType
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.ResolvableSource
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.UriType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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

private class CatalogPagerState(
    private val context: Context,
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val mangaSource: CatalogueSource?,
    private val animeSource: AnimeCatalogueSource?,
    private val novelPlugin: LnReaderInstalledPlugin?,
    private val isNovel: Boolean,
    private val meta: SourceCatalogMeta,
) {
    var items by mutableStateOf<List<LibraryEntry>>(emptyList())
    var deeplinkChapters by mutableStateOf<Map<String, String>>(emptyMap())
    var page by mutableIntStateOf(1)
    var hasNextPage by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var errorMessage by mutableStateOf<String?>(null)
    private var loadJob: Job? = null
    private var loadGen = 0

    fun loadPage(
        modeTab: Int,
        query: String,
        mangaFilters: FilterList,
        animeFilters: AnimeFilterList,
        targetPage: Int,
        reset: Boolean,
    ) {
        loadJob?.cancel()
        val myGen = ++loadGen
        loadJob = scope.launch {
            loading = true
            errorMessage = null
            if (reset) items = emptyList()
            val outcome = withContext(Dispatchers.IO) {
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
                    query = query.trim(),
                    mangaFilters = mangaFilters,
                    animeFilters = animeFilters,
                )
            }
            if (myGen != loadGen) return@launch
            outcome.onSuccess { result ->
                deeplinkChapters = if (reset) result.deeplinks else deeplinkChapters + result.deeplinks
                items = if (reset) result.entries else (items + result.entries).distinctBy { it.id }
                page = targetPage
                hasNextPage = result.hasMore
            }.onFailure { err ->
                if (err is CancellationException) throw err
                errorMessage = err.message ?: context.getString(R.string.error)
            }
            loading = false
        }
    }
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
    val inLibIds = remember(snapshot.entries) { snapshot.entries.filter { it.favorite }.mapTo(HashSet()) { it.id } }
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
    var mangaFilters by remember { mutableStateOf(FilterList()) }
    var animeFilters by remember { mutableStateOf(AnimeFilterList()) }
    var filtersDirty by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(mangaSource, animeSource) {
        withContext(Dispatchers.IO) {
            mangaSource?.let { s -> runCatching { s.getFilterList() }.getOrNull()?.let { mangaFilters = it } }
            animeSource?.let { s -> runCatching { s.getFilterList() }.getOrNull()?.let { animeFilters = it } }
        }
    }

    val pager = remember(mangaSource, animeSource, novelPlugin, meta) {
        CatalogPagerState(context, scope, mangaSource, animeSource, novelPlugin, isNovel, meta)
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { ExtensionLibraryStore.ensureLoaded(context) }
    }

    val visibleItems = remember(pager.items, inLibIds, hideInLibrary, maxRating) {
        filterCatalogEntries(pager.items, inLibIds, hideInLibrary, maxRating)
    }

    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    CatalogPaginationEffect(
        modeTab = modeTab,
        searchQuery = searchQuery,
        filtersDirty = filtersDirty,
        displayMode = displayMode,
        hasNextPage = pager.hasNextPage,
        loading = pager.loading,
        hasError = pager.errorMessage != null,
        itemCount = pager.items.size,
        page = pager.page,
        gridState = gridState,
        listState = listState,
        onLoadPage = { targetPage, reset -> pager.loadPage(modeTab, searchQuery, mangaFilters, animeFilters, targetPage, reset) },
    )

    val supportsWebView = CookieCatcher.resolveSourceHomeUrl(mangaSource ?: animeSource) != null
    Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
        SourceCatalogTopBar(
            sourceName = meta.name,
            hasFilters = mangaFilters.isNotEmpty() || animeFilters.isNotEmpty(),
            supportsWebView = supportsWebView,
            searchVisible = searchVisible,
            searchQuery = searchQuery,
            onBack = onBack,
            onToggleSearch = { searchVisible = !searchVisible },
            onSearchQueryChange = { searchQuery = it },
            onSubmitSearch = { modeTab = 2; pager.loadPage(2, searchQuery, mangaFilters, animeFilters, 1, reset = true) },
            onOpenFilters = { showFilterDialog = true },
            onOpenWebView = { CookieCatcher.openSourceWebView(context, mangaSource ?: animeSource) },
            onCycleDisplayMode = { displayMode = nextCatalogDisplayMode(displayMode) },
            onOpenBrowsePrefs = { showBrowsePrefs = true },
        )

        CatalogBodyContent(
            modeTab = modeTab,
            supportsLatest = meta.supportsLatest,
            loading = pager.loading,
            errorMessage = pager.errorMessage,
            items = pager.items,
            visibleItems = visibleItems,
            displayMode = displayMode,
            gridState = gridState,
            listState = listState,
            inLibIds = inLibIds,
            showRatingBadge = showRatingBadge,
            onSelectMode = { modeTab = it },
            onRetry = {
                val reset = pager.items.isEmpty()
                pager.loadPage(modeTab, searchQuery, mangaFilters, animeFilters, if (reset) 1 else pager.page + 1, reset)
            },
            onOpenEntry = { entry -> openExtensionMediaDetails(context, entry, pager.deeplinkChapters[entry.id]) },
            onToggleLibrary = { entry -> scope.launch { toggleEntryLibrary(context, entry) } },
            modifier = Modifier.weight(1f),
        )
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
            filtersDirty = false
            scope.launch(Dispatchers.IO) {
                mangaSource?.let { s -> runCatching { s.getFilterList() }.getOrNull()?.let { mangaFilters = it } }
                animeSource?.let { s -> runCatching { s.getFilterList() }.getOrNull()?.let { animeFilters = it } }
            }
        },
        onApplyFilters = {
            filtersDirty = true
            showFilterDialog = false
            modeTab = 2
            pager.loadPage(2, searchQuery, mangaFilters, animeFilters, 1, reset = true)
        },
        onDismissFilter = { showFilterDialog = false },
    )
}

@Composable
private fun CatalogBodyContent(
    modeTab: Int,
    supportsLatest: Boolean,
    loading: Boolean,
    errorMessage: String?,
    items: List<LibraryEntry>,
    visibleItems: List<LibraryEntry>,
    displayMode: LibraryDisplayMode,
    gridState: LazyGridState,
    listState: LazyListState,
    inLibIds: Set<String>,
    showRatingBadge: Boolean,
    onSelectMode: (Int) -> Unit,
    onRetry: () -> Unit,
    onOpenEntry: (LibraryEntry) -> Unit,
    onToggleLibrary: (LibraryEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        CatalogModeTabs(modeTab = modeTab, supportsLatest = supportsLatest, onSelect = onSelectMode)
        if (loading && items.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
        SourceCatalogResults(
            loading = loading,
            errorMessage = errorMessage,
            visibleItems = visibleItems,
            displayMode = displayMode,
            gridState = gridState,
            listState = listState,
            inLibIds = inLibIds,
            showRatingBadge = showRatingBadge,
            onRetry = onRetry,
            onOpenEntry = onOpenEntry,
            onToggleLibrary = onToggleLibrary,
            modifier = Modifier.weight(1f),
        )
        if (loading && items.isNotEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!loading && errorMessage != null && visibleItems.isNotEmpty()) {
            CatalogNextPageErrorBanner(errorMessage = errorMessage, onRetry = onRetry)
        }
    }
}

@Composable
private fun CatalogNextPageErrorBanner(
    errorMessage: String,
    onRetry: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.ext_next_page_failed, errorMessage),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = PoppinsFamily),
                color = MaterialTheme.colorScheme.onErrorContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetry) {
                Text(stringResource(R.string.refresh), fontFamily = PoppinsFamily)
            }
        }
    }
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
    filtersDirty: Boolean,
    displayMode: LibraryDisplayMode,
    hasNextPage: Boolean,
    loading: Boolean,
    hasError: Boolean,
    itemCount: Int,
    page: Int,
    gridState: LazyGridState,
    listState: LazyListState,
    onLoadPage: (Int, Boolean) -> Unit,
) {
    LaunchedEffect(modeTab) {
        if (modeTab != 2 || searchQuery.isNotBlank() || filtersDirty) {
            onLoadPage(1, true)
        }
    }
    val shouldLoadMore by remember(displayMode, hasNextPage, loading, hasError, itemCount) {
        derivedStateOf {
            val last = if (displayMode == LibraryDisplayMode.List) {
                listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            } else {
                gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            }
            hasNextPage && !loading && !hasError && itemCount > 0 && last >= itemCount - 6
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
): Result<CatalogFetchResult> = runCatching {
    when {
        novelPlugin != null -> fetchNovelCatalogEntries(novelPlugin, sourceId, sourceName, sourceLang, modeTab, query)
        mangaSource != null -> fetchMangaCatalogEntries(mangaSource, isNovel, sourceId, sourceName, sourceLang, modeTab, targetPage, query, mangaFilters)
        animeSource != null -> fetchAnimeCatalogEntries(animeSource, sourceId, sourceName, sourceLang, modeTab, targetPage, query, animeFilters)
        else -> CatalogFetchResult()
    }
}

private suspend fun fetchNovelCatalogEntries(
    novelPlugin: LnReaderInstalledPlugin,
    sourceId: Long,
    sourceName: String,
    sourceLang: String,
    modeTab: Int,
    query: String,
): CatalogFetchResult {
    val list = LnReaderNovelParser(novelPlugin).search(if (modeTab == 2) query else "")
    return CatalogFetchResult(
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
}

private suspend fun fetchMangaCatalogEntries(
    mangaSource: CatalogueSource,
    isNovel: Boolean,
    sourceId: Long,
    sourceName: String,
    sourceLang: String,
    modeTab: Int,
    targetPage: Int,
    query: String,
    mangaFilters: FilterList,
): CatalogFetchResult {
    val isUrl = modeTab == 2 && (query.startsWith("http://") || query.startsWith("https://"))
    if (isUrl) return resolveCatalogUrl(mangaSource, sourceId, sourceName, sourceLang, query, isNovel)
    val mp = when (modeTab) {
        1 -> mangaSource.getLatestUpdates(targetPage)
        2 -> mangaSource.getSearchManga(targetPage, query, mangaFilters)
        else -> mangaSource.getPopularManga(targetPage)
    }
    return CatalogFetchResult(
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
}

private suspend fun fetchAnimeCatalogEntries(
    animeSource: AnimeCatalogueSource,
    sourceId: Long,
    sourceName: String,
    sourceLang: String,
    modeTab: Int,
    targetPage: Int,
    query: String,
    animeFilters: AnimeFilterList,
): CatalogFetchResult {
    val isUrl = modeTab == 2 && (query.startsWith("http://") || query.startsWith("https://"))
    if (isUrl && animeSource is ResolvableAnimeSource) {
        resolveAnimeCatalogUrl(animeSource, sourceId, sourceName, sourceLang, query)?.let { return it }
    }
    val ap = when (modeTab) {
        1 -> animeSource.getLatestUpdates(targetPage)
        2 -> animeSource.getSearchAnime(targetPage, query, animeFilters)
        else -> animeSource.getPopularAnime(targetPage)
    }
    return CatalogFetchResult(
        entries = ap.animes.map { ExtensionLibraryStore.fromSAnime(sourceId, sourceName, sourceLang, it) },
        hasMore = ap.hasNextPage,
    )
}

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

private suspend fun resolveAnimeCatalogUrl(
    animeSource: ResolvableAnimeSource,
    sourceId: Long,
    sourceName: String,
    sourceLang: String,
    url: String,
): CatalogFetchResult? {
    val sAnime = when (animeSource.getUriType(url)) {
        AnimeUriType.Anime -> animeSource.getAnime(url)
        AnimeUriType.Episode -> animeSource.getEpisode(url)?.let { ep ->
            eu.kanade.tachiyomi.animesource.model.SAnime.create().apply {
                this.url = url
                title = ep.name
                thumbnail_url = ep.preview_url
            }
        }
        AnimeUriType.Unknown -> null
    } ?: return null
    val entry = ExtensionLibraryStore.fromSAnime(sourceId, sourceName, sourceLang, sAnime)
    return CatalogFetchResult(listOf(entry), false, emptyMap())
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
    supportsWebView: Boolean,
    searchVisible: Boolean,
    searchQuery: String,
    onBack: () -> Unit,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onOpenFilters: () -> Unit,
    onOpenWebView: () -> Unit,
    onCycleDisplayMode: () -> Unit,
    onOpenBrowsePrefs: () -> Unit,
) {
    ScreenTopBar(title = sourceName, onBack = onBack) {
        IconButton(onClick = onToggleSearch) {
            Icon(painterResource(R.drawable.ic_round_search_24), contentDescription = stringResource(R.string.search))
        }
        if (hasFilters) {
            IconButton(onClick = onOpenFilters) {
                Icon(painterResource(R.drawable.ic_round_filter_list_24), contentDescription = stringResource(R.string.filter))
            }
        }
        if (supportsWebView) {
            IconButton(onClick = onOpenWebView) {
                Icon(painterResource(R.drawable.ic_internet), contentDescription = stringResource(R.string.open_website))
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
    errorMessage: String?,
    visibleItems: List<LibraryEntry>,
    displayMode: LibraryDisplayMode,
    gridState: LazyGridState,
    listState: LazyListState,
    inLibIds: Set<String>,
    showRatingBadge: Boolean,
    onRetry: () -> Unit,
    onOpenEntry: (LibraryEntry) -> Unit,
    onToggleLibrary: (LibraryEntry) -> Unit,
    modifier: Modifier,
) {
    if (!loading && visibleItems.isEmpty()) {
        Box(modifier = modifier.fillMaxWidth()) {
            if (errorMessage != null) {
                EmptyStateMessage(
                    iconRes = R.drawable.ic_round_sync_24,
                    message = errorMessage,
                    ctaLabel = stringResource(R.string.refresh),
                    onCta = onRetry,
                )
            } else {
                EmptyStateMessage(R.drawable.ic_round_search_24, stringResource(R.string.no_results_found))
            }
        }
        return
    }
    val keys = remember(visibleItems) { visibleItems.uniqueKeys { it.id } }
    if (displayMode == LibraryDisplayMode.List) {
        LazyColumn(
            state = listState,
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
        val rawFilters: List<Any> = when {
            mangaSource != null -> mangaFilters
            animeSource != null -> animeFilters
            else -> emptyList()
        }
        if (rawFilters.isNotEmpty()) {
            CatalogFilterSheet(
                filters = rawFilters,
                onReset = onResetFilters,
                onApply = onApplyFilters,
                onDismiss = onDismissFilter,
            )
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
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box {
            NetworkImage(entry.coverUrl, Modifier.size(width = 48.dp, height = 68.dp).clip(RoundedCornerShape(8.dp)))
            ExtensionOngoingDot(entry.status, Modifier.align(Alignment.BottomStart).padding(3.dp))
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
        IconButton(onClick = onLongClick) {
            Icon(
                painterResource(if (inLibrary) R.drawable.ic_check else R.drawable.ic_add),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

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
    ExtensionCoverCard(
        title = entry.title,
        coverUrl = entry.coverUrl,
        status = entry.status,
        ratingScore = entry.ratingScore,
        comfortable = comfortable,
        showTitle = true,
        topStartTag = if (inLibrary) stringResource(R.string.ext_in_library) else null,
        topEndTag = badge,
        onClick = onClick,
        onLongClick = onLongClick,
        onAddClick = onLongClick,
    )
}

@Composable
private fun CatalogFilterSheet(
    filters: List<Any>,
    onReset: () -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit,
) {
    ExtensionSheetDialog(onDismiss = onDismiss) {
        Text(
            text = stringResource(R.string.filter),
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(filters) { f -> CatalogFilterRow(f) }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onReset) { Text(stringResource(R.string.reset), fontFamily = PoppinsFamily) }
            Button(onClick = onApply) { Text(stringResource(R.string.filter), fontFamily = PoppinsFamily) }
        }
    }
}

@Composable
private fun CatalogFilterRow(filter: Any) {
    var tick by remember(filter) { mutableIntStateOf(0) }
    @Suppress("UNUSED_VARIABLE") val force = tick
    when (filter) {
        is Filter.Header, is AnimeFilter.Header -> {
            val name = if (filter is Filter<*>) filter.name else (filter as AnimeFilter<*>).name
            Text(
                name,
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        is Filter.Separator, is AnimeFilter.Separator -> HorizontalDivider()
        is Filter.CheckBox -> FilterCheckRow(filter.name, filter.state) { filter.state = it; tick++ }
        is AnimeFilter.CheckBox -> FilterCheckRow(filter.name, filter.state) { filter.state = it; tick++ }
        is Filter.TriState -> FilterTriRow(filter.name, filter.state) { filter.state = it; tick++ }
        is AnimeFilter.TriState -> FilterTriRow(filter.name, filter.state) { filter.state = it; tick++ }
        is Filter.Text -> OutlinedTextField(filter.state, { filter.state = it; tick++ }, label = { Text(filter.name, fontFamily = PoppinsFamily) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        is AnimeFilter.Text -> OutlinedTextField(filter.state, { filter.state = it; tick++ }, label = { Text(filter.name, fontFamily = PoppinsFamily) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        is Filter.Select<*> -> FilterSelectRow(
            filter.name,
            filter.values.map { it.toString() },
            filter.state,
        ) { idx -> filter.state = idx; tick++ }
        is AnimeFilter.Select<*> -> FilterSelectRow(
            filter.name,
            filter.values.map { it.toString() },
            filter.state,
        ) { idx -> filter.state = idx; tick++ }
        is Filter.Sort -> FilterSortColumn(
            name = filter.name,
            values = filter.values,
            selectedIndex = filter.state?.index,
            ascending = filter.state?.ascending == true,
        ) { idx ->
            val sel = filter.state
            filter.state = Filter.Sort.Selection(idx, if (sel?.index == idx) !sel.ascending else false)
            tick++
        }
        is AnimeFilter.Sort -> FilterSortColumn(
            name = filter.name,
            values = filter.values,
            selectedIndex = filter.state?.index,
            ascending = filter.state?.ascending == true,
        ) { idx ->
            val sel = filter.state
            filter.state = AnimeFilter.Sort.Selection(idx, if (sel?.index == idx) !sel.ascending else false)
            tick++
        }
        is Filter.Group<*> -> Column(Modifier.padding(start = 8.dp)) {
            Text(filter.name, fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold)
            filter.state.filterIsInstance<Filter<*>>().forEach { CatalogFilterRow(it) }
        }
        is AnimeFilter.Group<*> -> Column(Modifier.padding(start = 8.dp)) {
            Text(filter.name, fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold)
            filter.state.filterIsInstance<AnimeFilter<*>>().forEach { CatalogFilterRow(it) }
        }
    }
}

@Composable
private fun FilterCheckRow(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onToggle)
        Text(label, fontFamily = PoppinsFamily)
    }
}

@Composable
private fun FilterTriRow(label: String, state: Int, onNext: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val st = when (state) {
            Filter.TriState.STATE_INCLUDE -> ToggleableState.On
            Filter.TriState.STATE_EXCLUDE -> ToggleableState.Indeterminate
            else -> ToggleableState.Off
        }
        TriStateCheckbox(st, { onNext((state + 1) % 3) })
        Text(label, fontFamily = PoppinsFamily)
    }
}

@Composable
private fun FilterSelectRow(
    label: String,
    options: List<String>,
    selectedIdx: Int,
    onSelect: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val current = options.getOrNull(selectedIdx).orEmpty()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontFamily = PoppinsFamily, modifier = Modifier.weight(1f))
        Box {
            TextButton(onClick = { if (options.isNotEmpty()) open = true }) {
                Text(current, fontFamily = PoppinsFamily, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEachIndexed { idx, opt ->
                    DropdownMenuItem(
                        text = { Text(opt, fontFamily = PoppinsFamily) },
                        onClick = { open = false; onSelect(idx) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterSortColumn(
    name: String,
    values: Array<String>,
    selectedIndex: Int?,
    ascending: Boolean,
    onSelect: (Int) -> Unit,
) {
    Column {
        Text(name, fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold)
        values.forEachIndexed { idx, label ->
            val arrow = if (selectedIndex == idx) (if (ascending) " ↑" else " ↓") else ""
            TextButton(onClick = { onSelect(idx) }) {
                Text("$label$arrow", fontFamily = PoppinsFamily)
            }
        }
    }
}
