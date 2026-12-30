package ani.dantotsu.extensions.ui

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.R
import ani.dantotsu.connections.extensions.ExtensionLibraryStore
import ani.dantotsu.connections.extensions.LibraryEntry
import ani.dantotsu.media.manga.contentRatingRank
import ani.dantotsu.media.manga.languageDisplayName
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.parsers.ParserTestActivity
import ani.dantotsu.parsers.novel.LnReaderNovelParser
import ani.dantotsu.parsers.novel.NovelExtension
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.settings.EXTENSION_MANAGER_TABS
import ani.dantotsu.settings.ExtensionsPrefHost
import ani.dantotsu.settings.SearchQueryHandler
import ani.dantotsu.settings.createExtensionManagerTab
import ani.dantotsu.settings.extensionManagerMediaType
import ani.dantotsu.settings.openExtensionLanguagePicker
import ani.dantotsu.settings.openExtensionRepositories
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.uniqueKeys
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.ui.tv.keepFocusOnCurrentPage
import ani.dantotsu.util.customAlertDialog
import eu.kanade.tachiyomi.AppInfo
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.ResolvableSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.UriType
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import eu.kanade.tachiyomi.source.online.ResolvableSource as LegacyResolvableSource

/** Mihon / Animiru-style Browse tab with Sources (+ Global search & deeplinks), Extensions, and Migrate. */
class ExtensionBrowseFragment : Fragment(), ExtensionsPrefHost {
    private var extPrefShown by mutableStateOf(false)
    private var extContainerView: androidx.fragment.app.FragmentContainerView? = null

