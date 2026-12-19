package ani.dantotsu.media.anime

import androidx.compose.runtime.remember

import androidx.compose.foundation.interaction.MutableInteractionSource

import androidx.compose.foundation.layout.width

import ani.dantotsu.ui.components.ImageButtonFrame

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Stable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.components.cardViewColor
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

private fun heading(size: Int) = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = size.sp)

/** A full-width, centred, all-caps line with 10dp padding: the old sheet's title and status text. */
@Composable
private fun SheetLine(text: String, size: Int) {
    Text(
        text.uppercase(), color = MaterialTheme.colorScheme.onSurface, style = heading(size), textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(10.dp),
    )
}

/** Header portion of the stream selector sheet (auto-select status or title + Make Default). */
@Composable
fun SelectorHeader(ui: SelectorUi) {
    SideEffect { ui.recycler?.isVisible = ui.listVisible }
    Column(Modifier.fillMaxWidth()) {
        if (ui.autoVisible) {
            SheetLine(ui.title ?: stringResource(R.string.auto_select_server), 20)
            Box(Modifier.fillMaxWidth().padding(10.dp).height(50.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(48.dp)) }
            SheetLine(ui.autoText, 14)
            if (ui.cancelVisible) {
                Button(
                    onClick = ui.onCancel, shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(8.dp),
                    modifier = Modifier.align(Alignment.End).padding(16.dp),
                ) { Text(stringResource(android.R.string.cancel), style = heading(16)) }
            }
        }
        if (ui.listVisible) {
            SheetLine(stringResource(R.string.server_selector), 20)
            if (ui.makeDefaultVisible) {
                // one CheckBox view: a press anywhere on it lights the box's own round ripple
                val press = remember { MutableInteractionSource() }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 32.dp).clickable(press, indication = null) {
                        ui.makeDefaultChecked = !ui.makeDefaultChecked
                        PrefManager.setVal(PrefName.MakeDefault, ui.makeDefaultChecked)
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // the old checkbox was right-to-left: text on the left, box at the far end
                    Text(stringResource(R.string.make_default), color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                    Checkbox(ui.makeDefaultChecked, onCheckedChange = {
                        ui.makeDefaultChecked = it
                        PrefManager.setVal(PrefName.MakeDefault, it)
                    }, interactionSource = press)
                }
            }
        }
    }
}

/** Bottom loading indicator shown while dynamic extractors are still arriving. */
@Composable
fun SelectorProgress(ui: SelectorUi) {
    if (ui.listVisible && ui.progress) {
        Box(Modifier.fillMaxWidth().padding(10.dp).height(50.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(48.dp)) }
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
    val colors = MaterialTheme.colorScheme
    val card = cardViewColor()
    val poppins = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp)
    Row(
        Modifier.fillMaxWidth().padding(top = 1.dp).shadow(2.dp).background(card)
            // item_url's CardView had no foreground: a press showed nothing
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onClick = { if (showDownload) onDownload() else onClick() },
                onLongClick = onLongClick,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.weight(1f).heightIn(min = 64.dp).padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(quality, color = colors.secondary, style = heading(16))
            if (details.isNotEmpty()) {
                Text(
                    details, color = colors.onSurface, style = poppins.copy(fontSize = 13.sp, lineHeight = 20.sp),
                    modifier = Modifier.padding(top = 2.dp).alpha(0.8f),
                )
            }
            if (note.isNotEmpty() || size != null) {
                // a wrap_content row: the weights had no space to share, so note and size sit side by side
                Row {
                    if (note.isNotEmpty()) Text(note, color = colors.onSurface, style = poppins, modifier = Modifier.alpha(0.58f))
                    if (size != null) Text(size, color = colors.onSurface, style = poppins)
                }
            }
        }
        if (showSub) UrlButton(R.drawable.ic_round_subtitles_24, onSub)
        if (showDownload) UrlButton(R.drawable.ic_download_24, onDownload)
    }
}

@Composable
private fun UrlButton(icon: Int, onClick: () -> Unit) {
    // a wrap_content ImageButton: the icon and its background's 12dp side padding
    ImageButtonFrame(Modifier.padding(end = 16.dp).height(48.dp).width(48.dp), onClick = onClick) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(24.dp))
    }
}
