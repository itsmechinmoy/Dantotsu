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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentManager
import ani.dantotsu.R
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
    var editingPair by remember { mutableStateOf<Pair<ExtensionTrackingService, BoundTracker>?>(null) }
    var busyService by remember { mutableStateOf<ExtensionTrackingService?>(null) }
    val failedText = stringResource(R.string.ext_track_sync_failed)
    val savedText = stringResource(R.string.ext_track_updated)

    SheetSurface {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.ext_trackers_heading),
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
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
                            editingPair = service to bound
                        } else {
                            scope.launch {
                                busyService = service
                                val prelinked = ExtensionTrackerBridge.resolvePrelinked(entry, service)
                                busyService = null
                                if (prelinked != null) {
                                    scope.launch { ExtensionLibraryStore.setBoundTracker(entry.id, prelinked) }
                                    editingPair = service to prelinked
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

    searchingService?.let { service ->
        TrackerSearchDialog(
            service = service,
            initialQuery = entry?.title ?: media.userPreferredName,
            isAnime = isAnime,
            onPick = { picked ->
                searchingService = null
                scope.launch {
                    busyService = service
                    val hydrated = ExtensionTrackerBridge.hydrateTracker(picked, isAnime)
                    busyService = null
                    editingPair = service to hydrated
                }
            },
            onDismiss = { searchingService = null },
        )
    }

    editingPair?.let { (service, tracker) ->
        TrackerEditDialog(
            service = service,
            tracker = tracker,
            isAnime = isAnime,
            onSave = { updated ->
                scope.launch {
                    val ok = onSync(updated)
                    snackString(if (ok) savedText else failedText)
                    if (ok) editingPair = null
                }
            },
            onUnlink = {
                scope.launch {
                    onUnlink(tracker)
                    editingPair = null
                }
            },
            onRemoveRemote = {
                scope.launch {
                    val ok = onRemoveRemote(tracker)
                    snackString(if (ok) savedText else failedText)
                    if (ok) editingPair = null
                }
            },
            onDismiss = { editingPair = null },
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(service.labelRes), fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), fontFamily = PoppinsFamily) }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrackerEditDialog(
    service: ExtensionTrackingService,
    tracker: BoundTracker,
    isAnime: Boolean,
    onSave: (BoundTracker) -> Unit,
    onUnlink: () -> Unit,
    onRemoveRemote: () -> Unit,
    onDismiss: () -> Unit,
) {
    var status by remember(tracker) { mutableStateOf(tracker.status) }
    var progress by remember(tracker) { mutableIntStateOf(tracker.progress) }
    var scoreText by remember(tracker) { mutableStateOf(tracker.score?.toString().orEmpty()) }
    var confirmRemoteDelete by remember { mutableStateOf(false) }
    val statuses = listOf("CURRENT", "PLANNING", "COMPLETED", "PAUSED", "DROPPED", "REPEATING")
    val progressLabel = if (isAnime) stringResource(R.string.episodes) else stringResource(R.string.chapters)

    if (confirmRemoteDelete) {
        AlertDialog(
            onDismissRequest = { confirmRemoteDelete = false },
            title = { Text(stringResource(service.labelRes), fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.delete_custom_list_confirm, tracker.title), fontFamily = PoppinsFamily) },
            confirmButton = {
                Button(onClick = {
                    confirmRemoteDelete = false
                    onRemoveRemote()
                }) { Text(stringResource(R.string.delete), fontFamily = PoppinsFamily) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoteDelete = false }) { Text(stringResource(R.string.cancel), fontFamily = PoppinsFamily) }
            },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(stringResource(service.labelRes), fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold)
                Text(tracker.title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsedScore = scoreText.toIntOrNull()?.coerceIn(0, 100) ?: 0
                    onSave(tracker.copy(status = status, progress = progress, score = parsedScore))
                },
            ) { Text(stringResource(R.string.save), fontFamily = PoppinsFamily) }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = onUnlink) { Text(stringResource(R.string.ext_track_unlink), fontFamily = PoppinsFamily) }
                TextButton(onClick = { confirmRemoteDelete = true }) { Text(stringResource(R.string.delete), fontFamily = PoppinsFamily) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), fontFamily = PoppinsFamily) }
            }
        },
    )
}
