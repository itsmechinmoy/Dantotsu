package ani.dantotsu.torrent

import ani.dantotsu.ui.components.DropdownLabel
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.Stable
import ani.dantotsu.ui.theme.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import ani.dantotsu.ui.components.ProgressSpinner
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.theme.PoppinsFamily

/** What the torrent sheet currently shows; the fragment mutates it as loading progresses. */
@Stable
class TorrentSheetUi {
    var input by mutableStateOf("")
    var coverUrl by mutableStateOf<String?>(null)
    var linkTitle by mutableStateOf("")
    var linkSubtitle by mutableStateOf<String?>(null)
    var linkButton by mutableStateOf("")
    var progress by mutableStateOf(false)
    var status by mutableStateOf<String?>(null)
    var info by mutableStateOf(false)
    var torrentName by mutableStateOf("")
    var torrentSize by mutableStateOf("")
    var folderVisible by mutableStateOf(false)
    var folderHint by mutableStateOf("")
    var folderLabels by mutableStateOf<List<String>>(emptyList())
    var folderSelected by mutableStateOf("")
    var onFolderPick: (Int) -> Unit = {}
}

@Composable
internal fun TorrentSheetContent(
    ui: TorrentSheetUi,
    adapter: RecyclerView.Adapter<*>,
    onLink: () -> Unit,
    onLoad: () -> Unit,
    onPickFile: () -> Unit,
) {
    SheetSurface {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(MaterialTheme.padding.medium)) {
            Text(
                stringResource(R.string.play_magnet_or_torrent),
                color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
            )
            Text(
                stringResource(R.string.play_magnet_or_torrent_desc),
                color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            InputRow(ui, onLoad, onPickFile)
            LinkRow(ui, onLink)
            LoadStatus(ui)
            // both sat inside torrentInfoContainer, which only showed once a torrent had loaded
            if (ui.info) {
                if (ui.folderVisible) FolderDropdown(ui)
                AndroidView(
                    factory = { ctx ->
                        RecyclerView(ctx).apply {
                            layoutManager = LinearLayoutManager(ctx)
                            this.adapter = adapter
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(320.dp),
                )
            }
        }
    }
}

@Composable
private fun InputRow(ui: TorrentSheetUi, onLoad: () -> Unit, onPickFile: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = ui.input,
            onValueChange = { ui.input = it },
            label = { Text(stringResource(R.string.enter_magnet_link)) },
            maxLines = 2,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onLoad() }),
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(onClick = onPickFile, modifier = Modifier.padding(start = 6.dp)) {
            Icon(painterResource(R.drawable.ic_round_folder_24), null, modifier = Modifier.size(20.dp))
        }
        Button(onClick = onLoad, modifier = Modifier.padding(start = 6.dp)) { Text(stringResource(R.string.ok)) }
    }
}

@Composable
private fun LinkRow(ui: TorrentSheetUi, onLink: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            ui.coverUrl?.let { NetworkImage(it, Modifier.size(width = 40.dp, height = 56.dp)) }
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(
                    ui.linkTitle, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                ui.linkSubtitle?.let {
                    Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                }
            }
            OutlinedButton(onClick = onLink, modifier = Modifier.padding(start = 8.dp)) { Text(ui.linkButton, fontSize = 12.sp) }
        }
    }
}

@Composable
private fun LoadStatus(ui: TorrentSheetUi) {
    if (ui.progress) {
        Box(Modifier.fillMaxWidth().padding(MaterialTheme.padding.medium), contentAlignment = Alignment.Center) { ProgressSpinner() }
    }
    ui.status?.let {
        Text(
            it, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
    }
    if (ui.info) {
        Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            Text(
                ui.torrentName, color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
            )
            Text(ui.torrentSize, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp).alpha(0.7f))
        }
    }
}

@Composable
private fun FolderDropdown(ui: TorrentSheetUi) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        OutlinedTextField(
            value = ui.folderSelected, onValueChange = {}, readOnly = true, singleLine = true,
            label = { Text(ui.folderHint) }, modifier = Modifier.fillMaxWidth(),
            leadingIcon = { Icon(painterResource(R.drawable.ic_round_folder_24), null) },
            trailingIcon = { Icon(painterResource(R.drawable.ic_round_arrow_drop_down_24), null) },
            textStyle = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
            shape = RoundedCornerShape(8.dp),
        )
        Box(Modifier.matchParentSize().clip(RoundedCornerShape(8.dp)).clickable { open = true })
        ani.dantotsu.ui.components.AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ui.folderLabels.forEachIndexed { i, label ->
                DropdownMenuItem(text = { DropdownLabel(label) }, onClick = { open = false; ui.onFolderPick(i) })
            }
        }
    }
}