    override fun setPrefFragmentShown(shown: Boolean, titleName: String?) {
        extPrefShown = shown
        extContainerView?.visibility = if (shown) View.VISIBLE else View.GONE
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val ctx = requireContext()
        val hasPref = childFragmentManager.findFragmentById(R.id.fragmentExtensionsContainer) != null
        extPrefShown = hasPref
        val compose = ComposeView(ctx).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                DantotsuTheme {
                    ExtensionBrowseScreen(
                        hostFragment = this@ExtensionBrowseFragment,
                        extPrefShown = extPrefShown,
                    )
                }
            }
        }
        val extContainer = androidx.fragment.app.FragmentContainerView(ctx).apply {
            id = R.id.fragmentExtensionsContainer
            visibility = if (hasPref) View.VISIBLE else View.GONE
        }
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(extContainer) { v, insets ->
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        extContainerView = extContainer
        childFragmentManager.addOnBackStackChangedListener {
            val shown = childFragmentManager.findFragmentById(R.id.fragmentExtensionsContainer) != null
            extPrefShown = shown
            extContainerView?.visibility = if (shown) View.VISIBLE else View.GONE
        }
        return FrameLayout(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            addView(compose, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(extContainer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
    }

    override fun onDestroyView() {
        extContainerView = null
        super.onDestroyView()
    }
}

private data class BrowseSourceItem(
    val sourceId: Long,
    val name: String,
    val lang: String,
    val isAnime: Boolean,
    val isNovel: Boolean = false,
    val supportsLatest: Boolean,
    val icon: Drawable? = null,
    val iconUrl: String? = null,
    val novelPluginId: String? = null,
    val mangaSource: CatalogueSource? = null,
    val animeSource: AnimeCatalogueSource? = null,
)

private data class GlobalSearchSourceResult(
    val source: BrowseSourceItem,
    val items: List<LibraryEntry>,
    val deeplinkChapters: Map<String, String> = emptyMap(),
)

private fun languageSortRank(lang: String): Int {
    val clean = lang.trim().lowercase()
    val device = Locale.getDefault().language.lowercase()
    return when {
        clean.isBlank() -> 4
        clean == "all" || clean == "multi" -> 0
        clean == device -> 1
        clean == "en" -> 2
        else -> 3
    }
}

private fun sortSourcesByLanguage(sources: List<BrowseSourceItem>): List<BrowseSourceItem> =
    sources.sortedWith(
        compareBy<BrowseSourceItem>(
            { languageSortRank(it.lang) },
            { languageDisplayName(it.lang).lowercase() },
            { it.name.lowercase() },
        ),
    )

private fun buildAnimeSources(exts: List<eu.kanade.tachiyomi.extension.anime.model.AnimeExtension.Installed>): List<BrowseSourceItem> =
    exts.flatMap { ext ->
        ext.sources.filterIsInstance<AnimeCatalogueSource>().map { src ->
            BrowseSourceItem(src.id, src.name, src.lang, isAnime = true, supportsLatest = src.supportsLatest, icon = ext.icon, animeSource = src)
        }
    }

private fun buildMangaSources(exts: List<eu.kanade.tachiyomi.extension.manga.model.MangaExtension.Installed>): List<BrowseSourceItem> =
    exts.flatMap { ext ->
        ext.sources.filterIsInstance<CatalogueSource>().map { src ->
            BrowseSourceItem(src.id, src.name, src.lang, isAnime = false, supportsLatest = src.supportsLatest, icon = ext.icon, mangaSource = src)
        }
    }

private fun buildNovelSources(
    novelExts: List<NovelExtension>,
    tsundokuSources: List<eu.kanade.tachiyomi.source.Source>,
): List<BrowseSourceItem> {
    val tsundokuCatalog = tsundokuSources.filterIsInstance<CatalogueSource>().associateBy { it.name.lowercase() }
    val tsundokuMetaByName = novelExts.filterIsInstance<NovelExtension.Tsundoku>().associateBy { it.name.lowercase() }
    val jsItems = novelExts.filterIsInstance<NovelExtension.JsPlugin>().map { ext ->
        val p = ext.plugin
        val stableId = (p.id.hashCode().toLong() and 0x7FFFFFFFL) or (1L shl 60)
        BrowseSourceItem(
            sourceId = stableId,
            name = p.name,
            lang = p.lang,
            isAnime = false,
            isNovel = true,
            supportsLatest = false,
            iconUrl = p.iconUrl,
            novelPluginId = p.id,
        )
    }
    val apkItems = tsundokuCatalog.values.map { src ->
        val meta = tsundokuMetaByName[src.name.lowercase()]
        BrowseSourceItem(
            sourceId = src.id,
            name = src.name,
            lang = src.lang,
            isAnime = false,
            isNovel = true,
            supportsLatest = src.supportsLatest,
            iconUrl = meta?.iconUrl,
            mangaSource = src,
        )
    }
    return jsItems + apkItems
}

@Composable
private fun ExtensionBrowseScreen(
    hostFragment: Fragment,
    extPrefShown: Boolean,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { ExtensionLibraryStore.ensureLoaded(context) } }

    val snapshot by ExtensionLibraryStore.state.collectAsState()
    val mangaExts by Injekt.get<MangaExtensionManager>().installedExtensionsFlow.collectAsState()
    val animeExts by Injekt.get<AnimeExtensionManager>().installedExtensionsFlow.collectAsState()
    val novelManager = remember { Injekt.get<NovelExtensionManager>() }
    val novelExts by novelManager.allInstalledExtensionsFlow.collectAsState(initial = emptyList())
    val tsundokuSources by novelManager.tsundokuManager.sourcesFlow.collectAsState()

    var activeTab by rememberSaveable { mutableIntStateOf(0) }
    var extTabMounted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(activeTab, extPrefShown) {
        if (activeTab == 1 || extPrefShown) extTabMounted = true
    }
    BackHandler(enabled = activeTab == 1 && extPrefShown) {
        hostFragment.childFragmentManager.popBackStack()
    }
    var sourcesMediaTab by rememberSaveable { mutableIntStateOf(0) } // 0=Anime, 1=Manga, 2=Novels
    var sourceLangFilter by rememberSaveable { mutableStateOf("all") }
    var extPagerTab by rememberSaveable { mutableIntStateOf(0) }
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var searchingGlobal by remember { mutableStateOf(false) }
    var showBrowsePrefs by remember { mutableStateOf(false) }
    var maxRating by remember { mutableIntStateOf(PrefManager.getVal(PrefName.ExtMaxContentRating)) }
    var showRatingBadge by remember { mutableStateOf<Boolean>(PrefManager.getVal(PrefName.ExtShowContentRatingBadge)) }
    var hideInLibrary by remember { mutableStateOf<Boolean>(PrefManager.getVal(PrefName.ExtHideInLibrary)) }
    var globalResults by remember { mutableStateOf<List<GlobalSearchSourceResult>?>(null) }

    val animeSources = remember(animeExts) { sortSourcesByLanguage(buildAnimeSources(animeExts)) }
    val mangaSources = remember(mangaExts) { sortSourcesByLanguage(buildMangaSources(mangaExts)) }
    val novelSources = remember(novelExts, tsundokuSources) { sortSourcesByLanguage(buildNovelSources(novelExts, tsundokuSources)) }
    val allSources = remember(animeSources, mangaSources, novelSources) { animeSources + mangaSources + novelSources }
    val currentSectionSources = sectionSourcesFor(sourcesMediaTab, animeSources, mangaSources, novelSources)

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        BrowseScreenTopBar(
            activeTab = activeTab,
            extPagerTab = extPagerTab,
            sourceLangFilter = sourceLangFilter,
            currentSectionSources = currentSectionSources,
            hostFragment = hostFragment,
            searchVisible = searchVisible,
            searchQuery = searchQuery,
            onSearchQueryChange = { q ->
                searchQuery = q
                forwardExtQuery(hostFragment, activeTab, extPagerTab, q)
                if (activeTab != 1 && q.isBlank()) globalResults = null
            },
            onSearchSubmit = { q ->
                val trimmed = q.trim()
                if (activeTab == 1 || trimmed.isEmpty()) return@BrowseScreenTopBar
                scope.launch {
                    searchingGlobal = true
                    globalResults = runGlobalSearchOrDeeplink(context, trimmed, allSources)
                    searchingGlobal = false
                }
            },
            onToggleSearch = {
                searchVisible = !searchVisible
                if (searchVisible) return@BrowseScreenTopBar
                searchQuery = ""
                globalResults = null
                forwardExtQuery(hostFragment, activeTab, extPagerTab, "")
            },
            onSourceLangPicked = { sourceLangFilter = it },
            onOpenBrowsePrefs = { showBrowsePrefs = true },
        )

        if (searchingGlobal) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        BrowseTabsHeader(
            visible = globalResults == null && !extPrefShown,
            activeTab = activeTab,
            onSelectTab = { activeTab = it },
        )

        BrowseMainArea(
            hostFragment = hostFragment,
            activeTab = activeTab,
            extPrefShown = extPrefShown,
            extTabMounted = extTabMounted,
            extPagerTab = extPagerTab,
            sourcesMediaTab = sourcesMediaTab,
            sourceLangFilter = sourceLangFilter,
            animeSources = animeSources,
            mangaSources = mangaSources,
            novelSources = novelSources,
            currentSectionSources = currentSectionSources,
            allSources = allSources,
            snapshot = snapshot,
            globalResults = globalResults,
            onSelectMediaTab = { sourcesMediaTab = it; sourceLangFilter = "all" },
            onSelectExtTab = { extPagerTab = it },
            onClearGlobal = { globalResults = null },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
    }

    if (showBrowsePrefs) {
        BrowseSettingsDialog(
            maxRating = maxRating,
            showRatingBadge = showRatingBadge,
            hideInLibrary = hideInLibrary,
            onUpdateMaxRating = { v -> maxRating = v; PrefManager.setVal(PrefName.ExtMaxContentRating, v) },
            onToggleRatingBadge = { v -> showRatingBadge = v; PrefManager.setVal(PrefName.ExtShowContentRatingBadge, v) },
            onToggleHideInLibrary = { v -> hideInLibrary = v; PrefManager.setVal(PrefName.ExtHideInLibrary, v) },
            onDismiss = { showBrowsePrefs = false },
        )
    }
}

private fun sectionSourcesFor(
    tab: Int,
    anime: List<BrowseSourceItem>,
    manga: List<BrowseSourceItem>,
    novel: List<BrowseSourceItem>,
): List<BrowseSourceItem> = when (tab) {
    0 -> anime
    1 -> manga
    else -> novel
}

@Composable
private fun BrowseTabsHeader(
    visible: Boolean,
    activeTab: Int,
    onSelectTab: (Int) -> Unit,
) {
    if (!visible) return
    PrimaryTabRow(selectedTabIndex = activeTab) {
        Tab(activeTab == 0, { onSelectTab(0) }, text = { Text(stringResource(R.string.ext_sources), fontFamily = PoppinsFamily) })
        Tab(activeTab == 1, { onSelectTab(1) }, text = { Text(stringResource(R.string.extensions), fontFamily = PoppinsFamily) })
        Tab(activeTab == 2, { onSelectTab(2) }, text = { Text(stringResource(R.string.ext_migrate), fontFamily = PoppinsFamily) })
    }
}

@Composable
private fun BrowseMainArea(
    hostFragment: Fragment,
    activeTab: Int,
    extPrefShown: Boolean,
    extTabMounted: Boolean,
    extPagerTab: Int,
    sourcesMediaTab: Int,
    sourceLangFilter: String,
    animeSources: List<BrowseSourceItem>,
    mangaSources: List<BrowseSourceItem>,
    novelSources: List<BrowseSourceItem>,
    currentSectionSources: List<BrowseSourceItem>,
    allSources: List<BrowseSourceItem>,
    snapshot: ani.dantotsu.connections.extensions.ExtensionLibrarySnapshot,
    globalResults: List<GlobalSearchSourceResult>?,
    onSelectMediaTab: (Int) -> Unit,
    onSelectExtTab: (Int) -> Unit,
    onClearGlobal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Box(modifier = modifier) {
        when {
            globalResults != null && activeTab != 1 -> GlobalSearchResultsView(
                results = globalResults,
                inLibraryIds = snapshot.entries.filter { it.favorite }.mapTo(HashSet()) { it.id },
                onBackToSources = onClearGlobal,
                onOpenEntry = { entry, chapterUrl -> openExtensionMediaDetails(context, entry, chapterUrl) },
                onToggleLibrary = { entry -> scope.launch { toggleEntryLibrary(context, entry) } },
            )
            activeTab == 0 -> SourcesTabContent(
                sourcesMediaTab = sourcesMediaTab,
                animeSources = animeSources,
                mangaSources = mangaSources,
                novelSources = novelSources,
                currentSectionSources = currentSectionSources,
                pinnedIds = snapshot.pinnedSourceIds,
                sourceLangFilter = sourceLangFilter,
                onSelectMediaTab = onSelectMediaTab,
            )
            activeTab == 2 -> MigrateSourcesView(
                entries = snapshot.entries,
                allSources = allSources,
                onAutoMigrate = {
                    scope.launch {
                        val moved = ExtensionLibraryStore.runAutoMigrators()
                        snackString(context.getString(R.string.ext_auto_migrated_count, moved))
                    }
                },
                onMigrateEntry = { oldEntry, targetSrc, targetManga ->
                    scope.launch {
                        ExtensionLibraryStore.migrateEntry(oldEntry.id, targetSrc.sourceId, targetSrc.name, targetManga)
                        snackString(context.getString(R.string.ext_migrated_entry, oldEntry.title))
                    }
                },
            )
        }

        if (extTabMounted || extPrefShown) {
            val showExt = activeTab == 1 && globalResults == null
            Box(modifier = if (showExt) Modifier.fillMaxSize() else Modifier.size(0.dp)) {
                EmbeddedExtensionsView(
                    hostFragment = hostFragment,
                    selectedTab = extPagerTab,
                    extPrefShown = extPrefShown,
                    onSelectTab = onSelectExtTab,
                )
            }
        }
    }
}

private fun forwardExtQuery(hostFragment: Fragment, activeTab: Int, extPagerTab: Int, query: String) {
    if (activeTab == 1) {
        (hostFragment.childFragmentManager.findFragmentByTag("f$extPagerTab") as? SearchQueryHandler)
            ?.updateContentBasedOnQuery(query.trim())
    }
}

@Composable
private fun BrowseScreenTopBar(
    activeTab: Int,
    extPagerTab: Int,
    sourceLangFilter: String,
    currentSectionSources: List<BrowseSourceItem>,
    hostFragment: Fragment,
    searchVisible: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onSourceLangPicked: (String) -> Unit,
    onOpenBrowsePrefs: () -> Unit,
) {
    MihonHeaderBar(
        title = stringResource(R.string.ext_browse),
        searchVisible = searchVisible,
        searchQuery = searchQuery,
        onSearchQueryChange = onSearchQueryChange,
        onSearchSubmit = onSearchSubmit,
        onToggleSearch = onToggleSearch,
    ) {
        BrowseHeaderActions(
            activeTab = activeTab,
            extPagerTab = extPagerTab,
            sourceLangFilter = sourceLangFilter,
            currentSectionSources = currentSectionSources,
            hostFragment = hostFragment,
            onSourceLangPicked = onSourceLangPicked,
            onOpenBrowsePrefs = onOpenBrowsePrefs,
        )
    }
}

@Composable
private fun SourcesTabContent(
    sourcesMediaTab: Int,
    animeSources: List<BrowseSourceItem>,
    mangaSources: List<BrowseSourceItem>,
    novelSources: List<BrowseSourceItem>,
    currentSectionSources: List<BrowseSourceItem>,
    pinnedIds: Set<Long>,
    sourceLangFilter: String,
    onSelectMediaTab: (Int) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Column(modifier = Modifier.fillMaxSize()) {
        SourcesMediaSectionTabs(
            selectedTab = sourcesMediaTab,
            animeCount = animeSources.size,
            mangaCount = mangaSources.size,
            novelCount = novelSources.size,
            onSelect = onSelectMediaTab,
        )
        SourcesListView(
            sources = currentSectionSources,
            pinnedIds = pinnedIds,
            langFilter = sourceLangFilter,
            onOpenSource = { src, startLatest ->
                SourceCatalogActivity.launch(
                    context = context,
                    sourceId = src.sourceId,
                    isAnime = src.isAnime,
                    startLatest = startLatest,
                    isNovel = src.isNovel,
                    novelPluginId = src.novelPluginId,
                )
            },
            onTogglePin = { srcId ->
                scope.launch { ExtensionLibraryStore.togglePinSource(srcId) }
            },
        )
    }
}

@Composable
private fun BrowseHeaderActions(
    activeTab: Int,
    extPagerTab: Int,
    sourceLangFilter: String,
    currentSectionSources: List<BrowseSourceItem>,
    hostFragment: Fragment,
    onSourceLangPicked: (String) -> Unit,
    onOpenBrowsePrefs: () -> Unit,
) {
    val context = LocalContext.current
    if (activeTab == 1) {
        IconButton(onClick = { context.startActivity(Intent(context, ParserTestActivity::class.java)) }) {
            Icon(painterResource(R.drawable.ic_round_search_sources_24), contentDescription = stringResource(R.string.search))
        }
        IconButton(onClick = {
            val act = context.findFragmentActivity() ?: return@IconButton
            openExtensionRepositories(act, extensionManagerMediaType(extPagerTab), hostFragment.childFragmentManager)
        }) {
            Icon(painterResource(R.drawable.ic_github), contentDescription = stringResource(R.string.extension_settings))
        }
        if (!EXTENSION_MANAGER_TABS[extPagerTab].contains("Installed")) {
            IconButton(onClick = {
                val act = context.findFragmentActivity() ?: return@IconButton
                openExtensionLanguagePicker(act, extensionManagerMediaType(extPagerTab)) {
                    (hostFragment.childFragmentManager.findFragmentByTag("f$extPagerTab") as? SearchQueryHandler)
                        ?.notifyDataChanged()
                }
            }) {
                Icon(painterResource(R.drawable.ic_round_translate_24), contentDescription = stringResource(R.string.language))
            }
        }
    } else if (activeTab == 0) {
        val availableLangs = remember(currentSectionSources) {
            currentSectionSources.map { it.lang.ifBlank { "all" } }.distinct()
        }
        if (availableLangs.size > 1) {
            IconButton(onClick = {
                val act = context.findFragmentActivity() ?: return@IconButton
                pickSourceLanguage(act, availableLangs, sourceLangFilter, onSourceLangPicked)
            }) {
                Icon(painterResource(R.drawable.ic_round_translate_24), contentDescription = stringResource(R.string.language))
            }
        }
        IconButton(onClick = onOpenBrowsePrefs) {
            Icon(painterResource(R.drawable.ic_round_settings_24), contentDescription = stringResource(R.string.ext_browse_settings))
        }
    } else {
        IconButton(onClick = onOpenBrowsePrefs) {
            Icon(painterResource(R.drawable.ic_round_settings_24), contentDescription = stringResource(R.string.ext_browse_settings))
        }
    }
}

private fun pickSourceLanguage(
    context: Context,
    langs: List<String>,
    current: String,
    onPicked: (String) -> Unit,
) {
    val codes = listOf("all") + langs.filter { it != "all" }.sortedBy { languageDisplayName(it).lowercase() }
    val names = codes.map { if (it == "all") context.getString(R.string.all) else languageDisplayName(it) }
    context.customAlertDialog().apply {
        setTitle(context.getString(R.string.language))
        singleChoiceItems(names.toTypedArray(), codes.indexOf(current).coerceAtLeast(0)) { idx ->
            onPicked(codes[idx])
        }
        show()
    }
}

@Composable
private fun SourcesMediaSectionTabs(
    selectedTab: Int,
    animeCount: Int,
    mangaCount: Int,
    novelCount: Int,
    onSelect: (Int) -> Unit,
) {
    SecondaryTabRow(selectedTabIndex = selectedTab) {
        Tab(selectedTab == 0, { onSelect(0) }, text = {
            Text("${stringResource(R.string.anime)} ($animeCount)", fontFamily = PoppinsFamily)
        })
        Tab(selectedTab == 1, { onSelect(1) }, text = {
            Text("${stringResource(R.string.manga)} ($mangaCount)", fontFamily = PoppinsFamily)
        })
        Tab(selectedTab == 2, { onSelect(2) }, text = {
            Text("${stringResource(R.string.novels)} ($novelCount)", fontFamily = PoppinsFamily)
        })
    }
}

@Composable
private fun EmbeddedExtensionsView(
    hostFragment: Fragment,
    selectedTab: Int,
    extPrefShown: Boolean,
    onSelectTab: (Int) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (!extPrefShown) {
            PrimaryScrollableTabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.background,
                edgePadding = 12.dp,
            ) {
                EXTENSION_MANAGER_TABS.forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { onSelectTab(idx) },
                        text = { Text(label.uppercase(), fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold) },
                    )
                }
            }
        }
        val pagerViewId = rememberSaveable { android.view.View.generateViewId() }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                factory = { ctx ->
                    ViewPager2(ctx).apply {
                        id = pagerViewId
                        offscreenPageLimit = 1
                        adapter = object : FragmentStateAdapter(hostFragment.childFragmentManager, hostFragment.viewLifecycleOwner.lifecycle) {
                            override fun getItemCount(): Int = EXTENSION_MANAGER_TABS.size
                            override fun createFragment(position: Int): Fragment = createExtensionManagerTab(position)
                        }
                        keepFocusOnCurrentPage()
                        setCurrentItem(selectedTab, false)
                        registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
                            override fun onPageSelected(position: Int) {
                                onSelectTab(position)
                            }
                        })
                    }
                },
                update = { pager ->
                    pager.visibility = if (extPrefShown) android.view.View.GONE else android.view.View.VISIBLE
                    if (pager.currentItem != selectedTab) pager.currentItem = selectedTab
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
internal fun BrowseSettingsDialog(
    maxRating: Int,
    showRatingBadge: Boolean,
    hideInLibrary: Boolean,
    onUpdateMaxRating: (Int) -> Unit,
    onToggleRatingBadge: (Boolean) -> Unit,
    onToggleHideInLibrary: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val labels = listOf(
        0 to stringResource(R.string.content_rating_everyone),
        1 to stringResource(R.string.content_rating_teen),
        2 to stringResource(R.string.content_rating_mature),
        3 to stringResource(R.string.content_rating_adults),
    )
    ExtensionSheetDialog(onDismiss = onDismiss) {
        Text(
            text = stringResource(R.string.ext_browse_settings),
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
        )
        Text(
            stringResource(R.string.ext_max_content_rating),
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
        )
        labels.forEach { (rank, label) ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onUpdateMaxRating(rank) }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = maxRating == rank, onClick = null)
                Spacer(Modifier.width(8.dp))
                Text(label, fontFamily = PoppinsFamily)
            }
        }
        HorizontalDivider()
        Row(
            modifier = Modifier.fillMaxWidth().clickable { onToggleRatingBadge(!showRatingBadge) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = showRatingBadge, onCheckedChange = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.ext_show_rating_badge), fontFamily = PoppinsFamily)
        }
        Row(
            modifier = Modifier.fillMaxWidth().clickable { onToggleHideInLibrary(!hideInLibrary) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = hideInLibrary, onCheckedChange = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.ext_hide_in_library), fontFamily = PoppinsFamily)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok), fontFamily = PoppinsFamily) }
        }
    }
}

