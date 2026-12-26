package ani.dantotsu.extensions.ui

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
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
import ani.dantotsu.R
import ani.dantotsu.connections.extensions.ExtensionLibraryStore
import ani.dantotsu.connections.extensions.LibraryEntry
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.media.manga.contentRatingRank
import ani.dantotsu.media.manga.languageDisplayName
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.parsers.ExtensionSourceMigrator
import ani.dantotsu.settings.ExtensionsActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.uniqueKeys
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import eu.kanade.tachiyomi.AppInfo
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.ResolvableSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.UriType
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

/** Mihon / Animiru-style Browse tab with Sources (+ Global search & deeplinks), Extensions link, and Migrate. */
class ExtensionBrowseFragment : Fragment() {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = ComposeView(requireContext()).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            DantotsuTheme {
                ExtensionBrowseScreen()
            }
        }
    }
}

private data class BrowseSourceItem(
    val sourceId: Long,
    val name: String,
    val lang: String,
    val isAnime: Boolean,
    val supportsLatest: Boolean,
    val icon: Drawable?,
    val mangaSource: CatalogueSource? = null,
    val animeSource: AnimeCatalogueSource? = null,
)

private data class GlobalSearchSourceResult(
    val source: BrowseSourceItem,
    val items: List<LibraryEntry>,
    val deeplinkChapters: Map<String, String> = emptyMap(),
)

