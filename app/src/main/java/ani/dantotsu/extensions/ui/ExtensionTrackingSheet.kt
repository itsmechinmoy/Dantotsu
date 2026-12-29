package ani.dantotsu.extensions.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentManager
import ani.dantotsu.R
import ani.dantotsu.util.customAlertDialog
import ani.dantotsu.connections.extensions.BoundTracker
import ani.dantotsu.connections.extensions.ExtensionLibraryStore
import ani.dantotsu.connections.extensions.ExtensionTrackerBridge
import ani.dantotsu.connections.extensions.ExtensionTrackingService
import ani.dantotsu.connections.extensions.LibraryEntry
import ani.dantotsu.media.Media
import ani.dantotsu.snackString
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.components.sheetScroller
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Mihon/Animiru-style multi-service tracking sheet for Extensions service entries.
 * Supports AniList, MyAnimeList, ComicK, and MangaBaka (manga/novel only).
 */
class ExtensionTrackingSheet : ComposeBottomSheetFragment() {

    var targetMedia: Media? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = requireContext().sheetScroller { Content() }

    @Composable
    override fun Content() {
        val m = targetMedia ?: run { dismissAllowingStateLoss(); return }
        val snap by ExtensionLibraryStore.state.collectAsState()
        val scope = rememberCoroutineScope()
        var resolvedId by remember { mutableStateOf<String?>(null) }

        LaunchedEffect(m.id) {
            withContext(Dispatchers.IO) { ExtensionLibraryStore.ensureLoaded(requireContext()) }
            val entry = ExtensionLibraryStore.findByMediaId(m.id) ?: ExtensionLibraryStore.ensureEntryForMedia(m)
            resolvedId = entry?.id
        }

        val entry = snap.entries.firstOrNull { it.mediaId == m.id || (resolvedId != null && it.id == resolvedId) }
        TrackingSheetContent(
            media = m,
            entry = entry,
            onSync = { tracker ->
                val e = entry ?: return@TrackingSheetContent false
                ExtensionTrackerBridge.pushUpdate(e, tracker)
            },
            onUnlink = { tracker ->
                val e = entry ?: return@TrackingSheetContent
                ExtensionTrackerBridge.unlinkLocal(e, tracker)
            },
            onRemoveRemote = { tracker ->
                val e = entry ?: return@TrackingSheetContent false
                ExtensionTrackerBridge.deleteFromService(e, tracker)
            },
        )
    }

    companion object {
        fun show(fm: FragmentManager, media: Media) {
            ExtensionTrackingSheet().apply { targetMedia = media }.show(fm, "ExtensionTrackingSheet")
        }
    }
}

