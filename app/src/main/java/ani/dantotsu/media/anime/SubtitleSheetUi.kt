package ani.dantotsu.media.anime

import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.saving.PrefManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Stable
import ani.dantotsu.ui.theme.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.theme.PoppinsFamily

/** One row in a subtitle list; the fragment builds these and the sheet only draws them. */
class SubtitleCard(
    val icon: Int,
    val title: String,
    val details: String,
    val badge: String? = null,
    val selected: Boolean = false,
    val deletable: Boolean = false,
    val onDelete: () -> Unit = {},
    val onClick: () -> Unit = {},
)

/** How far a sync delay is from zero, which picks the badge label and colour. */
enum class DelayKind { IN_SYNC, DELAYED, EARLIER }

@Stable
class SubtitleSheetUi {
    var tab by mutableIntStateOf(0)
    var activeBadge by mutableStateOf("")
    var query by mutableStateOf("")
    var provider by mutableStateOf("All")
    var language by mutableStateOf("All")
    var onlineLoading by mutableStateOf(false)
    var serverCards by mutableStateOf<List<SubtitleCard>>(emptyList())
    var noServerBanner by mutableStateOf(false)
    var onlineCards by mutableStateOf<List<SubtitleCard>>(emptyList())
    var noOnlineBanner by mutableStateOf(false)
    var localCards by mutableStateOf<List<SubtitleCard>>(emptyList())
    var noLocalBanner by mutableStateOf(false)
    var translateText by mutableStateOf<String?>(null)
    var translateEnabled by mutableStateOf(true)
    var subDelayText by mutableStateOf("+0.0s")
    var subDelayKind by mutableStateOf(DelayKind.IN_SYNC)
    var audioDelayText by mutableStateOf("+0.0s")
    var audioDelayKind by mutableStateOf(DelayKind.IN_SYNC)
    var syncStatus by mutableStateOf("Ready: tap buttons when events occur.")

    var onTab: (Int) -> Unit = {}
    var onClose: () -> Unit = {}
    var onSearch: () -> Unit = {}
    var onRefresh: () -> Unit = {}
    var onProvider: (String) -> Unit = {}
    var onLanguage: (String) -> Unit = {}
    var onTranslate: () -> Unit = {}
    var onImport: () -> Unit = {}
    var onSubDelay: (Long?) -> Unit = {}
    var onAudioDelay: (Long?) -> Unit = {}
    var onHearingAudio: () -> Unit = {}
    var onSeenSubtitle: () -> Unit = {}
}

private fun poppins(size: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = PoppinsFamily, fontWeight = weight, fontSize = size.sp)

/** The player's subtitle colour, which the old sheet used to tint the selected tab and card. */
@Composable
private fun highlight(): Color = remember { Color(PrefManager.getVal<Int>(PrefName.PrimaryColor)) }

/** bottom_sheet_subtitles: the sheet wraps the selected tab and scrolls when it does not fit. */
@Composable
fun SubtitleSheet(ui: SubtitleSheetUi) {
    SheetSurface(handle = false) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.padding(top = 8.dp, bottom = 6.dp).size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.outline),
            )
            Header(ui)
            TabRow(ui)
            when (ui.tab) {
                0 -> ServerTab(ui)
                1 -> OnlineTab(ui)
                2 -> LocalTab(ui)
                else -> SyncTab(ui)
            }
        }
    }
}

@Composable
private fun IconBox(
    icon: Int,
    size: Int = 40,
    iconSize: Int = 22,
    background: Color = MaterialTheme.colorScheme.surfaceVariant,
) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape(12.dp)).background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(iconSize.dp))
    }
}

