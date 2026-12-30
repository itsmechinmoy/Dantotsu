package ani.dantotsu.extensions.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.itemsIndexed
import ani.dantotsu.ui.components.uniqueKeys
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.RadioButton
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import ani.dantotsu.R
import ani.dantotsu.connections.extensions.ExtensionLibraryStore
import ani.dantotsu.connections.extensions.LibraryDisplayMode
import ani.dantotsu.connections.extensions.LibraryEntry
import ani.dantotsu.connections.extensions.LibrarySortMode
import ani.dantotsu.settings.ServiceSwitcherDialog
import ani.dantotsu.settings.SettingsActivity
import ani.dantotsu.download.DownloadsManager
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * Mihon / Animiru-style Library tab: category tabs, unread badges, compact/comfortable/cover/list
 * display modes, filter & sort sheet, pull/tap sync, and multi-select bulk actions.
 */
class ExtensionLibraryFragment : Fragment() {

    var onNavigateToBrowse: (() -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = ComposeView(requireContext()).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            DantotsuTheme {
                ExtensionLibraryScreen(
                    onOpenBrowse = {
                        (activity as? ani.dantotsu.MainActivity)?.navigateToTabIndex(3)
                            ?: onNavigateToBrowse?.invoke()
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ExtensionLibraryScreen(onOpenBrowse: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { ExtensionLibraryStore.ensureLoaded(context) } }

    val snapshot by ExtensionLibraryStore.state.collectAsState()
    val corruptRecovered by ExtensionLibraryStore.corruptRecovered.collectAsState()
    var selectedCategoryIdx by rememberSaveable { mutableIntStateOf(0) }
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var filterUnreadOnly by rememberSaveable { mutableStateOf(false) }
    var filterStartedOnly by rememberSaveable { mutableStateOf(false) }
    var filterDownloadedOnly by rememberSaveable { mutableStateOf(false) }
    var statusFilter by rememberSaveable { mutableIntStateOf(-1) } // -1=All, else SManga status int
    var mediaTypeFilter by rememberSaveable { mutableIntStateOf(0) } // 0=All, 1=Manga, 2=Anime
    var showUnreadBadge by remember { mutableStateOf<Boolean>(PrefManager.getVal(PrefName.ExtShowUnreadBadge)) }
    var showDownloadedBadge by remember { mutableStateOf<Boolean>(PrefManager.getVal(PrefName.ExtShowDownloadedBadge)) }
    var showFilterDialog by remember { mutableStateOf(false) }
    var showCategoriesDialog by remember { mutableStateOf(false) }
    var showAssignCategoriesDialog by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var backupTitle by remember { mutableStateOf("") }
    var backupProgress by remember { mutableStateOf<ani.dantotsu.connections.extensions.TachibkBackupManager.BackupProgress?>(null) }

    val importBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        backupTitle = context.getString(R.string.ext_import_tachibk)
        backupProgress = ani.dantotsu.connections.extensions.TachibkBackupManager.BackupProgress(stage = "Reading backup...")
        scope.launch {
            try {
                runCatching {
                    ani.dantotsu.connections.extensions.TachibkBackupManager.importFromUri(context, uri) { p ->
                        scope.launch(Dispatchers.Main) { backupProgress = p }
                    }
                }.onSuccess { res ->
                    snackString(context.getString(R.string.ext_tachibk_imported, res.importedCount, res.createdCategories))
                }.onFailure {
                    snackString(context.getString(R.string.ext_tachibk_import_failed))
                }
            } finally {
                backupProgress = null
            }
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-tachibk")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        backupTitle = context.getString(R.string.ext_export_tachibk)
        backupProgress = ani.dantotsu.connections.extensions.TachibkBackupManager.BackupProgress(stage = "Preparing backup...")
        scope.launch {
            try {
                runCatching {
                    ani.dantotsu.connections.extensions.TachibkBackupManager.exportToUri(context, uri) { p ->
                        scope.launch(Dispatchers.Main) { backupProgress = p }
                    }
                }.onSuccess {
                    snackString(context.getString(R.string.ext_tachibk_exported))
                }.onFailure { err ->
                    snackString(err.message ?: context.getString(R.string.error))
                }
            } finally {
                backupProgress = null
            }
        }
    }

    val downloadCounts by produceState(initialValue = emptyMap<String, Int>(), snapshot.entries.size) {
        value = withContext(Dispatchers.IO) { computeDownloadCounts() }
    }
    val categories = snapshot.categories
    val activeCategory = categories.getOrNull(selectedCategoryIdx.coerceIn(0, (categories.size - 1).coerceAtLeast(0)))

    val filteredEntries = remember(
        snapshot.entries,
        activeCategory,
        searchQuery,
        filterUnreadOnly,
        filterStartedOnly,
        filterDownloadedOnly,
        statusFilter,
        mediaTypeFilter,
        snapshot.sortMode,
        snapshot.sortAscending,
        downloadCounts,
    ) {
        filterAndSortLibraryEntries(
            entries = snapshot.entries,
            categoryId = activeCategory?.id ?: 0,
            query = searchQuery,
            unreadOnly = filterUnreadOnly,
            startedOnly = filterStartedOnly,
            downloadedOnly = filterDownloadedOnly,
            statusFilter = statusFilter,
            mediaTypeFilter = mediaTypeFilter,
            downloadCounts = downloadCounts,
            sortMode = snapshot.sortMode,
            sortAscending = snapshot.sortAscending,
        )
    }

    Box(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Column(modifier = Modifier.fillMaxSize()) {
            LibraryHeaderBar(
                selectedIds = selectedIds,
                filteredEntries = filteredEntries,
                totalCount = snapshot.entries.size,
                searchVisible = searchVisible,
                searchQuery = searchQuery,
                refreshing = refreshing,
                onClearSelection = { selectedIds = emptySet() },
                onSelectAll = { selectedIds = filteredEntries.map { it.id }.toSet() },
                onSearchQueryChange = { searchQuery = it },
                onToggleSearch = {
                    searchVisible = !searchVisible
                    if (!searchVisible) searchQuery = ""
                },
                onOpenFilter = { showFilterDialog = true },
                onRefresh = {
                    scope.launch {
                        refreshing = true
                        val updated = ExtensionLibraryStore.refreshLibrary(activeCategory?.id)
                        refreshing = false
                        snackString(context.getString(R.string.ext_library_updated_count, updated))
                    }
                },
                onManageCategories = { showCategoriesDialog = true },
                onAutoMigrate = {
                    scope.launch {
                        val moved = ExtensionLibraryStore.runAutoMigrators()
                        snackString(context.getString(R.string.ext_auto_migrated_count, moved))
                    }
                },
                onImportBackup = { importBackupLauncher.launch(arrayOf("*/*")) },
                onExportBackup = {
                    val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                    exportBackupLauncher.launch("dantotsu_$date.tachibk")
                },
            )

            if (corruptRecovered) {
                CorruptLibraryWarningBanner(
                    onDismiss = { ExtensionLibraryStore.dismissCorruptNotice() },
                )
            }

            if (refreshing) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

            LibraryCategoryTabs(
                categories = categories,
                entries = snapshot.entries,
                selectedIdx = selectedCategoryIdx,
                onSelect = { selectedCategoryIdx = it },
            )

            LibraryScreenBody(
                entries = filteredEntries,
                totalCount = snapshot.entries.size,
                displayMode = snapshot.displayMode,
                selectedIds = selectedIds,
                showUnreadBadge = showUnreadBadge,
                showDownloadedBadge = showDownloadedBadge,
                downloadCounts = downloadCounts,
                onOpenBrowse = onOpenBrowse,
                onClickEntry = { entry ->
                    if (selectedIds.isNotEmpty()) {
                        selectedIds = if (entry.id in selectedIds) selectedIds - entry.id else selectedIds + entry.id
                    } else {
                        openExtensionMediaDetails(context, entry)
                    }
                },
                onLongClickEntry = { entry ->
                    selectedIds = if (entry.id in selectedIds) selectedIds - entry.id else selectedIds + entry.id
                },
            )
        }

        LibrarySelectionBar(
            visible = selectedIds.isNotEmpty(),
            modifier = Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = 84.dp),
            onCategories = { showAssignCategoriesDialog = true },
            onMarkRead = {
                scope.launch {
                    ExtensionLibraryStore.markEntriesRead(selectedIds, read = true)
                    selectedIds = emptySet()
                }
            },
            onDelete = {
                scope.launch {
                    ExtensionLibraryStore.removeFromLibrary(selectedIds)
                    selectedIds = emptySet()
                }
            },
        )
    }

    LibraryDialogsHost(
        showFilterDialog = showFilterDialog,
        showCategoriesDialog = showCategoriesDialog,
        showAssignCategoriesDialog = showAssignCategoriesDialog,
        snapshot = snapshot,
        selectedIds = selectedIds,
        unreadOnly = filterUnreadOnly,
        startedOnly = filterStartedOnly,
        downloadedOnly = filterDownloadedOnly,
        statusFilter = statusFilter,
        mediaTypeFilter = mediaTypeFilter,
        showUnreadBadge = showUnreadBadge,
        showDownloadedBadge = showDownloadedBadge,
        onUnreadChange = { filterUnreadOnly = it },
        onStartedChange = { filterStartedOnly = it },
        onDownloadedChange = { filterDownloadedOnly = it },
        onStatusChange = { statusFilter = it },
        onMediaTypeChange = { mediaTypeFilter = it },
        onToggleUnreadBadge = { v -> showUnreadBadge = v; PrefManager.setVal(PrefName.ExtShowUnreadBadge, v) },
        onToggleDownloadedBadge = { v -> showDownloadedBadge = v; PrefManager.setVal(PrefName.ExtShowDownloadedBadge, v) },
        onUpdatePrefs = { mode, sort, asc -> scope.launch { ExtensionLibraryStore.updateViewPrefs(mode, sort, asc) } },
        onDismissFilter = { showFilterDialog = false },
        onDismissCategories = { showCategoriesDialog = false },
        onClearAssign = { selectedIds = emptySet(); showAssignCategoriesDialog = false },
        onDismissAssign = { showAssignCategoriesDialog = false },
    )
    backupProgress?.let { prog ->
        ani.dantotsu.ui.components.BackupProgressAlert(
            title = backupTitle,
            state = ani.dantotsu.ui.components.BackupProgressState(
                processed = prog.processed,
                total = prog.total,
                stage = prog.stage,
            ),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryCategoryTabs(
    categories: List<ani.dantotsu.connections.extensions.LibraryCategory>,
    entries: List<LibraryEntry>,
    selectedIdx: Int,
    onSelect: (Int) -> Unit,
) {
    if (categories.size <= 1) return
    PrimaryScrollableTabRow(
        selectedTabIndex = selectedIdx.coerceIn(0, categories.lastIndex),
        edgePadding = 12.dp,
    ) {
        categories.forEachIndexed { index, cat ->
            val catCount = if (cat.id == 0) entries.size else entries.count { cat.id in it.categoryIds }
            Tab(
                selected = selectedIdx == index,
                onClick = { onSelect(index) },
                text = { Text("${cat.name} ($catCount)", fontFamily = PoppinsFamily) },
            )
        }
    }
}

@Composable
private fun LibraryScreenBody(
    entries: List<LibraryEntry>,
    totalCount: Int,
    displayMode: LibraryDisplayMode,
    selectedIds: Set<String>,
    showUnreadBadge: Boolean,
    showDownloadedBadge: Boolean,
    downloadCounts: Map<String, Int>,
    onOpenBrowse: () -> Unit,
    onClickEntry: (LibraryEntry) -> Unit,
    onLongClickEntry: (LibraryEntry) -> Unit,
) {
    if (entries.isEmpty()) {
        EmptyStateMessage(
            iconRes = R.drawable.ic_round_video_library_24,
            message = if (totalCount == 0) stringResource(R.string.ext_library_empty) else stringResource(R.string.ext_library_no_match),
            ctaLabel = if (totalCount == 0) stringResource(R.string.ext_browse_sources) else null,
            onCta = if (totalCount == 0) onOpenBrowse else null,
        )
    } else {
        LibraryEntriesCollection(
            entries = entries,
            displayMode = displayMode,
            selectedIds = selectedIds,
            showUnreadBadge = showUnreadBadge,
            showDownloadedBadge = showDownloadedBadge,
            downloadCounts = downloadCounts,
            onClickEntry = onClickEntry,
            onLongClickEntry = onLongClickEntry,
        )
    }
}

@Composable
private fun LibraryDialogsHost(
    showFilterDialog: Boolean,
    showCategoriesDialog: Boolean,
    showAssignCategoriesDialog: Boolean,
    snapshot: ani.dantotsu.connections.extensions.ExtensionLibrarySnapshot,
    selectedIds: Set<String>,
    unreadOnly: Boolean,
    startedOnly: Boolean,
    downloadedOnly: Boolean,
    statusFilter: Int,
    mediaTypeFilter: Int,
    showUnreadBadge: Boolean,
    showDownloadedBadge: Boolean,
    onUnreadChange: (Boolean) -> Unit,
    onStartedChange: (Boolean) -> Unit,
    onDownloadedChange: (Boolean) -> Unit,
    onStatusChange: (Int) -> Unit,
    onMediaTypeChange: (Int) -> Unit,
    onToggleUnreadBadge: (Boolean) -> Unit,
    onToggleDownloadedBadge: (Boolean) -> Unit,
    onUpdatePrefs: (LibraryDisplayMode?, LibrarySortMode?, Boolean?) -> Unit,
    onDismissFilter: () -> Unit,
    onDismissCategories: () -> Unit,
    onClearAssign: () -> Unit,
    onDismissAssign: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    if (showFilterDialog) {
        LibraryFilterDialog(
            displayMode = snapshot.displayMode,
            sortMode = snapshot.sortMode,
            sortAscending = snapshot.sortAscending,
            unreadOnly = unreadOnly,
            startedOnly = startedOnly,
            downloadedOnly = downloadedOnly,
            statusFilter = statusFilter,
            mediaTypeFilter = mediaTypeFilter,
            showUnreadBadge = showUnreadBadge,
            showDownloadedBadge = showDownloadedBadge,
            onUnreadChange = onUnreadChange,
            onStartedChange = onStartedChange,
            onDownloadedChange = onDownloadedChange,
            onStatusChange = onStatusChange,
            onMediaTypeChange = onMediaTypeChange,
            onToggleUnreadBadge = onToggleUnreadBadge,
            onToggleDownloadedBadge = onToggleDownloadedBadge,
            onUpdatePrefs = onUpdatePrefs,
            onDismiss = onDismissFilter,
        )
    }
    if (showCategoriesDialog) {
        ManageCategoriesDialog(
            categories = snapshot.categories,
            onAdd = { name -> scope.launch { ExtensionLibraryStore.addCategory(name) } },
            onRename = { id, name -> scope.launch { ExtensionLibraryStore.renameCategory(id, name) } },
            onDelete = { id -> scope.launch { ExtensionLibraryStore.deleteCategory(id) } },
            onDismiss = onDismissCategories,
        )
    }
    if (showAssignCategoriesDialog) {
        LaunchedEffect(showAssignCategoriesDialog) {
            val currentCats = snapshot.entries.firstOrNull { it.id in selectedIds }?.categoryIds.orEmpty()
            showAssignCategoriesDialog(
                context = context,
                scope = scope,
                categories = snapshot.categories,
                entryIds = selectedIds,
                initialSelected = currentCats,
                onApplied = onClearAssign,
            )
            onDismissAssign()
        }
    }
}

private fun computeDownloadCounts(): Map<String, Int> {
    val dm = runCatching { Injekt.get<DownloadsManager>() }.getOrNull() ?: return emptyMap()
    val counts = HashMap<String, Int>()
    dm.mangaDownloadedTypes.forEach { dt ->
        val key = "false::${dt.titleName.lowercase()}"
        counts[key] = (counts[key] ?: 0) + 1
    }
    dm.animeDownloadedTypes.forEach { dt ->
        val key = "true::${dt.titleName.lowercase()}"
        counts[key] = (counts[key] ?: 0) + 1
    }
    return counts
}

private fun downloadCountFor(entry: LibraryEntry, downloadCounts: Map<String, Int>): Int =
    downloadCounts["${entry.isAnime}::${entry.title.lowercase()}"] ?: 0

private fun filterAndSortLibraryEntries(
    entries: List<LibraryEntry>,
    categoryId: Int,
    query: String,
    unreadOnly: Boolean,
    startedOnly: Boolean,
    downloadedOnly: Boolean,
    statusFilter: Int,
    mediaTypeFilter: Int,
    downloadCounts: Map<String, Int>,
    sortMode: LibrarySortMode,
    sortAscending: Boolean,
): List<LibraryEntry> {
    val q = query.trim().lowercase()
    val filtered = entries.filter { entry ->
        matchesLibraryEntry(entry, categoryId, q, unreadOnly, startedOnly, downloadedOnly, statusFilter, mediaTypeFilter, downloadCounts)
    }
    val comparator = librarySortComparator(sortMode)
    val sorted = filtered.sortedWith(comparator)
    return if (sortAscending) sorted else sorted.reversed()
}

private fun matchesLibraryEntry(
    entry: LibraryEntry,
    categoryId: Int,
    queryLower: String,
    unreadOnly: Boolean,
    startedOnly: Boolean,
    downloadedOnly: Boolean,
    statusFilter: Int,
    mediaTypeFilter: Int,
    downloadCounts: Map<String, Int>,
): Boolean {
    val basicOk = entry.favorite &&
        (categoryId == 0 || categoryId in entry.categoryIds) &&
        matchesLibraryFlags(entry, unreadOnly, startedOnly, downloadedOnly, statusFilter, downloadCounts)
    return basicOk && matchesQueryAndType(entry, queryLower, mediaTypeFilter)
}

private fun matchesLibraryFlags(
    entry: LibraryEntry,
    unreadOnly: Boolean,
    startedOnly: Boolean,
    downloadedOnly: Boolean,
    statusFilter: Int,
    downloadCounts: Map<String, Int>,
): Boolean {
    if (unreadOnly && entry.unreadCount <= 0) return false
    if (startedOnly && entry.lastReadAt <= 0L) return false
    if (downloadedOnly && downloadCountFor(entry, downloadCounts) <= 0) return false
    return statusFilter == -1 || entry.status == statusFilter
}

private fun matchesQueryAndType(
    entry: LibraryEntry,
    queryLower: String,
    mediaTypeFilter: Int,
): Boolean {
    val queryOk = queryLower.isEmpty() ||
        entry.title.lowercase().contains(queryLower) ||
        entry.sourceName.lowercase().contains(queryLower)
    if (!queryOk) return false
    return when (mediaTypeFilter) {
        1 -> !entry.isAnime
        2 -> entry.isAnime
        else -> true
    }
}

private fun librarySortComparator(sortMode: LibrarySortMode): Comparator<LibraryEntry> = when (sortMode) {
    LibrarySortMode.Alphabetical -> compareBy { it.title.lowercase() }
    LibrarySortMode.LastRead -> compareBy { it.lastReadAt }
    LibrarySortMode.LastUpdated -> compareBy { it.lastUpdatedAt }
    LibrarySortMode.UnreadCount -> compareBy { it.unreadCount }
    LibrarySortMode.TotalChapters -> compareBy { it.chapters.size }
    LibrarySortMode.DateAdded -> compareBy { it.addedAt }
}

@Composable
private fun LibraryHeaderBar(
    selectedIds: Set<String>,
    filteredEntries: List<LibraryEntry>,
    totalCount: Int,
    searchVisible: Boolean,
    searchQuery: String,
    refreshing: Boolean,
    onClearSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onOpenFilter: () -> Unit,
    onRefresh: () -> Unit,
    onManageCategories: () -> Unit,
    onAutoMigrate: () -> Unit,
    onImportBackup: () -> Unit,
    onExportBackup: () -> Unit,
) {
    var showOverflowMenu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    if (selectedIds.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClearSelection) {
                Icon(painterResource(R.drawable.ic_round_close_24), contentDescription = null)
            }
            Text(
                text = "${selectedIds.size}",
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onSelectAll) {
                Icon(painterResource(R.drawable.ic_round_select_all_24), contentDescription = stringResource(R.string.select_all))
            }
        }
        return
    }
    MihonHeaderBar(
        title = stringResource(R.string.ext_library),
        countBadge = totalCount,
        searchVisible = searchVisible,
        searchQuery = searchQuery,
        onSearchQueryChange = onSearchQueryChange,
        onToggleSearch = onToggleSearch,
    ) {
        IconButton(onClick = onOpenFilter) {
            Icon(painterResource(R.drawable.ic_round_filter_list_24), contentDescription = stringResource(R.string.filter))
        }
        IconButton(enabled = !refreshing, onClick = onRefresh) {
            Icon(painterResource(R.drawable.ic_round_refresh_24), contentDescription = stringResource(R.string.refresh))
        }
        Box {
            IconButton(onClick = { showOverflowMenu = true }) {
                Icon(painterResource(R.drawable.ic_round_more_vert_24), contentDescription = null)
            }
            DropdownMenu(
                expanded = showOverflowMenu,
                onDismissRequest = { showOverflowMenu = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                if (filteredEntries.isNotEmpty()) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.select_all), fontFamily = PoppinsFamily) },
                        onClick = { showOverflowMenu = false; onSelectAll() },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ext_manage_categories), fontFamily = PoppinsFamily) },
                    onClick = { showOverflowMenu = false; onManageCategories() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ext_run_auto_migrator), fontFamily = PoppinsFamily) },
                    onClick = { showOverflowMenu = false; onAutoMigrate() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ext_import_tachibk), fontFamily = PoppinsFamily) },
                    onClick = { showOverflowMenu = false; onImportBackup() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ext_export_tachibk), fontFamily = PoppinsFamily) },
                    onClick = { showOverflowMenu = false; onExportBackup() },
                )
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.switch_service), fontFamily = PoppinsFamily) },
                    onClick = {
                        showOverflowMenu = false
                        context.findFragmentActivity()?.let { ServiceSwitcherDialog.show(it) }
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.settings), fontFamily = PoppinsFamily) },
                    onClick = {
                        showOverflowMenu = false
                        context.startActivity(Intent(context, SettingsActivity::class.java))
                    },
                )
            }
        }
    }
}