@Composable
private fun ExtensionBrowseScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { ExtensionLibraryStore.ensureLoaded(context) }

    val snapshot by ExtensionLibraryStore.state.collectAsState()
    val mangaExts by Injekt.get<MangaExtensionManager>().installedExtensionsFlow.collectAsState()
    val animeExts by Injekt.get<AnimeExtensionManager>().installedExtensionsFlow.collectAsState()

    var activeTab by rememberSaveable { mutableIntStateOf(0) }
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var searchingGlobal by remember { mutableStateOf(false) }
    var showBrowsePrefs by remember { mutableStateOf(false) }
    var maxRating by remember { mutableIntStateOf(PrefManager.getVal(PrefName.ExtMaxContentRating)) }
    var showRatingBadge by remember { mutableStateOf<Boolean>(PrefManager.getVal(PrefName.ExtShowContentRatingBadge)) }
    var hideInLibrary by remember { mutableStateOf<Boolean>(PrefManager.getVal(PrefName.ExtHideInLibrary)) }
    var globalResults by remember { mutableStateOf<List<GlobalSearchSourceResult>?>(null) }

    val allSources = remember(mangaExts, animeExts) {
        val mangaItems = mangaExts.flatMap { ext ->
            ext.sources.filterIsInstance<CatalogueSource>().map { src ->
                BrowseSourceItem(src.id, src.name, src.lang, isAnime = false, supportsLatest = src.supportsLatest, icon = ext.icon, mangaSource = src)
            }
        }
        val animeItems = animeExts.flatMap { ext ->
            ext.sources.filterIsInstance<AnimeCatalogueSource>().map { src ->
                BrowseSourceItem(src.id, src.name, src.lang, isAnime = true, supportsLatest = src.supportsLatest, icon = ext.icon, animeSource = src)
            }
        }
        (mangaItems + animeItems).sortedBy { it.name.lowercase() }
    }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        MihonHeaderBar(
            title = stringResource(R.string.ext_browse),
            searchVisible = searchVisible,
            searchQuery = searchQuery,
            onSearchQueryChange = {
                searchQuery = it
                if (it.isBlank()) globalResults = null
            },
            onSearchSubmit = { q ->
                val trimmed = q.trim()
                if (trimmed.isNotEmpty()) {
                    scope.launch {
                        searchingGlobal = true
                        globalResults = runGlobalSearchOrDeeplink(context, trimmed, allSources)
                        searchingGlobal = false
                    }
                }
            },
            onToggleSearch = {
                searchVisible = !searchVisible
                if (!searchVisible) {
                    searchQuery = ""
                    globalResults = null
                }
            },
        ) {
            IconButton(onClick = { showBrowsePrefs = true }) {
                Icon(painterResource(R.drawable.ic_round_settings_24), contentDescription = stringResource(R.string.ext_browse_settings))
            }
            IconButton(onClick = { context.startActivity(Intent(context, ExtensionsActivity::class.java)) }) {
                Icon(painterResource(R.drawable.ic_extension), contentDescription = stringResource(R.string.extension_settings))
            }
        }

        if (searchingGlobal) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        val shownGlobal = globalResults
        if (shownGlobal != null) {
            GlobalSearchResultsView(
                results = shownGlobal,
                inLibraryIds = snapshot.entries.mapTo(HashSet()) { it.id },
                onBackToSources = { globalResults = null },
                onOpenEntry = { entry, chapterUrl -> openExtensionMediaDetails(context, entry, chapterUrl) },
                onToggleLibrary = { entry ->
                    scope.launch { toggleEntryLibrary(context, entry) }
                },
            )
            return@Column
        }

        PrimaryTabRow(selectedTabIndex = activeTab) {
            Tab(activeTab == 0, { activeTab = 0 }, text = { Text(stringResource(R.string.ext_sources), fontFamily = PoppinsFamily) })
            Tab(activeTab == 1, { activeTab = 1 }, text = { Text(stringResource(R.string.extensions), fontFamily = PoppinsFamily) })
            Tab(activeTab == 2, { activeTab = 2 }, text = { Text(stringResource(R.string.ext_migrate), fontFamily = PoppinsFamily) })
        }

        when (activeTab) {
            0 -> SourcesListView(
                sources = allSources,
                pinnedIds = snapshot.pinnedSourceIds,
                onOpenSource = { src, startLatest ->
                    SourceCatalogActivity.launch(context, src.sourceId, src.isAnime, startLatest)
                },
                onTogglePin = { srcId ->
                    scope.launch { ExtensionLibraryStore.togglePinSource(srcId) }
                },
            )
            1 -> ExtensionsSummaryView(
                mangaCount = mangaExts.size,
                animeCount = animeExts.size,
                updatesCount = mangaExts.count { it.hasUpdate } + animeExts.count { it.hasUpdate },
                onOpenExtensions = { context.startActivity(Intent(context, ExtensionsActivity::class.java)) },
            )
            else -> MigrateSourcesView(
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
    }

    if (showBrowsePrefs) {
        BrowseSettingsDialog(
            maxRating = maxRating,
            showRatingBadge = showRatingBadge,
            hideInLibrary = hideInLibrary,
            onUpdateMaxRating = { v ->
                maxRating = v
                PrefManager.setVal(PrefName.ExtMaxContentRating, v)
            },
            onToggleRatingBadge = { v ->
                showRatingBadge = v
                PrefManager.setVal(PrefName.ExtShowContentRatingBadge, v)
            },
            onToggleHideInLibrary = { v ->
                hideInLibrary = v
                PrefManager.setVal(PrefName.ExtHideInLibrary, v)
            },
            onDismiss = { showBrowsePrefs = false },
        )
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ext_browse_settings), fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.ext_max_content_rating),
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
                )
                labels.forEach { (rank, label) ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onUpdateMaxRating(rank) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(selected = maxRating == rank, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Text(label, fontFamily = PoppinsFamily)
                    }
                }
                androidx.compose.material3.HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onToggleRatingBadge(!showRatingBadge) }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.Checkbox(checked = showRatingBadge, onCheckedChange = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.ext_show_rating_badge), fontFamily = PoppinsFamily)
                }
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onToggleHideInLibrary(!hideInLibrary) }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.Checkbox(checked = hideInLibrary, onCheckedChange = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.ext_hide_in_library), fontFamily = PoppinsFamily)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok), fontFamily = PoppinsFamily) }
        },
    )
}

