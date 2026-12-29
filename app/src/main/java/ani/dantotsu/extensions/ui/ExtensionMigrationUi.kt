package ani.dantotsu.extensions.ui

import android.widget.ImageView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.R
import ani.dantotsu.connections.extensions.ExtensionLibraryStore
import ani.dantotsu.connections.extensions.LibraryEntry
import ani.dantotsu.snackString
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.uniqueKeys
import ani.dantotsu.ui.theme.PoppinsFamily
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.SManga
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

data class MigrationSourceOption(
    val sourceId: Long,
    val sourceName: String,
    val isAnime: Boolean,
    val mangaSource: CatalogueSource? = null,
    val animeSource: AnimeCatalogueSource? = null,
)

private data class MigrationMatchCandidate(
    val entry: LibraryEntry,
    val mangaMatch: SManga? = null,
    val animeMatch: SAnime? = null,
    val matchTitle: String? = null,
    val matchCover: String? = null,
    val selected: Boolean = false,
)

fun installedMigrationSources(isAnime: Boolean, excludeSourceId: Long? = null): List<MigrationSourceOption> {
    return if (isAnime) {
        val exts = runCatching { Injekt.get<AnimeExtensionManager>().installedExtensionsFlow.value }.getOrDefault(emptyList())
        exts.flatMap { ext ->
            ext.sources.filterIsInstance<AnimeCatalogueSource>()
                .filter { it.id != excludeSourceId }
                .map { src -> MigrationSourceOption(src.id, src.name, true, animeSource = src) }
        }.sortedBy { it.sourceName.lowercase() }
    } else {
        val exts = runCatching { Injekt.get<MangaExtensionManager>().installedExtensionsFlow.value }.getOrDefault(emptyList())
        exts.flatMap { ext ->
            ext.sources.filterIsInstance<CatalogueSource>()
                .filter { it.id != excludeSourceId }
                .map { src -> MigrationSourceOption(src.id, src.name, false, mangaSource = src) }
        }.sortedBy { it.sourceName.lowercase() }
    }
}

private suspend fun findFirstMatch(entry: LibraryEntry, target: MigrationSourceOption): MigrationMatchCandidate = withContext(Dispatchers.IO) {
    if (entry.isAnime) {
        val src = target.animeSource ?: return@withContext MigrationMatchCandidate(entry)
        val first = runCatching { src.getSearchAnime(1, entry.title, AnimeFilterList()).animes.firstOrNull() }.getOrNull()
        MigrationMatchCandidate(
            entry = entry,
            animeMatch = first,
            matchTitle = first?.title,
            matchCover = first?.thumbnail_url,
            selected = first != null,
        )
    } else {
        val src = target.mangaSource ?: return@withContext MigrationMatchCandidate(entry)
        val first = runCatching { src.getSearchManga(1, entry.title, FilterList()).mangas.firstOrNull() }.getOrNull()
        MigrationMatchCandidate(
            entry = entry,
            mangaMatch = first,
            matchTitle = first?.title,
            matchCover = first?.thumbnail_url,
            selected = first != null,
        )
    }
}