/** badge_bg_rounded: the small format tag on a subtitle card. */
@Composable
private fun Badge(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(), color = MaterialTheme.colorScheme.primary, style = poppins(10, FontWeight.Bold),
        modifier = modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
private fun Header(ui: SubtitleSheetUi) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 6.dp, end = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBox(R.drawable.ic_round_subtitles_24, size = 36, iconSize = 20)
        Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
            Text(stringResource(R.string.subtitles), color = MaterialTheme.colorScheme.onSurface, style = poppins(17, FontWeight.Bold))
            Text(
                ui.activeBadge, color = MaterialTheme.colorScheme.primary, style = poppins(11, FontWeight.SemiBold),
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp),
            )
        }
        Box(Modifier.size(36.dp).clip(CircleShape).clickable { ui.onClose() }, contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_round_close_24), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TabRow(ui: SubtitleSheetUi) {
    val labels = listOf(R.string.tab_subtitles, R.string.tab_online, R.string.tab_local, R.string.tab_sync)
    val tint = highlight()
    Row(
        Modifier.fillMaxWidth().padding(start = 14.dp, top = 2.dp, end = 14.dp, bottom = 8.dp).clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val selected = ui.tab == index
            Box(
                Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(6.dp))
                    .background(if (selected) tint.copy(alpha = 40 / 255f) else Color.Transparent)
                    // clickable TextViews on a plain background: a press showed nothing
                    .clickable(interactionSource = null, indication = null) { ui.onTab(index) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(label),
                    color = if (selected) tint else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = poppins(13, FontWeight.SemiBold),
                )
            }
        }
    }
}

@Composable
private fun SubtitleCardRow(card: SubtitleCard) {
    val tint = highlight()
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(shape)
            .background(if (card.selected) tint.copy(alpha = 35 / 255f) else Color.Transparent)
            .border(1.dp, if (card.selected) tint.copy(alpha = 180 / 255f) else MaterialTheme.colorScheme.surfaceVariant, shape)
            .clickable { card.onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBox(card.icon)
        Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    card.title, color = MaterialTheme.colorScheme.onSurface, style = poppins(14, FontWeight.SemiBold),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                card.badge?.let { Badge(it, Modifier.padding(start = 4.dp)) }
            }
            Text(
                card.details, color = MaterialTheme.colorScheme.onSurfaceVariant, style = poppins(12),
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp),
            )
        }
        if (card.selected) {
            Icon(painterResource(R.drawable.ic_check), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp).size(22.dp))
        }
        if (card.deletable) {
            Box(
                Modifier.padding(start = 4.dp).size(32.dp).clip(CircleShape).clickable { card.onDelete() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_round_delete_24), stringResource(R.string.delete_subtitle), tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun EmptyBanner(icon: Int, title: Int, desc: Int) {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(36.dp))
        BannerText(title, desc)
    }
}

@Composable
private fun BannerText(title: Int, desc: Int) {
    Text(
        stringResource(title), color = MaterialTheme.colorScheme.onSurface, style = poppins(14, FontWeight.SemiBold),
        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp),
    )
    Text(
        stringResource(desc), color = MaterialTheme.colorScheme.onSurfaceVariant, style = poppins(12),
        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp),
    )
}

/** A MaterialButton with its icon, sized and rounded as the XML set it. */
@Composable
private fun SheetButton(
    text: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: Int? = null,
    iconSize: Int = 18,
    textSize: Int = 14,
    corner: Int? = null,
    enabled: Boolean = true,
    outlined: Boolean = false,
    side: Int = 0,
) {
    val shape = corner?.let { RoundedCornerShape(it.dp) } ?: CircleShape
    val content: @Composable RowScope.() -> Unit = {
        icon?.let { Icon(painterResource(it), null, Modifier.size(iconSize.dp)) }
        text?.let {
            Text(
                it, style = poppins(textSize, FontWeight.SemiBold), textAlign = TextAlign.Center,
                modifier = if (icon != null) Modifier.padding(start = 4.dp) else Modifier,
            )
        }
    }
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        if (outlined) {
            OutlinedButton(onClick, modifier, enabled, shape, contentPadding = PaddingValues(horizontal = side.dp), content = content)
        } else {
            FilledTonalButton(onClick, modifier, enabled, shape, contentPadding = PaddingValues(horizontal = side.dp), content = content)
        }
    }
}

@Composable
private fun SurfaceCard(
    modifier: Modifier,
    radius: Int,
    stroke: Dp,
    strokeColor: Color,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (stroke > 0.dp) Modifier.border(stroke, strokeColor, shape) else Modifier),
        content = content,
    )
}

