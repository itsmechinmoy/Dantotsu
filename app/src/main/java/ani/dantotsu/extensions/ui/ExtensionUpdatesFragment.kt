package ani.dantotsu.extensions.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import ani.dantotsu.ui.components.uniqueKeys
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.fragment.app.Fragment
import ani.dantotsu.R
import ani.dantotsu.connections.extensions.ExtensionLibraryStore
import ani.dantotsu.snackString
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.launch

/** Mihon / Animiru-style Updates tab: newly detected chapters/episodes grouped by date. */
class ExtensionUpdatesFragment : Fragment() {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = ComposeView(requireContext()).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            DantotsuTheme {
                ExtensionUpdatesScreen()
            }
        }
    }
}

@Composable
private fun ExtensionUpdatesScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { ExtensionLibraryStore.ensureLoaded(context) }
    val snapshot by ExtensionLibraryStore.state.collectAsState()
    var refreshing by remember { mutableStateOf(false) }

    val grouped = remember(snapshot.updates) {
        snapshot.updates.groupBy { formatRelativeDateHeader(context, it.detectedAt) }
    }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        MihonHeaderBar(
            title = stringResource(R.string.ext_updates),
            countBadge = snapshot.updates.size,
        ) {
            IconButton(
                enabled = !refreshing,
                onClick = {
                    scope.launch {
                        refreshing = true
                        val synced = ExtensionLibraryStore.refreshLibrary()
                        refreshing = false
                        snackString(context.getString(R.string.ext_library_updated_count, synced))
                    }
                },
            ) {
                Icon(painterResource(R.drawable.ic_round_refresh_24), contentDescription = stringResource(R.string.refresh))
            }
        }
        if (refreshing) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        if (snapshot.updates.isEmpty()) {
            EmptyStateMessage(
                iconRes = R.drawable.ic_round_sync_24,
                message = stringResource(R.string.ext_updates_empty),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 104.dp),
            ) {
                grouped.forEach { (dateLabel, items) ->
                    item(key = "header_$dateLabel") {
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                    val dayKeys = items.uniqueKeys { it.id }
                    itemsIndexed(items, key = { i, _ -> dayKeys[i] }) { _, update ->
                        val entry = snapshot.entries.firstOrNull { it.id == update.entryId }
                        val isRead = entry?.chapters?.firstOrNull { it.url == update.chapterUrl }?.read == true
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 3.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { entry?.let { openExtensionMediaDetails(context, it, update.chapterUrl) } }
                                .focusable(),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                NetworkImage(
                                    url = update.coverUrl,
                                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)),
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = update.entryTitle,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (isRead) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = listOfNotNull(update.chapterName, update.scanlator?.takeIf { it.isNotBlank() && it != "Unknown" }).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = PoppinsFamily),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            ExtensionLibraryStore.setChapterRead(update.entryId, update.chapterUrl, !isRead)
                                        }
                                    },
                                ) {
                                    Icon(
                                        painterResource(if (isRead) R.drawable.ic_check else R.drawable.ic_round_remove_red_eye_24),
                                        contentDescription = stringResource(R.string.mark_as_read),
                                        tint = if (isRead) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