@Composable
private fun CorruptLibraryWarningBanner(
    onDismiss: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.ext_corrupt_library_warning),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = PoppinsFamily),
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close), fontFamily = PoppinsFamily)
            }
        }
    }
}

@Composable
private fun LibraryEntriesCollection(
    entries: List<LibraryEntry>,
    displayMode: LibraryDisplayMode,
    selectedIds: Set<String>,
    showUnreadBadge: Boolean,
    showDownloadedBadge: Boolean,
    downloadCounts: Map<String, Int>,
    onClickEntry: (LibraryEntry) -> Unit,
    onLongClickEntry: (LibraryEntry) -> Unit,
) {
    val itemKeys = remember(entries) { entries.uniqueKeys { it.id } }
    if (displayMode == LibraryDisplayMode.List) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 6.dp, bottom = 104.dp),
        ) {
            itemsIndexed(entries, key = { i, _ -> itemKeys[i] }) { _, entry ->
                MihonLibraryItemCard(
                    entry = entry,
                    displayMode = LibraryDisplayMode.List,
                    selected = entry.id in selectedIds,
                    showBadgeUnread = showUnreadBadge,
                    downloadCount = downloadCountFor(entry, downloadCounts),
                    showBadgeDownloaded = showDownloadedBadge,
                    onClick = { onClickEntry(entry) },
                    onLongClick = { onLongClickEntry(entry) },
                )
            }
        }
    } else {
        val isCompact = displayMode == LibraryDisplayMode.CompactGrid
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = if (isCompact) 96.dp else 114.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 104.dp),
            horizontalArrangement = Arrangement.spacedBy(if (isCompact) 6.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(if (isCompact) 8.dp else 12.dp),
        ) {
            itemsIndexed(entries, key = { i, _ -> itemKeys[i] }) { _, entry ->
                MihonLibraryItemCard(
                    entry = entry,
                    displayMode = displayMode,
                    selected = entry.id in selectedIds,
                    showBadgeUnread = showUnreadBadge,
                    downloadCount = downloadCountFor(entry, downloadCounts),
                    showBadgeDownloaded = showDownloadedBadge,
                    onClick = { onClickEntry(entry) },
                    onLongClick = { onLongClickEntry(entry) },
                )
            }
        }
    }
}