@Composable
private fun SourcesListView(
    sources: List<BrowseSourceItem>,
    pinnedIds: Set<Long>,
    langFilter: String,
    onOpenSource: (BrowseSourceItem, startLatest: Boolean) -> Unit,
    onTogglePin: (Long) -> Unit,
) {
    val visible = remember(sources, langFilter) {
        if (langFilter == "all") sources else sources.filter { it.lang.equals(langFilter, ignoreCase = true) }
    }
    if (visible.isEmpty()) {
        EmptyStateMessage(
            iconRes = R.drawable.ic_extension,
            message = stringResource(R.string.ext_no_sources_installed),
        )
        return
    }
    val pinned = remember(visible, pinnedIds) { visible.filter { it.sourceId in pinnedIds } }
    val unpinnedByLang = remember(visible, pinnedIds) {
        visible.filter { it.sourceId !in pinnedIds }
            .groupBy { it.lang.trim() }
            .entries
            .sortedWith(
                compareBy<Map.Entry<String, List<BrowseSourceItem>>>(
                    { languageSortRank(it.key) },
                    { languageDisplayName(it.key).lowercase() },
                ),
            )
    }

    val pinnedKeys = remember(pinned) { pinned.uniqueKeys { "p_${it.isAnime}_${it.isNovel}_${it.sourceId}" } }
    val pinnedTitle = stringResource(R.string.ext_pinned_sources)
    val otherTitle = stringResource(R.string.other)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 104.dp, top = 6.dp),
    ) {
        if (pinned.isNotEmpty()) {
            item(key = "hdr_pinned") { SectionHeader(pinnedTitle) }
            itemsIndexed(pinned, key = { i, _ -> pinnedKeys[i] }) { _, src ->
                SourceRow(src, pinned = true, onOpenSource = onOpenSource, onTogglePin = { onTogglePin(src.sourceId) })
            }
        }
        unpinnedByLang.forEach { (langKey, groupSources) ->
            val hdrTitle = if (langKey.isBlank()) otherTitle else languageDisplayName(langKey)
            val groupKeys = groupSources.uniqueKeys { "g_${langKey}_${it.isAnime}_${it.isNovel}_${it.sourceId}" }
            item(key = "hdr_lang_$langKey") { SectionHeader(hdrTitle) }
            itemsIndexed(groupSources, key = { i, _ -> groupKeys[i] }) { _, src ->
                SourceRow(src, pinned = false, onOpenSource = onOpenSource, onTogglePin = { onTogglePin(src.sourceId) })
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

@Composable
private fun SourceRowIcon(src: BrowseSourceItem) {
    if (src.icon != null) {
        AndroidView(
            factory = { ctx -> ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
            update = { iv -> iv.setImageDrawable(src.icon) },
            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)),
        )
    } else if (!src.iconUrl.isNullOrBlank()) {
        NetworkImage(src.iconUrl, Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)))
    } else {
        Icon(painterResource(R.drawable.ic_extension), null, modifier = Modifier.size(34.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SourceRow(
    src: BrowseSourceItem,
    pinned: Boolean,
    onOpenSource: (BrowseSourceItem, startLatest: Boolean) -> Unit,
    onTogglePin: () -> Unit,
) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    val rawSource: Any? = src.mangaSource ?: src.animeSource
    val supportsWebView = ani.dantotsu.others.webview.CookieCatcher.resolveSourceHomeUrl(rawSource) != null
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .combinedClickable(
                    onClick = { onOpenSource(src, false) },
                    onLongClick = { if (supportsWebView) menuOpen = true },
                ),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SourceRowIcon(src)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = src.name,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val kindLabel = when {
                        src.isAnime -> stringResource(R.string.anime)
                        src.isNovel -> stringResource(R.string.novel)
                        else -> stringResource(R.string.manga)
                    }
                    Text(
                        text = listOf(languageDisplayName(src.lang), kindLabel).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = PoppinsFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (src.supportsLatest) {
                    TextButton(onClick = { onOpenSource(src, true) }) {
                        Text(stringResource(R.string.ext_latest), fontFamily = PoppinsFamily)
                    }
                }
                IconButton(onClick = onTogglePin) {
                    Icon(
                        painterResource(if (pinned) R.drawable.ic_round_star_24 else R.drawable.ic_round_star_border_24),
                        contentDescription = null,
                        tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            if (supportsWebView) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.open_website), fontFamily = PoppinsFamily) },
                    onClick = {
                        menuOpen = false
                        ani.dantotsu.others.webview.CookieCatcher.openSourceWebView(context, rawSource)
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(if (pinned) R.string.ext_unpin_source else R.string.ext_pin_source), fontFamily = PoppinsFamily) },
                onClick = { menuOpen = false; onTogglePin() },
            )
        }
    }
}