@Composable
fun SingleEntryMigrationDialog(
    entry: LibraryEntry,
    onMigrated: (LibraryEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    BulkMigrationDialog(
        entries = listOf(entry),
        isAnime = entry.isAnime,
        excludeSourceId = entry.sourceId,
        title = stringResource(R.string.ext_migrate_entry),
        onCompleted = { migrated ->
            migrated.firstOrNull()?.let(onMigrated)
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

@Composable
fun BulkMigrationDialog(
    entries: List<LibraryEntry>,
    isAnime: Boolean,
    excludeSourceId: Long? = null,
    title: String = stringResource(R.string.ext_bulk_migrate),
    onCompleted: (List<LibraryEntry>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val targets = remember(isAnime, excludeSourceId) { installedMigrationSources(isAnime, excludeSourceId) }
    var chosenTarget by remember(targets) { mutableStateOf<MigrationSourceOption?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var migrating by remember { mutableStateOf(false) }
    var candidates by remember { mutableStateOf<List<MigrationMatchCandidate>>(emptyList()) }

    LaunchedEffect(chosenTarget) {
        val target = chosenTarget ?: return@LaunchedEffect
        scanning = true
        val sem = Semaphore(3)
        val found = coroutineScope {
            entries.map { entry ->
                async { sem.withPermit { findFirstMatch(entry, target) } }
            }.awaitAll()
        }
        candidates = found
        scanning = false
    }

    ExtensionSheetDialog(onDismiss = { if (!migrating) onDismiss() }) {
        Text(title, style = MaterialTheme.typography.titleLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold))
        when {
            targets.isEmpty() -> Text(stringResource(R.string.ext_no_migration_targets), fontFamily = PoppinsFamily)
            chosenTarget == null -> MigrationSourcePickerList(targets, entries.size) { chosenTarget = it }
            else -> MigrationCandidateList(
                targetName = chosenTarget?.sourceName.orEmpty(),
                loading = scanning || migrating,
                migrating = migrating,
                candidates = candidates,
                onToggle = { idx ->
                    candidates = candidates.mapIndexed { i, c -> if (i == idx) c.copy(selected = !c.selected) else c }
                },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (chosenTarget != null && !migrating) {
                TextButton(onClick = { chosenTarget = null; candidates = emptyList() }) {
                    Text(stringResource(R.string.back), fontFamily = PoppinsFamily)
                }
            }
            TextButton(enabled = !migrating, onClick = onDismiss) {
                Text(stringResource(R.string.cancel), fontFamily = PoppinsFamily)
            }
            BulkMigrationConfirmButton(
                chosenTarget = chosenTarget,
                candidates = candidates,
                busy = scanning || migrating,
                onMigrateStart = { migrating = true },
                onMigrateFinish = { migrated ->
                    migrating = false
                    snackString(context.getString(R.string.ext_migrated_count, migrated.size))
                    onCompleted(migrated)
                },
            )
        }
    }
}

@Composable
private fun MigrationSourcePickerList(
    targets: List<MigrationSourceOption>,
    entryCount: Int,
    onPick: (MigrationSourceOption) -> Unit,
) {
    Text(
        stringResource(R.string.ext_pick_target_source, entryCount),
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = PoppinsFamily),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        itemsIndexed(targets, key = { _, t -> t.sourceId }) { _, target ->
            val icon = rememberExtensionIcon(target.sourceId, target.isAnime)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onPick(target) }
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                RadioButton(selected = false, onClick = null)
                if (icon != null) {
                    AndroidView(
                        factory = { ctx -> ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
                        update = { iv -> iv.setImageDrawable(icon) },
                        modifier = Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)),
                    )
                } else {
                    Icon(
                        painterResource(R.drawable.ic_extension),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp),
                    )
                }
                Text(
                    text = target.sourceName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = PoppinsFamily),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun MigrationCandidateList(
    targetName: String,
    loading: Boolean,
    migrating: Boolean,
    candidates: List<MigrationMatchCandidate>,
    onToggle: (Int) -> Unit,
) {
    Text(
        text = stringResource(R.string.ext_migrating_to, targetName),
        style = MaterialTheme.typography.labelLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.primary,
    )
    if (loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    val candidateKeys = remember(candidates) { candidates.uniqueKeys { it.entry.id } }
    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(candidates, key = { i, _ -> candidateKeys[i] }) { idx, item ->
            val hasMatch = item.matchTitle != null
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = hasMatch && !migrating) { onToggle(idx) },
            ) {
                Row(
                    modifier = Modifier.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(checked = item.selected, enabled = hasMatch && !migrating, onCheckedChange = null)
                    NetworkImage(
                        url = item.matchCover ?: item.entry.coverUrl,
                        modifier = Modifier.size(width = 36.dp, height = 50.dp).clip(RoundedCornerShape(6.dp)),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.entry.title,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = item.matchTitle ?: stringResource(R.string.ext_migration_no_match),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = PoppinsFamily),
                            color = if (hasMatch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BulkMigrationConfirmButton(
    chosenTarget: MigrationSourceOption?,
    candidates: List<MigrationMatchCandidate>,
    busy: Boolean,
    onMigrateStart: () -> Unit,
    onMigrateFinish: (List<LibraryEntry>) -> Unit,
) {
    val target = chosenTarget ?: return
    val scope = rememberCoroutineScope()
    val selectedCount = candidates.count { it.selected && (it.mangaMatch != null || it.animeMatch != null) }
    Button(
        enabled = !busy && selectedCount > 0,
        onClick = {
            scope.launch {
                onMigrateStart()
                val migrated = candidates.filter { it.selected }.mapNotNull { item ->
                    migrateSingleCandidate(item, target)
                }
                onMigrateFinish(migrated)
            }
        },
    ) {
        Text(stringResource(R.string.ext_migrate_action, selectedCount), fontFamily = PoppinsFamily)
    }
}

private suspend fun migrateSingleCandidate(
    item: MigrationMatchCandidate,
    target: MigrationSourceOption,
): LibraryEntry? {
    return when {
        item.entry.isAnime && item.animeMatch != null ->
            ExtensionLibraryStore.migrateAnimeEntry(item.entry.id, target.sourceId, target.sourceName, item.animeMatch)
        !item.entry.isAnime && item.mangaMatch != null ->
            ExtensionLibraryStore.migrateEntry(item.entry.id, target.sourceId, target.sourceName, item.mangaMatch)
        else -> null
    }
}
