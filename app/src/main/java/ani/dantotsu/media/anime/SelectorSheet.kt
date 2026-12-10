package ani.dantotsu.media.anime

import androidx.compose.runtime.Stable
import ani.dantotsu.ui.theme.padding
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.theme.PoppinsFamily

/** Mutable state the stream selector sheet draws; the fragment flips these from its loading code. */
@Stable
class SelectorUi {
    var recycler: RecyclerView? = null
    var listVisible by mutableStateOf(true)
    var autoVisible by mutableStateOf(false)
    var progress by mutableStateOf(false)
    var makeDefaultVisible by mutableStateOf(true)
    var makeDefaultChecked by mutableStateOf(false)
    var cancelVisible by mutableStateOf(true)
    var title by mutableStateOf<String?>(null)
    var autoText by mutableStateOf("")
    var onCancel: () -> Unit = {}
}

private val Heading = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp)

@Composable
fun SelectorSheet(ui: SelectorUi, newRecycler: () -> RecyclerView) {
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(MaterialTheme.padding.medium)) {
        if (ui.autoVisible) {
            Column(Modifier.align(Alignment.Center).padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(ui.title ?: stringResource(R.string.auto_select_server), color = MaterialTheme.colorScheme.onSurface, style = Heading)
                CircularProgressIndicator(Modifier.padding(MaterialTheme.padding.medium))
                Text(ui.autoText, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
                if (ui.cancelVisible) {
                    Button(onClick = ui.onCancel, modifier = Modifier.padding(top = 16.dp)) { Text(stringResource(android.R.string.cancel)) }
                }
            }
        }
        if (ui.listVisible) {
            Column(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.server_selector), color = MaterialTheme.colorScheme.onSurface, style = Heading, modifier = Modifier.padding(MaterialTheme.padding.small))
                if (ui.makeDefaultVisible) {
                    Row(
                        Modifier.clickable {
                            ui.makeDefaultChecked = !ui.makeDefaultChecked
                            PrefManager.setVal(PrefName.MakeDefault, ui.makeDefaultChecked)
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(ui.makeDefaultChecked, onCheckedChange = {
                            ui.makeDefaultChecked = it
                            PrefManager.setVal(PrefName.MakeDefault, it)
                        })
                        Text(stringResource(R.string.make_default), color = MaterialTheme.colorScheme.onSurface)
                    }
                }
                AndroidView(
                    factory = { newRecycler().also { ui.recycler = it } },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (ui.progress) {
                    Box(Modifier.fillMaxWidth().padding(MaterialTheme.padding.medium), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
            }
        }
    }
}

/** One playable stream: quality / release header, detail lines, note + size, and the subtitle / download buttons. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UrlCard(
    quality: String,
    details: String,
    note: String,
    size: String?,
    showSub: Boolean,
    showDownload: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onSub: () -> Unit,
    onDownload: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .combinedClickable(onClick = { if (showDownload) onDownload() else onClick() }, onLongClick = onLongClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(quality, color = MaterialTheme.colorScheme.onSurface, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp))
            if (details.isNotEmpty()) Text(details, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
            if (note.isNotEmpty() || size != null) {
                Row {
                    if (note.isNotEmpty()) Text(note, color = MaterialTheme.colorScheme.primary, fontSize = 14.sp)
                    if (size != null) Text(size, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
                }
            }
        }
        if (showSub) Icon(painterResource(R.drawable.ic_round_subtitles_24), null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(40.dp).clickable(onClick = onSub).padding(MaterialTheme.padding.small))
        if (showDownload) Icon(painterResource(R.drawable.ic_download_24), null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(40.dp).clickable(onClick = onDownload).padding(MaterialTheme.padding.small))
    }
}