@Composable
private fun TrackingSheetContent(
    media: Media,
    entry: LibraryEntry?,
    onSync: suspend (BoundTracker) -> Boolean,
    onUnlink: suspend (BoundTracker) -> Unit,
    onRemoveRemote: suspend (BoundTracker) -> Boolean,
) {
    val scope = rememberCoroutineScope()
    val isAnime = entry?.isAnime ?: (media.anime != null)
    val services = remember(isAnime) { ExtensionTrackingService.servicesFor(isAnime) }
    var searchingService by remember { mutableStateOf<ExtensionTrackingService?>(null) }
    var editingState by remember { mutableStateOf<Triple<ExtensionTrackingService, BoundTracker, Boolean>?>(null) }
    var busyService by remember { mutableStateOf<ExtensionTrackingService?>(null) }
    val failedText = stringResource(R.string.ext_track_sync_failed)
    val savedText = stringResource(R.string.ext_track_updated)

    SheetSurface {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.ext_trackers_heading),
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = entry?.title ?: media.userPreferredName,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = PoppinsFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                HorizontalDivider()

                services.forEach { service ->
                    val bound = entry?.boundTrackers?.firstOrNull { it.serviceId == service.id }
                    val loggedIn = ExtensionTrackerBridge.isLoggedIn(service)
                    TrackerServiceRow(
                        service = service,
                        loggedIn = loggedIn,
                        busy = busyService == service,
                        bound = bound,
                        onClick = {
                            if (entry == null || !loggedIn) return@TrackerServiceRow
                            if (bound != null) {
                                editingState = Triple(service, bound, false)
                            } else {
                                scope.launch {
                                    busyService = service
                                    val prelinked = ExtensionTrackerBridge.resolvePrelinked(entry, service)
                                    busyService = null
                                    if (prelinked != null) {
                                        scope.launch { ExtensionLibraryStore.setBoundTracker(entry.id, prelinked) }
                                        editingState = Triple(service, prelinked, false)
                                    } else {
                                        searchingService = service
                                    }
                                }
                            }
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    TrackingSheetDialogs(
        searchingService = searchingService,
        editingState = editingState,
        entryTitle = entry?.title ?: media.userPreferredName,
        isAnime = isAnime,
        savedText = savedText,
        failedText = failedText,
        onPickSearchResult = { service, picked ->
            searchingService = null
            scope.launch {
                busyService = service
                val hydration = ExtensionTrackerBridge.hydrateTracker(picked, isAnime)
                busyService = null
                editingState = Triple(service, hydration.tracker, !hydration.fetchedRemote)
            }
        },
        onDismissSearch = { searchingService = null },
        onEditDismiss = { editingState = null },
        onSync = onSync,
        onUnlink = onUnlink,
        onRemoveRemote = onRemoveRemote,
    )
}

@Composable
private fun TrackingSheetDialogs(
    searchingService: ExtensionTrackingService?,
    editingState: Triple<ExtensionTrackingService, BoundTracker, Boolean>?,
    entryTitle: String,
    isAnime: Boolean,
    savedText: String,
    failedText: String,
    onPickSearchResult: (ExtensionTrackingService, BoundTracker) -> Unit,
    onDismissSearch: () -> Unit,
    onEditDismiss: () -> Unit,
    onSync: suspend (BoundTracker) -> Boolean,
    onUnlink: suspend (BoundTracker) -> Unit,
    onRemoveRemote: suspend (BoundTracker) -> Boolean,
) {
    val scope = rememberCoroutineScope()
    searchingService?.let { service ->
        TrackerSearchDialog(
            service = service,
            initialQuery = entryTitle,
            isAnime = isAnime,
            onPick = { picked -> onPickSearchResult(service, picked) },
            onDismiss = onDismissSearch,
        )
    }

    editingState?.let { (service, tracker, hydrateWarning) ->
        TrackerEditDialog(
            service = service,
            tracker = tracker,
            isAnime = isAnime,
            hydrateWarning = hydrateWarning,
            onSave = { updated ->
                scope.launch {
                    val ok = onSync(updated)
                    snackString(if (ok) savedText else failedText)
                    if (ok) onEditDismiss()
                }
            },
            onUnlink = {
                scope.launch {
                    onUnlink(tracker)
                    onEditDismiss()
                }
            },
            onRemoveRemote = {
                scope.launch {
                    val ok = onRemoveRemote(tracker)
                    snackString(if (ok) savedText else failedText)
                    if (ok) onEditDismiss()
                }
            },
            onDismiss = onEditDismiss,
        )
    }
}

@Composable
private fun TrackerServiceRow(
    service: ExtensionTrackingService,
    loggedIn: Boolean,
    busy: Boolean,
    bound: BoundTracker?,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = loggedIn && !busy, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                painterResource(service.iconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(service.labelRes),
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
                )
                val subtitle = when {
                    !loggedIn -> stringResource(R.string.ext_track_not_logged_in)
                    bound == null -> stringResource(R.string.ext_track_tap_to_link)
                    else -> buildBoundSummary(bound)
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = PoppinsFamily),
                    color = if (bound != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            } else if (loggedIn) {
                Icon(
                    painterResource(if (bound != null) R.drawable.ic_round_edit_note_24 else R.drawable.ic_round_sync_24),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

private fun buildBoundSummary(bound: BoundTracker): String {
    val totalStr = bound.total?.takeIf { it > 0 }?.toString() ?: "?"
    val scorePart = bound.score?.takeIf { it > 0 }?.let { " ★$it" }.orEmpty()
    return "${bound.title} · ${bound.status} (${bound.progress}/$totalStr$scorePart)"
}

@Composable
private fun TrackerSearchDialog(
    service: ExtensionTrackingService,
    initialQuery: String,
    isAnime: Boolean,
    onPick: (BoundTracker) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(initialQuery) }
    var loading by remember { mutableStateOf(true) }
    var results by remember { mutableStateOf<List<BoundTracker>>(emptyList()) }

    fun runSearch() {
        scope.launch {
            loading = true
            results = ExtensionTrackerBridge.search(service, query, isAnime)
            loading = false
        }
    }

    LaunchedEffect(Unit) { runSearch() }

    ExtensionSheetDialog(onDismiss = onDismiss) {
        Text(
            text = stringResource(service.labelRes),
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = { runSearch() }) { Text(stringResource(R.string.search), fontFamily = PoppinsFamily) }
        }
        if (loading) {
            Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (results.isEmpty()) {
            Text(stringResource(R.string.no_results_found), fontFamily = PoppinsFamily)
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().height(260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(results) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onPick(item) }
                            .padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        NetworkImage(item.coverUrl.orEmpty(), Modifier.size(40.dp, 56.dp).clip(RoundedCornerShape(6.dp)))
                        Column(Modifier.weight(1f)) {
                            Text(item.title, fontFamily = PoppinsFamily, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("ID: ${item.remoteId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), fontFamily = PoppinsFamily) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrackerEditDialog(
    service: ExtensionTrackingService,
    tracker: BoundTracker,
    isAnime: Boolean,
    hydrateWarning: Boolean,
    onSave: (BoundTracker) -> Unit,
    onUnlink: () -> Unit,
    onRemoveRemote: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var status by remember(tracker) { mutableStateOf(tracker.status) }
    var progress by remember(tracker) { mutableIntStateOf(tracker.progress) }
    var scoreText by remember(tracker) { mutableStateOf(tracker.score?.toString().orEmpty()) }
    val statuses = listOf("CURRENT", "PLANNING", "COMPLETED", "PAUSED", "DROPPED", "REPEATING")
    val progressLabel = if (isAnime) stringResource(R.string.episodes) else stringResource(R.string.chapters)

    ExtensionSheetDialog(onDismiss = onDismiss) {
        Text(
            text = stringResource(service.labelRes),
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
        )
        Text(
            text = tracker.title,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = PoppinsFamily),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (hydrateWarning) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.ext_track_hydrate_failed),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = PoppinsFamily),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            statuses.forEach { st ->
                FilterChip(
                    selected = status == st,
                    onClick = { status = st },
                    label = { Text(st, fontFamily = PoppinsFamily) },
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(progressLabel, fontFamily = PoppinsFamily, modifier = Modifier.weight(1f))
            IconButton(onClick = { if (progress > 0) progress-- }) { Text("-", fontWeight = FontWeight.Bold) }
            Text("$progress / ${tracker.total?.takeIf { it > 0 } ?: "?"}", fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = { progress++ }) { Text("+", fontWeight = FontWeight.Bold) }
        }
        OutlinedTextField(
            value = scoreText,
            onValueChange = { scoreText = it.filter { ch -> ch.isDigit() } },
            label = { Text(stringResource(R.string.score), fontFamily = PoppinsFamily) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = onUnlink) { Text(stringResource(R.string.ext_track_unlink), fontFamily = PoppinsFamily) }
                TextButton(
                    onClick = {
                        context.customAlertDialog().apply {
                            setTitle(context.getString(service.labelRes))
                            setMessage(context.getString(R.string.delete_custom_list_confirm, tracker.title))
                            setPosButton(R.string.delete) { onRemoveRemote() }
                            setNegButton(R.string.cancel)
                            show()
                        }
                    },
                ) { Text(stringResource(R.string.delete), fontFamily = PoppinsFamily) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), fontFamily = PoppinsFamily) }
                Button(
                    onClick = {
                        val parsedScore = scoreText.toIntOrNull()?.coerceIn(0, 100) ?: 0
                        onSave(tracker.copy(status = status, progress = progress, score = parsedScore))
                    },
                ) { Text(stringResource(R.string.save), fontFamily = PoppinsFamily) }
            }
        }
    }
}

/**
 * List/Library editor sheet for Extension service entries, letting the user edit categories,
 * episode/chapter progress, or jump to remote trackers when tapping `Add to Library` / `In Library`.
 */
class ExtensionLibraryEditorSheet : ComposeBottomSheetFragment() {

    var targetMedia: Media? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = requireContext().sheetScroller { Content() }

    @Composable
    override fun Content() {
        val m = targetMedia ?: run { dismissAllowingStateLoss(); return }
        val snap by ExtensionLibraryStore.state.collectAsState()
        val entry = snap.entries.firstOrNull { it.mediaId == m.id }
        val isAnime = entry?.isAnime ?: (m.anime != null)
        val total = entry?.chapters?.size?.takeIf { it > 0 }
            ?: if (isAnime) m.anime?.totalEpisodes else m.manga?.totalChapters

        ExtensionLibraryEditorBody(
            media = m,
            entry = entry,
            categories = snap.categories,
            isAnime = isAnime,
            total = total,
            onOpenTrackers = {
                dismissAllowingStateLoss()
                ExtensionTrackingSheet.show(parentFragmentManager, m)
            },
            onDismiss = { dismissAllowingStateLoss() },
        )
    }

    companion object {
        fun show(fm: FragmentManager, media: Media) {
            if (fm.findFragmentByTag("ExtensionLibraryEditorSheet") != null) return
            ExtensionLibraryEditorSheet().apply { targetMedia = media }.show(fm, "ExtensionLibraryEditorSheet")
        }
    }
}

@Composable
private fun ExtensionLibraryEditorBody(
    media: Media,
    entry: LibraryEntry?,
    categories: List<ani.dantotsu.connections.extensions.LibraryCategory>,
    isAnime: Boolean,
    total: Int?,
    onOpenTrackers: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val inLibrary = entry?.favorite == true
    val initialProgress = remember(entry?.id) { entry?.chapters?.count { it.read } ?: 0 }
    var progress by remember(entry?.id) { mutableIntStateOf(initialProgress) }
    var selectedCats by remember(entry?.id, categories) {
        mutableStateOf(entry?.categoryIds?.takeIf { it.isNotEmpty() }?.toSet() ?: setOf(0))
    }
    val progressLabel = if (isAnime) stringResource(R.string.episodes) else stringResource(R.string.chapters)
    val trackCount = entry?.boundTrackers?.size ?: 0
    val trackLabel = if (trackCount > 0) stringResource(R.string.ext_track_count, trackCount) else stringResource(R.string.ext_track)

    SheetSurface {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = entry?.title ?: media.userPreferredName,
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                HorizontalDivider()
                EditorProgressStepper(
                    label = progressLabel,
                    progress = progress,
                    total = total,
                    onDecrement = { if (progress > 0) progress-- },
                    onIncrement = { if (total == null || total <= 0 || progress < total) progress++ },
                )
                EditorCategoryChips(
                    categories = categories,
                    selectedCats = selectedCats,
                    onToggle = { id ->
                        val next = if (id in selectedCats) selectedCats - id else selectedCats + id
                        selectedCats = if (next.isEmpty()) setOf(0) else next
                    },
                )
                OutlinedButton(onClick = onOpenTrackers, modifier = Modifier.fillMaxWidth()) {
                    Icon(painterResource(R.drawable.ic_round_sync_24), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(trackLabel, fontFamily = PoppinsFamily)
                }
                EditorActionsRow(
                    inLibrary = inLibrary,
                    entry = entry,
                    onRemove = { target ->
                        scope.launch {
                            ExtensionLibraryStore.removeFromLibrary(setOf(target.id))
                            snackString(context.getString(R.string.ext_removed_from_library, target.title))
                            onDismiss()
                        }
                    },
                    onDismiss = onDismiss,
                    onSave = {
                        scope.launch {
                            saveExtensionLibraryEditor(context, media, entry, selectedCats, progress, initialProgress, inLibrary)
                            onDismiss()
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun EditorProgressStepper(
    label: String,
    progress: Int,
    total: Int?,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, fontFamily = PoppinsFamily, modifier = Modifier.weight(1f))
        IconButton(onClick = onDecrement) { Text("-", fontWeight = FontWeight.Bold) }
        Text(
            text = "$progress / ${total?.takeIf { it > 0 } ?: "?"}",
            fontFamily = PoppinsFamily,
            fontWeight = FontWeight.SemiBold,
        )
        IconButton(onClick = onIncrement) { Text("+", fontWeight = FontWeight.Bold) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorCategoryChips(
    categories: List<ani.dantotsu.connections.extensions.LibraryCategory>,
    selectedCats: Set<Int>,
    onToggle: (Int) -> Unit,
) {
    Text(
        text = stringResource(R.string.ext_categories),
        style = MaterialTheme.typography.labelLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.primary,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        categories.forEach { cat ->
            FilterChip(
                selected = cat.id in selectedCats,
                onClick = { onToggle(cat.id) },
                label = { Text(cat.name, fontFamily = PoppinsFamily) },
            )
        }
    }
}

@Composable
private fun EditorActionsRow(
    inLibrary: Boolean,
    entry: LibraryEntry?,
    onRemove: (LibraryEntry) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (inLibrary && entry != null) {
            TextButton(onClick = { onRemove(entry) }) { Text(stringResource(R.string.delete), fontFamily = PoppinsFamily) }
        } else {
            Spacer(Modifier.width(1.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), fontFamily = PoppinsFamily) }
            Button(onClick = onSave) { Text(stringResource(R.string.save), fontFamily = PoppinsFamily) }
        }
    }
}

private suspend fun saveExtensionLibraryEditor(
    context: android.content.Context,
    media: Media,
    entry: LibraryEntry?,
    selectedCats: Set<Int>,
    progress: Int,
    initialProgress: Int,
    wasInLibrary: Boolean,
) {
    val saved = if (entry != null) {
        ExtensionLibraryStore.addOrUpdateEntry(entry, markFavorite = true)
    } else {
        ExtensionLibraryStore.ensureEntryForMedia(media)?.let {
            ExtensionLibraryStore.addOrUpdateEntry(it, markFavorite = true)
        }
    }
    if (saved == null) {
        snackString(context.getString(R.string.ext_library_open_after_load))
        return
    }
    ExtensionLibraryStore.setEntryCategories(setOf(saved.id), selectedCats.toList())
    if (progress != initialProgress) {
        ExtensionLibraryStore.setProgressCountByMedia(media, progress)
    }
    if (!wasInLibrary) {
        snackString(context.getString(R.string.ext_added_to_library, saved.title))
    }
}
