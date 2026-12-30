package ani.dantotsu.extensions.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.util.customAlertDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** Mihon / Animiru-style History tab: chronological read/watched log with search & quick resume. */
class ExtensionHistoryFragment : Fragment() {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = ComposeView(requireContext()).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            DantotsuTheme {
                ExtensionHistoryScreen()
            }
        }
    }
}

@Composable
private fun ExtensionHistoryScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { ExtensionLibraryStore.ensureLoaded(context) } }
    val snapshot by ExtensionLibraryStore.state.collectAsState()
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val filtered = remember(snapshot.history, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) snapshot.history
        else snapshot.history.filter { it.entryTitle.lowercase().contains(q) || it.chapterName.lowercase().contains(q) }
    }
    val grouped = remember(filtered) {
        filtered.groupBy { formatRelativeDateHeader(context, it.readAt) }
    }
    val timeFmt = remember { DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()) }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        MihonHeaderBar(
            title = stringResource(R.string.ext_history),
            searchVisible = searchVisible,
            searchQuery = searchQuery,
            onSearchQueryChange = { searchQuery = it },
            onToggleSearch = {
                searchVisible = !searchVisible
                if (!searchVisible) searchQuery = ""
            },
        ) {
            if (snapshot.history.isNotEmpty()) {
                IconButton(onClick = {
                    context.customAlertDialog().apply {
                        setTitle(R.string.clear_history)
                        setMessage(context.getString(R.string.ext_clear_history_confirm))
                        setPosButton(R.string.clear) { scope.launch { ExtensionLibraryStore.clearHistory() } }
                        setNegButton(R.string.cancel)
                        show()
                    }
                }) {
                    Icon(painterResource(R.drawable.ic_round_delete_24), contentDescription = stringResource(R.string.clear))
                }
            }
        }

        if (filtered.isEmpty()) {
            EmptyStateMessage(
                iconRes = R.drawable.ic_round_history_24,
                message = stringResource(R.string.ext_history_empty),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 104.dp),
            ) {
                grouped.forEach { (dateLabel, items) ->
                    item(key = "hist_$dateLabel") {
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                    val dayKeys = items.uniqueKeys { it.id }
                    itemsIndexed(items, key = { i, _ -> dayKeys[i] }) { _, event ->
                        val entry = remember(snapshot.entries, event) {
                            ExtensionLibraryStore.entryFromHistoryEvent(event)
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 3.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    entry?.let {
                                        val chapterUrl = event.chapterUrl.takeIf { u -> u.isNotBlank() }
                                        openExtensionMediaDetails(context, it, chapterUrl)
                                    }
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                NetworkImage(
                                    url = event.coverUrl,
                                    modifier = Modifier
                                        .size(width = 48.dp, height = 66.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { entry?.let { openExtensionMediaDetails(context, it) } },
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = event.entryTitle,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { entry?.let { openExtensionMediaDetails(context, it) } },
                                    )
                                    Text(
                                        text = "${event.chapterName} · ${timeFmt.format(Date(event.readAt))}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = PoppinsFamily),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { scope.launch { ExtensionLibraryStore.removeHistoryEvent(event.id) } }) {
                                    Icon(painterResource(R.drawable.ic_round_delete_24), contentDescription = stringResource(R.string.delete))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
