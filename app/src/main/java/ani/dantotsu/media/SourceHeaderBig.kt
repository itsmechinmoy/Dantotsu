package ani.dantotsu.media

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.CountdownBadge
import ani.dantotsu.R
import ani.dantotsu.ui.components.DropdownLabel

private val PillShape = RoundedCornerShape(50)

/**
 * The Watch/Read page's controls on a TV or tablet: one row of chips (source, language, scanlator,
 * sub/dub, Wrong title?, Refresh and the list tools) instead of stacked full-width dropdowns, so the episodes
 * start near the top and every control is one press away with the remote.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BigSourceControls(ui: SourceHeaderUi) {
    val onBackground = MaterialTheme.colorScheme.onBackground
    Column(Modifier.fillMaxWidth().padding(start = 44.dp, end = 44.dp, top = 16.dp, bottom = 8.dp)) {
        ui.airing?.let { (episode, at) -> Box(Modifier.padding(bottom = 8.dp)) { CountdownBadge(episode, at) } }
        if (ui.showTitle) {
            Text(
                ui.titleText, color = onBackground, style = headerBold(14), maxLines = 1,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).basicMarquee(),
            )
        }
        ControlChips(ui)
        Box(Modifier.widthIn(max = 560.dp)) { ContinueCard(ui) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ControlChips(ui: SourceHeaderUi) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (ui.showYt) {
            ActionChip(stringResource(R.string.play_yt), R.drawable.ic_round_play_circle_24, ui.onYt, colorResource(R.color.yt_red))
        }
        if (ui.showSource) {
            DropdownChip(stringResource(R.string.source), R.drawable.ic_round_source_24, ui.sourceText, ui.sourceNames, ui.onSource, ui.onSourceOpen)
            ActionChip(null, R.drawable.ic_round_settings_24, ui.onSettings)
        }
        if (ui.languageVisible) {
            DropdownChip(stringResource(R.string.language), R.drawable.ic_round_source_24, ui.languageText, ui.languageNames, ui.onLanguage)
        }
        if (ui.scanlatorVisible) {
            DropdownChip(ui.scanlatorHint, R.drawable.ic_round_filter_list_24, ui.scanlatorText, ui.scanlatorNames, ui.onScanlator)
        }
        if (ui.dubVisible) DubChip(ui)
        ListTools(ui)
        if (ui.showWrong) ActionChip(stringResource(R.string.wrong), R.drawable.ic_round_search_sources_24, ui.onWrong)
        ActionChip(stringResource(R.string.refresh), R.drawable.ic_round_refresh_24, ui.onRefresh)
    }
}

/** The list title's tools: subscribe, watch party, torrent and the list options. */
@Composable
private fun ListTools(ui: SourceHeaderUi) {
    AndroidView({ ui.subscribeView })
    if (ui.showParty) {
        val tint = if (ui.partyActive) MaterialTheme.colorScheme.primary else null
        ActionChip(stringResource(R.string.watch_party), R.drawable.ic_round_groups_24, ui.onParty, iconTint = tint)
    }
    if (ui.showTorrent) ActionChip(null, R.drawable.ic_round_magnet_24, ui.onTorrent)
    ListOptionsChip(ui)
}

/** Opens the list options; holding it does what holding the phone's list title does. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ListOptionsChip(ui: SourceHeaderUi) {
    Surface(
        shape = PillShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.height(32.dp).clip(PillShape).combinedClickable(onClick = ui.onNested, onLongClick = ui.onListTitleLong),
    ) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_round_filter_24), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface)
            Text(
                stringResource(ui.listTitle), style = headerBold(14), maxLines = 1,
                color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(start = 8.dp, end = 8.dp),
            )
        }
    }
}

@Composable
private fun DubChip(ui: SourceHeaderUi) {
    FilterChip(
        selected = ui.dubChecked,
        onClick = { ui.dubChecked = !ui.dubChecked; ui.onDub(ui.dubChecked) },
        label = { Text(stringResource(if (ui.dubChecked) R.string.dubbed else R.string.subbed), style = headerBold(14)) },
        shape = PillShape,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surface,
            selectedContainerColor = colorResource(R.color.chip),
            labelColor = MaterialTheme.colorScheme.onBackground,
            selectedLabelColor = MaterialTheme.colorScheme.onBackground,
        ),
    )
}

@Composable
private fun ActionChip(
    label: String?,
    icon: Int,
    onClick: () -> Unit,
    container: Color = MaterialTheme.colorScheme.surface,
    iconTint: Color? = null,
) {
    if (label == null) {
        IconChip(icon, onClick, container, iconTint)
        return
    }
    AssistChip(
        onClick = onClick,
        label = { Text(label, style = headerBold(14), maxLines = 1) },
        leadingIcon = { Icon(painterResource(icon), null, Modifier.size(18.dp), tint = iconTint ?: MaterialTheme.colorScheme.onSurface) },
        shape = PillShape,
        colors = AssistChipDefaults.assistChipColors(containerColor = container, labelColor = MaterialTheme.colorScheme.onSurface),
    )
}

/** A round button for a control that is only an icon, the height of the chips beside it. */
@Composable
private fun IconChip(icon: Int, onClick: () -> Unit, container: Color, iconTint: Color?) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = container,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.size(32.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(18.dp), tint = iconTint ?: MaterialTheme.colorScheme.onSurface)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DropdownChip(
    label: String,
    icon: Int,
    text: String,
    items: List<String>,
    onSelect: (Int) -> Unit,
    onOpen: () -> Unit = {},
) {
    var expanded by rememberSaveable(label) { mutableStateOf(false) }
    Box {
        AssistChip(
            onClick = { expanded = true; onOpen() },
            label = {
                Text(
                    if (text.isBlank()) label else text.uppercase(), style = headerBold(14), maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 280.dp),
                )
            },
            leadingIcon = { Icon(painterResource(icon), label, Modifier.size(18.dp)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            shape = PillShape,
            colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surface),
        )
        DropdownMenu(expanded, { expanded = false }, containerColor = MaterialTheme.colorScheme.surface) {
            items.forEachIndexed { i, name ->
                DropdownMenuItem(text = { DropdownLabel(name) }, onClick = { expanded = false; onSelect(i) })
            }
        }
    }
}