@Composable
private fun LibrarySelectionBar(
    visible: Boolean,
    modifier: Modifier,
    onCategories: () -> Unit,
    onMarkRead: () -> Unit,
    onDelete: () -> Unit,
) {
    AnimatedVisibility(visible = visible, modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            tonalElevation = 6.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(onClick = onCategories) {
                    Icon(painterResource(R.drawable.ic_round_collections_bookmark_24), contentDescription = stringResource(R.string.ext_set_categories))
                }
                IconButton(onClick = onMarkRead) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = stringResource(R.string.mark_as_read))
                }
                IconButton(onClick = onDelete) {
                    Icon(painterResource(R.drawable.ic_round_delete_24), contentDescription = stringResource(R.string.delete))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryFilterDialog(
    displayMode: LibraryDisplayMode,
    sortMode: LibrarySortMode,
    sortAscending: Boolean,
    unreadOnly: Boolean,
    startedOnly: Boolean,
    downloadedOnly: Boolean,
    statusFilter: Int,
    mediaTypeFilter: Int,
    showUnreadBadge: Boolean,
    showDownloadedBadge: Boolean,
    onUnreadChange: (Boolean) -> Unit,
    onStartedChange: (Boolean) -> Unit,
    onDownloadedChange: (Boolean) -> Unit,
    onStatusChange: (Int) -> Unit,
    onMediaTypeChange: (Int) -> Unit,
    onToggleUnreadBadge: (Boolean) -> Unit,
    onToggleDownloadedBadge: (Boolean) -> Unit,
    onUpdatePrefs: (LibraryDisplayMode?, LibrarySortMode?, Boolean?) -> Unit,
    onDismiss: () -> Unit,
) {
    ExtensionSheetDialog(onDismiss = onDismiss) {
        Text(
            text = stringResource(R.string.ext_library_display_filter),
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
        )
        Text(stringResource(R.string.filter), style = MaterialTheme.typography.labelLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(unreadOnly, { onUnreadChange(!unreadOnly) }, { Text(stringResource(R.string.unread), fontFamily = PoppinsFamily) })
            FilterChip(startedOnly, { onStartedChange(!startedOnly) }, { Text(stringResource(R.string.ext_started), fontFamily = PoppinsFamily) })
            FilterChip(downloadedOnly, { onDownloadedChange(!downloadedOnly) }, { Text(stringResource(R.string.downloaded), fontFamily = PoppinsFamily) })
            FilterChip(mediaTypeFilter == 0, { onMediaTypeChange(0) }, { Text(stringResource(R.string.all), fontFamily = PoppinsFamily) })
            FilterChip(mediaTypeFilter == 1, { onMediaTypeChange(1) }, { Text(stringResource(R.string.manga), fontFamily = PoppinsFamily) })
            FilterChip(mediaTypeFilter == 2, { onMediaTypeChange(2) }, { Text(stringResource(R.string.anime), fontFamily = PoppinsFamily) })
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val statuses = listOf(
                -1 to stringResource(R.string.all),
                SManga.ONGOING to stringResource(R.string.status_ongoing),
                SManga.COMPLETED to stringResource(R.string.status_completed),
                SManga.DROPPED to stringResource(R.string.status_dropped),
                SManga.UPCOMING to stringResource(R.string.status_upcoming),
            )
            statuses.forEach { (code, label) ->
                FilterChip(statusFilter == code, { onStatusChange(code) }, { Text(label, fontFamily = PoppinsFamily) })
            }
        }

        HorizontalDivider()
        Text(stringResource(R.string.layout), style = MaterialTheme.typography.labelLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            LibraryDisplayMode.entries.forEach { mode ->
                FilterChip(
                    selected = displayMode == mode,
                    onClick = { onUpdatePrefs(mode, null, null) },
                    label = {
                        val label = when (mode) {
                            LibraryDisplayMode.CompactGrid -> stringResource(R.string.ext_display_compact)
                            LibraryDisplayMode.ComfortableGrid -> stringResource(R.string.ext_display_comfortable)
                            LibraryDisplayMode.CoverOnlyGrid -> stringResource(R.string.ext_display_cover_only)
                            LibraryDisplayMode.List -> stringResource(R.string.list)
                        }
                        Text(label, fontFamily = PoppinsFamily)
                    },
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Checkbox(checked = showUnreadBadge, onCheckedChange = onToggleUnreadBadge)
                Text(stringResource(R.string.ext_badge_unread), fontFamily = PoppinsFamily, style = MaterialTheme.typography.bodySmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Checkbox(checked = showDownloadedBadge, onCheckedChange = onToggleDownloadedBadge)
                Text(stringResource(R.string.ext_badge_downloaded), fontFamily = PoppinsFamily, style = MaterialTheme.typography.bodySmall)
            }
        }

        HorizontalDivider()
        Text(stringResource(R.string.sort), style = MaterialTheme.typography.labelLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.primary)
        LibrarySortMode.entries.forEach { mode ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = sortMode == mode,
                    onClick = {
                        if (sortMode == mode) onUpdatePrefs(null, mode, !sortAscending)
                        else onUpdatePrefs(null, mode, sortAscending)
                    },
                )
                Spacer(Modifier.width(6.dp))
                val label = when (mode) {
                    LibrarySortMode.Alphabetical -> stringResource(R.string.ext_sort_alpha)
                    LibrarySortMode.LastRead -> stringResource(R.string.ext_sort_last_read)
                    LibrarySortMode.LastUpdated -> stringResource(R.string.ext_sort_last_updated)
                    LibrarySortMode.UnreadCount -> stringResource(R.string.ext_sort_unread)
                    LibrarySortMode.TotalChapters -> stringResource(R.string.ext_sort_total)
                    LibrarySortMode.DateAdded -> stringResource(R.string.ext_sort_date_added)
                }
                Text(label, fontFamily = PoppinsFamily, modifier = Modifier.weight(1f))
                if (sortMode == mode) {
                    Text(if (sortAscending) "↑" else "↓", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), fontFamily = PoppinsFamily) }
        }
    }
}