@Composable
private fun ServerTab(ui: SubtitleSheetUi) {
    LazyColumn(Modifier.fillMaxWidth()) {
        item {
            ui.translateText?.let { label ->
                SheetButton(
                    label, ui.onTranslate, Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                    icon = R.drawable.ic_round_subtitles_24, enabled = ui.translateEnabled,
                )
            }
        }
        if (ui.noServerBanner) {
            item {
                SurfaceCard(Modifier.padding(start = 14.dp, top = 4.dp, end = 14.dp, bottom = 8.dp), 16, 0.dp, Color.Transparent) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(painterResource(R.drawable.ic_round_subtitles_off_24), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                        BannerText(R.string.no_server_subtitles, R.string.no_server_subtitles_desc)
                        SheetButton(
                            stringResource(R.string.search_online_subtitles), { ui.onTab(1) },
                            Modifier.padding(top = 10.dp).height(40.dp), side = 16, icon = R.drawable.ic_round_search_24,
                            iconSize = 16, textSize = 12, corner = 12,
                        )
                    }
                }
            }
        }
        items(ui.serverCards) { SubtitleCardRow(it) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchField(ui: SubtitleSheetUi, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.primaryContainer,
    )
    BasicTextField(
        value = ui.query, onValueChange = { ui.query = it }, singleLine = true,
        textStyle = poppins(13).copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { ui.onSearch() }),
        interactionSource = interaction,
        modifier = modifier.height(46.dp),
    ) { field ->
        OutlinedTextFieldDefaults.DecorationBox(
            value = ui.query, innerTextField = field, enabled = true, singleLine = true,
            visualTransformation = VisualTransformation.None, interactionSource = interaction,
            placeholder = { Text(stringResource(R.string.search_online_hint), style = poppins(13), maxLines = 1) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_round_search_24), null) },
            trailingIcon = if (ui.query.isEmpty()) null else {
                {
                    Icon(
                        painterResource(R.drawable.ic_round_close_24), null,
                        Modifier.size(32.dp).clip(CircleShape).clickable { ui.query = "" }.padding(6.dp),
                    )
                }
            },
            colors = colors,
            contentPadding = PaddingValues(vertical = 10.dp),
            container = {
                OutlinedTextFieldDefaults.Container(
                    enabled = true, isError = false, interactionSource = interaction, colors = colors,
                    shape = RoundedCornerShape(14.dp),
                )
            },
        )
    }
}

@Composable
private fun OnlineTab(ui: SubtitleSheetUi) {
    LazyColumn(Modifier.fillMaxWidth()) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SearchField(ui, Modifier.weight(1f))
                SheetButton(
                    stringResource(R.string.search), ui.onSearch,
                    Modifier.padding(start = 8.dp).height(46.dp), textSize = 13, corner = 14, side = 16,
                )
                SheetButton(
                    null, ui.onRefresh, Modifier.padding(start = 6.dp).size(46.dp),
                    icon = R.drawable.ic_round_refresh_24, iconSize = 20, corner = 14,
                )
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    stringResource(R.string.all_providers) to "All",
                    "Wyzie" to "Wyzie",
                    "OpenSubtitles" to "OpenSubtitles",
                    "SubSource" to "SubSource",
                ).forEach { (label, value) -> SheetChip(label, ui.provider == value) { ui.onProvider(value) } }
                listOf("English", "Spanish", "French", "German", "Portuguese", "Arabic").forEach { lang ->
                    SheetChip(lang, ui.language == lang) { ui.onLanguage(lang) }
                }
            }
        }
        if (ui.onlineLoading) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    Text(
                        stringResource(R.string.searching_subtitles), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = poppins(13), modifier = Modifier.padding(start = 12.dp),
                    )
                }
            }
        } else {
            if (ui.noOnlineBanner) {
                item { EmptyBanner(R.drawable.ic_round_search_24, R.string.no_online_subtitles, R.string.no_online_subtitles_desc) }
            }
            items(ui.onlineCards) { SubtitleCardRow(it) }
        }
    }
}

@Composable
private fun SheetChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected, onClick = onClick, label = { Text(label, style = poppins(12)) },
        leadingIcon = if (selected) {
            { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(18.dp)) }
        } else null,
    )
}

@Composable
private fun LocalTab(ui: SubtitleSheetUi) {
    LazyColumn(Modifier.fillMaxWidth()) {
        item {
            SurfaceCard(
                Modifier.padding(start = 14.dp, top = 2.dp, end = 14.dp, bottom = 8.dp), 16, 1.dp,
                MaterialTheme.colorScheme.primary,
            ) {
                Row(
                    Modifier.fillMaxWidth().clickable { ui.onImport() }.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBox(R.drawable.ic_round_folder_24, background = MaterialTheme.colorScheme.primaryContainer)
                    Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
                        Text(stringResource(R.string.add_local_subtitle), color = MaterialTheme.colorScheme.onSurface, style = poppins(14, FontWeight.SemiBold))
                        Text(
                            stringResource(R.string.add_local_subtitle_desc), color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = poppins(12), modifier = Modifier.padding(top = 1.dp),
                        )
                    }
                    Icon(painterResource(R.drawable.ic_add), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                }
            }
        }
        if (ui.noLocalBanner) {
            item { EmptyBanner(R.drawable.ic_round_folder_24, R.string.no_local_subtitles, R.string.no_local_subtitles_desc) }
        }
        items(ui.localCards) { SubtitleCardRow(it) }
    }
}