@Composable
private fun MigrateSourcesView(
    entries: List<LibraryEntry>,
    allSources: List<BrowseSourceItem>,
    onAutoMigrate: () -> Unit,
    onMigrateEntry: (LibraryEntry, BrowseSourceItem, SManga) -> Unit,
) {
    val groupedBySource = remember(entries) { entries.filter { it.favorite && !it.isAnime }.groupBy { it.sourceId } }
    var activeEntryToMigrate by remember { mutableStateOf<LibraryEntry?>(null) }
    var bulkSourceGroup by remember { mutableStateOf<List<LibraryEntry>?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.ext_migrate_desc),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = PoppinsFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = onAutoMigrate) {
                Text(stringResource(R.string.ext_auto_migrate), fontFamily = PoppinsFamily)
            }
        }
        if (groupedBySource.isEmpty()) {
            EmptyStateMessage(R.drawable.ic_round_sync_24, stringResource(R.string.ext_library_empty))
        } else {
            val sourceGroups = groupedBySource.entries.toList()
            val groupKeys = remember(sourceGroups) { sourceGroups.uniqueKeys { it.key } }
            LazyColumn(contentPadding = PaddingValues(bottom = 104.dp)) {
                itemsIndexed(sourceGroups, key = { i, _ -> groupKeys[i] }) { _, (_, list) ->
                    val sourceName = list.firstOrNull()?.sourceName.orEmpty()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "$sourceName (${list.size})",
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { bulkSourceGroup = list }) {
                            Text(stringResource(R.string.ext_migrate_all), fontFamily = PoppinsFamily)
                        }
                    }
                    list.forEach { entry ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 3.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { activeEntryToMigrate = entry },
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                NetworkImage(entry.coverUrl, Modifier.size(width = 40.dp, height = 56.dp).clip(RoundedCornerShape(6.dp)))
                                Text(
                                    entry.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Medium),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedButton(onClick = { activeEntryToMigrate = entry }) {
                                    Text(stringResource(R.string.ext_migrate), fontFamily = PoppinsFamily)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    activeEntryToMigrate?.let { targetEntry ->
        SingleEntryMigrationDialog(
            entry = targetEntry,
            onMigrated = { activeEntryToMigrate = null },
            onDismiss = { activeEntryToMigrate = null },
        )
    }

    bulkSourceGroup?.let { groupList ->
        val first = groupList.firstOrNull()
        if (first != null) {
            BulkMigrationDialog(
                entries = groupList,
                isAnime = first.isAnime,
                excludeSourceId = first.sourceId,
                onCompleted = { bulkSourceGroup = null },
                onDismiss = { bulkSourceGroup = null },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GlobalSearchResultsView(
    results: List<GlobalSearchSourceResult>,
    inLibraryIds: Set<String>,
    onBackToSources: () -> Unit,
    onOpenEntry: (LibraryEntry, String?) -> Unit,
    onToggleLibrary: (LibraryEntry) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.ext_global_results, results.size),
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
            )
            TextButton(onClick = onBackToSources) {
                Text(stringResource(R.string.close), fontFamily = PoppinsFamily)
            }
        }
        if (results.isEmpty()) {
            EmptyStateMessage(R.drawable.ic_round_search_24, stringResource(R.string.no_results_found))
            return
        }
        val groupKeys = remember(results) { results.uniqueKeys { "${it.source.isAnime}_${it.source.sourceId}" } }
        LazyColumn(contentPadding = PaddingValues(bottom = 104.dp)) {
            itemsIndexed(results, key = { i, _ -> groupKeys[i] }) { _, group ->
                SectionHeader("${group.source.name} (${group.items.size})")
                val itemKeys = remember(group.items) { group.items.uniqueKeys { it.id } }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(group.items, key = { i, _ -> itemKeys[i] }) { _, item ->
                        val inLib = item.id in inLibraryIds
                        ExtensionCoverCard(
                            title = item.title,
                            coverUrl = item.coverUrl,
                            status = item.status,
                            ratingScore = item.ratingScore,
                            comfortable = true,
                            showTitle = true,
                            topStartTag = if (inLib) stringResource(R.string.ext_in_library) else null,
                            modifier = Modifier.width(106.dp),
                            onClick = { onOpenEntry(item, group.deeplinkChapters[item.id]) },
                            onLongClick = { onToggleLibrary(item) },
                            onAddClick = { onToggleLibrary(item) },
                        )
                    }
                }
            }
        }
    }
}

private suspend fun runGlobalSearchOrDeeplink(
    context: Context,
    query: String,
    sources: List<BrowseSourceItem>,
): List<GlobalSearchSourceResult> = withContext(Dispatchers.IO) {
    val isUrl = query.startsWith("http://", ignoreCase = true) || query.startsWith("https://", ignoreCase = true)
    val maxRank = contentRatingRank(AppInfo.getMaxContentRating())
    val novelPlugins by lazy {
        Injekt.get<NovelExtensionManager>().lnReaderManager.installedPluginsFlow.value.associateBy { it.id }
    }
    val sem = Semaphore(4)
    coroutineScope {
        sources.map { src ->
            async {
                sem.withPermit {
                    runCatching {
                        val deeplinks = mutableMapOf<String, String>()
                        val entries = when {
                            isUrl && src.mangaSource != null -> resolveUrlAsEntries(src, src.mangaSource, query, deeplinks)
                            src.isNovel && src.novelPluginId != null -> {
                                val plugin = novelPlugins[src.novelPluginId] ?: return@runCatching null
                                LnReaderNovelParser(plugin).search(query).take(15).map { resp ->
                                    ExtensionLibraryStore.fromNovel(
                                        sourceId = src.sourceId,
                                        sourceName = src.name,
                                        sourceLang = src.lang,
                                        pluginId = plugin.id,
                                        title = resp.name,
                                        url = resp.link,
                                        coverUrl = resp.coverUrl.url,
                                    )
                                }
                            }
                            !src.isAnime && src.mangaSource != null -> {
                                src.mangaSource.getSearchManga(1, query, FilterList()).mangas
                                    .take(15)
                                    .filter { contentRatingRank(it.contentRating) <= maxRank }
                                    .map { m ->
                                        if (src.isNovel) {
                                            ExtensionLibraryStore.fromNovel(
                                                sourceId = src.sourceId,
                                                sourceName = src.name,
                                                sourceLang = src.lang,
                                                pluginId = null,
                                                title = m.title,
                                                url = m.url,
                                                coverUrl = m.thumbnail_url.orEmpty(),
                                                sManga = m,
                                            )
                                        } else {
                                            ExtensionLibraryStore.fromSManga(src.sourceId, src.name, src.lang, m)
                                        }
                                    }
                            }
                            src.isAnime && src.animeSource != null -> {
                                if (isUrl && src.animeSource is eu.kanade.tachiyomi.animesource.online.ResolvableAnimeSource) {
                                    resolveAnimeUrlAsEntries(src, src.animeSource, query)
                                } else {
                                    src.animeSource.getSearchAnime(1, query, AnimeFilterList()).animes
                                        .take(15)
                                        .map { ExtensionLibraryStore.fromSAnime(src.sourceId, src.name, src.lang, it) }
                                }
                            }
                            else -> emptyList()
                        }
                        if (entries.isNotEmpty()) GlobalSearchSourceResult(src, entries, deeplinks) else null
                    }.getOrNull()
                }
            }
        }.awaitAll().filterNotNull()
    }
}

private suspend fun resolveAnimeUrlAsEntries(
    src: BrowseSourceItem,
    animeSource: eu.kanade.tachiyomi.animesource.online.ResolvableAnimeSource,
    url: String,
): List<LibraryEntry> {
    val sAnime = when (animeSource.getUriType(url)) {
        eu.kanade.tachiyomi.animesource.online.UriType.Anime -> animeSource.getAnime(url)
        eu.kanade.tachiyomi.animesource.online.UriType.Episode -> animeSource.getEpisode(url)?.let { ep ->
            eu.kanade.tachiyomi.animesource.model.SAnime.create().apply {
                this.url = url
                title = ep.name
                thumbnail_url = ep.preview_url
            }
        }
        eu.kanade.tachiyomi.animesource.online.UriType.Unknown -> null
    } ?: return emptyList()
    return listOf(ExtensionLibraryStore.fromSAnime(src.sourceId, src.name, src.lang, sAnime))
}

private suspend fun resolveUrlAsEntries(
    src: BrowseSourceItem,
    mangaSource: CatalogueSource,
    url: String,
    deeplinksOut: MutableMap<String, String>,
): List<LibraryEntry> {
    var chapterUrl: String? = null
    val resolved: SManga? = when {
        mangaSource is ResolvableSource && mangaSource.isResolvable(url) -> {
            when (val res = mangaSource.resolve(url)) {
                is ResolvableSource.Resource.Manga -> {
                    chapterUrl = res.chapter?.url
                    res.manga
                }
                else -> null
            }
        }
        mangaSource is LegacyResolvableSource && mangaSource.getUriType(url) == UriType.Manga ->
            mangaSource.getManga(url)
        mangaSource is LegacyResolvableSource && mangaSource.getUriType(url) == UriType.Chapter -> {
            mangaSource.getChapter(url)?.let { ch ->
                chapterUrl = ch.url
                SManga.create().apply {
                    this.url = url
                    title = ch.name
                    thumbnail_url = ch.thumbnail?.url
                }
            }
        }
        else -> null
    }
    val entry = resolved?.let { ExtensionLibraryStore.fromSManga(src.sourceId, src.name, src.lang, it) }
    if (entry != null && !chapterUrl.isNullOrBlank()) {
        deeplinksOut[entry.id] = chapterUrl!!
    }
    return listOfNotNull(entry)
}

internal suspend fun toggleEntryLibrary(context: Context, entry: LibraryEntry): Boolean {
    return if (ExtensionLibraryStore.isInLibrary(entry)) {
        ExtensionLibraryStore.removeFromLibrary(setOf(entry.id))
        snackString(context.getString(R.string.ext_removed_from_library, entry.title))
        false
    } else {
        ExtensionLibraryStore.addOrUpdateEntry(entry, markFavorite = true)
        snackString(context.getString(R.string.ext_added_to_library, entry.title))
        true
    }
}