@Composable
private fun SourcesListView(
    sources: List<BrowseSourceItem>,
    pinnedIds: Set<Long>,
    onOpenSource: (BrowseSourceItem, startLatest: Boolean) -> Unit,
    onTogglePin: (Long) -> Unit,
) {
    if (sources.isEmpty()) {
        EmptyStateMessage(
            iconRes = R.drawable.ic_extension,
            message = stringResource(R.string.ext_no_sources_installed),
        )
        return
    }
    val pinned = remember(sources, pinnedIds) { sources.filter { it.sourceId in pinnedIds } }
    val manga = remember(sources, pinnedIds) { sources.filter { !it.isAnime && it.sourceId !in pinnedIds } }
    val anime = remember(sources, pinnedIds) { sources.filter { it.isAnime && it.sourceId !in pinnedIds } }

    val pinnedKeys = remember(pinned) { pinned.uniqueKeys { "p_${it.isAnime}_${it.sourceId}" } }
    val mangaKeys = remember(manga) { manga.uniqueKeys { "m_${it.sourceId}" } }
    val animeKeys = remember(anime) { anime.uniqueKeys { "a_${it.sourceId}" } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 104.dp, top = 6.dp),
    ) {
        if (pinned.isNotEmpty()) {
            item(key = "hdr_pinned") { SectionHeader(stringResource(R.string.ext_pinned_sources)) }
            itemsIndexed(pinned, key = { i, _ -> pinnedKeys[i] }) { _, src ->
                SourceRow(src, pinned = true, onOpenSource = onOpenSource, onTogglePin = { onTogglePin(src.sourceId) })
            }
        }
        if (manga.isNotEmpty()) {
            item(key = "hdr_manga") { SectionHeader(stringResource(R.string.manga)) }
            itemsIndexed(manga, key = { i, _ -> mangaKeys[i] }) { _, src ->
                SourceRow(src, pinned = false, onOpenSource = onOpenSource, onTogglePin = { onTogglePin(src.sourceId) })
            }
        }
        if (anime.isNotEmpty()) {
            item(key = "hdr_anime") { SectionHeader(stringResource(R.string.anime)) }
            itemsIndexed(anime, key = { i, _ -> animeKeys[i] }) { _, src ->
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
private fun SourceRow(
    src: BrowseSourceItem,
    pinned: Boolean,
    onOpenSource: (BrowseSourceItem, startLatest: Boolean) -> Unit,
    onTogglePin: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onOpenSource(src, false) }
            .focusable(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AndroidView(
                factory = { ctx -> ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
                update = { iv -> iv.setImageDrawable(src.icon) },
                modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = src.name,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = listOf(languageDisplayName(src.lang), if (src.isAnime) stringResource(R.string.anime) else stringResource(R.string.manga)).joinToString(" · "),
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
}

@Composable
private fun ExtensionsSummaryView(
    mangaCount: Int,
    animeCount: Int,
    updatesCount: Int,
    onOpenExtensions: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(R.drawable.ic_extension), contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.ext_installed_summary, mangaCount, animeCount),
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground,
        )
        if (updatesCount > 0) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.ext_updates_available_count, updatesCount),
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = PoppinsFamily),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(18.dp))
        Button(onClick = onOpenExtensions) {
            Text(stringResource(R.string.ext_open_extensions_manager), fontFamily = PoppinsFamily)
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
    val groupedBySource = remember(entries) { entries.filter { !it.isAnime }.groupBy { it.sourceId } }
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
                                .clickable { activeEntryToMigrate = entry }
                                .focusable(),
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
                        Column(
                            modifier = Modifier
                                .width(106.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .combinedClickable(
                                    onClick = { onOpenEntry(item, group.deeplinkChapters[item.id]) },
                                    onLongClick = { onToggleLibrary(item) },
                                )
                                .focusable(),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(2f / 3f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            ) {
                                NetworkImage(item.coverUrl, Modifier.fillMaxSize())
                                if (inLib) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                                    ) {
                                        Text(
                                            stringResource(R.string.ext_in_library),
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                            Text(
                                item.title,
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = PoppinsFamily),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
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
    val sem = Semaphore(4)
    coroutineScope {
        sources.map { src ->
            async {
                sem.withPermit {
                    runCatching {
                        val deeplinks = mutableMapOf<String, String>()
                        val entries = when {
                            isUrl && src.mangaSource != null -> resolveUrlAsEntries(src, src.mangaSource, query, deeplinks)
                            !src.isAnime && src.mangaSource != null -> {
                                src.mangaSource.getSearchManga(1, query, FilterList()).mangas
                                    .take(15)
                                    .filter { contentRatingRank(it.contentRating) <= maxRank }
                                    .map { ExtensionLibraryStore.fromSManga(src.sourceId, src.name, src.lang, it) }
                            }
                            src.isAnime && src.animeSource != null -> {
                                src.animeSource.getSearchAnime(1, query, AnimeFilterList()).animes
                                    .take(15)
                                    .map { ExtensionLibraryStore.fromSAnime(src.sourceId, src.name, src.lang, it) }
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
    return if (ExtensionLibraryStore.isInLibrary(entry.isAnime, entry.sourceId, entry.url)) {
        ExtensionLibraryStore.removeFromLibrary(setOf(entry.id))
        snackString(context.getString(R.string.ext_removed_from_library, entry.title))
        false
    } else {
        ExtensionLibraryStore.addOrUpdateEntry(entry, markFavorite = true)
        snackString(context.getString(R.string.ext_added_to_library, entry.title))
        true
    }
}
