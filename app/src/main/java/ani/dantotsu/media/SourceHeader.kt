package ani.dantotsu.media

import ani.dantotsu.ui.adaptive.LocalScreenLayout
import ani.dantotsu.ui.components.DropdownLabel
import androidx.compose.ui.layout.layout
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.Stable
import ani.dantotsu.ui.theme.padding
import android.widget.ImageView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import ani.dantotsu.ui.components.ProgressSpinner
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import ani.dantotsu.ui.components.AppSwitch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.CountdownBadge
import ani.dantotsu.FileUrl
import ani.dantotsu.R
import ani.dantotsu.getThemeColor
import ani.dantotsu.loadImage
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.PoppinsFamily

/**
 * State behind the anime and manga source header. The adapters write to it as sources, episodes and
 * the user's progress change; [SourceHeader] only draws it.
 */
@Stable
class SourceHeaderUi(val subscribeView: ImageView) {
    var showYt by mutableStateOf(false)
    var airing by mutableStateOf<Pair<Int, Long>?>(null)
    var showTitle by mutableStateOf(true)
    var titleText by mutableStateOf("")
    var showSource by mutableStateOf(true)
    var showSourceInfo by mutableStateOf(false)
    var sourceNames by mutableStateOf<List<String>>(emptyList())
    var sourceText by mutableStateOf("")
    var languageVisible by mutableStateOf(false)
    var languageNames by mutableStateOf<List<String>>(emptyList())
    var languageText by mutableStateOf("")
    var scanlatorVisible by mutableStateOf(false)
    var scanlatorHint by mutableStateOf("")
    var scanlatorNames by mutableStateOf<List<String>>(emptyList())
    var scanlatorText by mutableStateOf("")
    var dubVisible by mutableStateOf(false)
    var dubChecked by mutableStateOf(false)
    var showWrong by mutableStateOf(true)
    var listTitle by mutableIntStateOf(R.string.eps)
    var showParty by mutableStateOf(false)
    var partyActive by mutableStateOf(false)
    var showTorrent by mutableStateOf(false)
    var progressVisible by mutableStateOf(false)
    var continueText by mutableStateOf<String?>(null)
    var continueImageUrl by mutableStateOf<String?>(null)
    var continueImageFile by mutableStateOf<FileUrl?>(null)
    var continueFiller by mutableStateOf(false)
    var continueProgress by mutableStateOf<Float?>(null)
    var notFoundText by mutableStateOf<String?>(null)
    val chipLabels = mutableStateListOf<String>()
    var chipSelected by mutableIntStateOf(0)

    var onYt: () -> Unit = {}
    var onSource: (Int) -> Unit = {}
    var onSourceOpen: () -> Unit = {}
    var onSourceInfo: () -> Unit = {}
    var onSettings: () -> Unit = {}
    var onLanguage: (Int) -> Unit = {}
    var onScanlator: (Int) -> Unit = {}
    var onDub: (Boolean) -> Unit = {}
    var onWrong: () -> Unit = {}
    /** Reloads the episode or chapter list: the big-screen chip for it, as a remote can't pull to refresh. */
    var onRefresh: () -> Unit = {}
    var onListTitleLong: () -> Unit = {}
    var onParty: () -> Unit = {}
    var onTorrent: () -> Unit = {}
    var onTorrentLong: () -> Unit = {}
    var onNested: () -> Unit = {}
    var onContinue: () -> Unit = {}
    var onChip: (Int) -> Unit = {}
    var onFaq: () -> Unit = {}
}

internal fun headerBold(size: Int) = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = size.sp)