@Composable
private fun SyncCard(content: @Composable ColumnScope.() -> Unit) {
    SurfaceCard(Modifier.padding(bottom = 8.dp), 12, 0.5.dp, MaterialTheme.colorScheme.outline) {
        Column(Modifier.fillMaxWidth().padding(10.dp), content = content)
    }
}

@Composable
private fun SyncTitle(icon: Int, title: Int) {
    Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
    Text(
        stringResource(title), color = MaterialTheme.colorScheme.onSurface, style = poppins(13, FontWeight.SemiBold),
        modifier = Modifier.padding(start = 6.dp),
    )
}

@Composable
private fun SyncTab(ui: SubtitleSheetUi) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        DelayCard(R.drawable.ic_round_subtitles_24, R.string.subtitle_delay_title, ui.subDelayText, ui.subDelayKind, ui.onSubDelay)
        DelayCard(R.drawable.ic_round_volume_up_24, R.string.audio_delay_title, ui.audioDelayText, ui.audioDelayKind, ui.onAudioDelay)
        SyncCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SyncTitle(R.drawable.ic_round_sync_24, R.string.sync_helper_title)
                Text(
                    stringResource(R.string.sync_helper_desc), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = poppins(10), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SheetButton(
                    stringResource(R.string.sync_hearing_audio_btn), ui.onHearingAudio, Modifier.weight(1f).height(34.dp),
                    icon = R.drawable.ic_round_volume_up_24, iconSize = 15, textSize = 11, corner = 8,
                )
                SheetButton(
                    stringResource(R.string.sync_seen_subtitle_btn), ui.onSeenSubtitle, Modifier.weight(1f).height(34.dp),
                    icon = R.drawable.ic_round_subtitles_24, iconSize = 15, textSize = 11, corner = 8,
                )
            }
            Text(
                ui.syncStatus, color = MaterialTheme.colorScheme.onSurfaceVariant, style = poppins(10),
                modifier = Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(6.dp))
                    .background(colorResource(R.color.nav_bg)).padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun DelayCard(icon: Int, title: Int, value: String, kind: DelayKind, onDelta: (Long?) -> Unit) {
    val badgeColor = when (kind) {
        DelayKind.IN_SYNC -> MaterialTheme.colorScheme.primary
        DelayKind.DELAYED -> MaterialTheme.colorScheme.tertiary
        DelayKind.EARLIER -> MaterialTheme.colorScheme.secondary
    }
    val badgeText = stringResource(
        when (kind) {
            DelayKind.IN_SYNC -> R.string.sync_in_sync
            DelayKind.DELAYED -> R.string.sync_delayed
            DelayKind.EARLIER -> R.string.sync_earlier
        }
    )
    SyncCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SyncTitle(icon, title)
            Text(value, color = MaterialTheme.colorScheme.primary, style = poppins(14, FontWeight.Bold), modifier = Modifier.padding(start = 8.dp))
            Box(Modifier.weight(1f))
            Text(
                badgeText, color = colorResource(R.color.nav_bg), style = poppins(10, FontWeight.SemiBold),
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(badgeColor).padding(horizontal = 6.dp, vertical = 1.dp),
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            val button = Modifier.weight(1f).height(32.dp)
            SheetButton("-0.5s", { onDelta(-500L) }, button, textSize = 11, corner = 8)
            SheetButton("-0.1s", { onDelta(-100L) }, button, textSize = 11, corner = 8)
            SheetButton(stringResource(R.string.sync_reset), { onDelta(null) }, button, textSize = 11, corner = 8, outlined = true)
            SheetButton("+0.1s", { onDelta(100L) }, button, textSize = 11, corner = 8)
            SheetButton("+0.5s", { onDelta(500L) }, button, textSize = 11, corner = 8)
        }
    }
}