@Composable
fun SourceHeader(ui: SourceHeaderUi) {
    val onBackground = MaterialTheme.colorScheme.onBackground
    Column(Modifier.fillMaxWidth()) {
        if (LocalScreenLayout.current.isBigScreen) {
            BigSourceControls(ui)
        } else Column(Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 16.dp, bottom = 8.dp)) {
            if (ui.showYt) {
                Button(
                    onClick = ui.onYt,
                    colors = ButtonDefaults.buttonColors(containerColor = colorResource(R.color.yt_red), contentColor = colorResource(R.color.bg_white)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_round_play_circle_24), null)
                    Text(stringResource(R.string.play_yt), style = headerBold(14), modifier = Modifier.padding(start = 8.dp))
                }
            }
            ui.airing?.let { (episode, at) -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CountdownBadge(episode, at) } }
            SourceRows(ui)
            ListTitleRow(ui, onBackground)
            ContinueCard(ui)
        }
        if (ui.chipLabels.isNotEmpty()) {
            LazyRow(
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                contentPadding = PaddingValues(horizontal = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(ui.chipLabels) { index, label ->
                    val selected = ui.chipSelected == index
                    // item_chip: surface background, primaryContainer outline, a tick when checked
                    FilterChip(
                        selected, { ui.chipSelected = index; ui.onChip(index) }, { Text(label, style = headerBold(14)) },
                        leadingIcon = if (selected) {
                            { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(18.dp)) }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            selectedContainerColor = androidx.compose.ui.res.colorResource(R.color.chip),
                            labelColor = onBackground, selectedLabelColor = onBackground, selectedLeadingIconColor = onBackground,
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primaryContainer),
                        shape = ani.dantotsu.ui.components.chipShape(selected),
                    )
                }
            }
        }
        if (ui.progressVisible) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                ProgressSpinner(Modifier.padding(bottom = 8.dp).size(48.dp).padding(4.dp))
            }
        }
        ui.notFoundText?.let { text ->
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(text, color = onBackground, style = headerBold(16), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(start = 32.dp, top = 32.dp, end = 32.dp, bottom = 16.dp))
                Button(
                    onClick = ui.onFaq,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.padding(bottom = 16.dp).height(50.dp).widthIn(min = 120.dp).padding(vertical = 6.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_round_help_outline), null)
                    Text(stringResource(R.string.faq), style = headerBold(14), modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SourceRows(ui: SourceHeaderUi) {
    val onBackground = MaterialTheme.colorScheme.onBackground
    if (ui.showTitle) {
        Text(
            ui.titleText, color = onBackground, style = headerBold(14), maxLines = 1,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).basicMarquee(),
        )
    }
    if (ui.showSource) {
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeaderDropdown(stringResource(R.string.source), R.drawable.ic_round_source_24, ui.sourceText, ui.sourceNames, ui.onSource, Modifier.weight(1f), ui.onSourceOpen)
            if (ui.showSourceInfo) {
                Icon(
                    painterResource(R.drawable.ic_round_info_24), null, tint = onBackground,
                    modifier = Modifier.width(42.dp).clickable { ui.onSourceInfo() }.padding(MaterialTheme.padding.small),
                )
            }
            Icon(
                painterResource(R.drawable.ic_round_settings_24), null, tint = onBackground,
                modifier = Modifier.width(48.dp).clickable { ui.onSettings() }.padding(MaterialTheme.padding.small),
            )
        }
    }
    if (ui.languageVisible) {
        HeaderDropdown(
            stringResource(R.string.language), R.drawable.ic_round_source_24, ui.languageText, ui.languageNames, ui.onLanguage,
            Modifier.fillMaxWidth().padding(bottom = 10.dp),
        )
    }
    if (ui.scanlatorVisible) {
        HeaderDropdown(
            ui.scanlatorHint, R.drawable.ic_round_filter_list_24, ui.scanlatorText, ui.scanlatorNames, ui.onScanlator,
            Modifier.fillMaxWidth().padding(bottom = 6.dp),
        )
    }
    // the old FrameLayout reached 12dp past the header padding on both sides
    Row(
        Modifier.layout { measurable, constraints ->
            val extra = 12.dp.roundToPx()
            val width = constraints.maxWidth + extra * 2
            val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
            layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (ui.dubVisible) {
            AppSwitch(ui.dubChecked, { ui.dubChecked = it; ui.onDub(it) }, Modifier.scale(0.8f))
            Text(
                stringResource(if (ui.dubChecked) R.string.dubbed else R.string.subbed), color = onBackground,
                style = headerBold(14), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Box(Modifier.weight(1f))
        if (ui.showWrong) {
            Text(
                stringResource(R.string.wrong), color = MaterialTheme.colorScheme.secondary, style = headerBold(14),
                textAlign = TextAlign.End, modifier = Modifier.clickable { ui.onWrong() }.padding(12.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ListTitleRow(ui: SourceHeaderUi, onBackground: Color) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(ui.listTitle), color = onBackground, style = headerBold(16),
            modifier = Modifier.weight(1f).combinedClickable(onClick = {}, onLongClick = ui.onListTitleLong),
        )
        AndroidView({ ui.subscribeView })
        if (ui.showParty) {
            Icon(
                painterResource(R.drawable.ic_round_groups_24), null,
                tint = if (ui.partyActive) MaterialTheme.colorScheme.primary else onBackground,
                modifier = Modifier.alpha(if (ui.partyActive) 1f else 0.8f).clickable { ui.onParty() }.padding(MaterialTheme.padding.small),
            )
        }
        if (ui.showTorrent) {
            Icon(
                painterResource(R.drawable.ic_round_magnet_24), null, tint = onBackground,
                modifier = Modifier.alpha(0.8f).combinedClickable(onClick = ui.onTorrent, onLongClick = ui.onTorrentLong).padding(MaterialTheme.padding.small),
            )
        }
        Icon(
            painterResource(R.drawable.ic_round_filter_24), null, tint = onBackground,
            modifier = Modifier.clickable { ui.onNested() }.padding(MaterialTheme.padding.small),
        )
    }
}

@Composable
internal fun ContinueCard(ui: SourceHeaderUi) {
    val text = ui.continueText ?: return
    Box(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).height(80.dp).clip(RoundedCornerShape(16.dp)).clickable { ui.onContinue() },
    ) {
        val file = ui.continueImageFile
        if (file != null) {
            AndroidView(
                { ctx -> ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
                Modifier.matchParentSize(),
                update = { it.loadImage(file, 0) },
            )
        } else {
            NetworkImage(ui.continueImageUrl, Modifier.matchParentSize())
        }
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.6f)))
        if (ui.continueFiller) Box(Modifier.matchParentSize().background(colorResource(R.color.filler)))
        Row(Modifier.align(Alignment.Center).fillMaxWidth().padding(MaterialTheme.padding.medium), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text, color = colorResource(R.color.bg_white), style = headerBold(14), textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            Icon(painterResource(R.drawable.ic_round_play_arrow_24), null, tint = colorResource(R.color.bg_white))
        }
        ui.continueProgress?.let { fraction ->
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp)) {
                if (fraction > 0f) Box(Modifier.weight(fraction).fillMaxHeight().alpha(0.75f).background(MaterialTheme.colorScheme.primary))
                if (fraction < 1f) Box(Modifier.weight(1f - fraction))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HeaderDropdown(
    label: String,
    icon: Int,
    text: String,
    items: List<String>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit = {},
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(expanded) { if (expanded) onOpen() }
    ExposedDropdownMenuBox(expanded, { expanded = it }, modifier) {
        OutlinedTextField(
            value = text.uppercase(), onValueChange = {}, readOnly = true, singleLine = true,
            label = { Text(label) },
            leadingIcon = { Icon(painterResource(icon), null) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            shape = RoundedCornerShape(8.dp), textStyle = headerBold(14),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = MaterialTheme.colorScheme.primaryContainer,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                focusedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        // like the old AutoCompleteTextView popup: under the field, only as tall as the room there
        // Outlined like the List Editor's menu, so it stands off an OLED-black page.
        ExposedDropdownMenu(
            expanded, { expanded = false },
            containerColor = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primaryContainer),
        ) {
            items.forEachIndexed { i, name ->
                DropdownMenuItem(text = { DropdownLabel(name) }, onClick = { expanded = false; onSelect(i) })
            }
        }
    }
}

/** The bell button the adapters drive through [ani.dantotsu.media.MediaDetailsActivity.PopImageButton]. */
fun subscribeImageView(context: android.content.Context): ImageView = ImageView(context).apply {
    val pad = (8 * resources.displayMetrics.density).toInt()
    setPadding(pad, pad, pad, pad)
    alpha = 0.33f
    setImageResource(R.drawable.ic_round_notifications_none_24)
    imageTintList = android.content.res.ColorStateList.valueOf(
        context.getThemeColor(com.google.android.material.R.attr.colorOnBackground)
    )
}
