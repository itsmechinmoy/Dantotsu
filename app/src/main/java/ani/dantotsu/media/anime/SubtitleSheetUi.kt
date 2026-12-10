package ani.dantotsu.media.anime

import androidx.compose.runtime.Stable
import ani.dantotsu.ui.theme.padding
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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

@Composable
fun SubtitleSheet(ui: SubtitleSheetUi) {
    SheetSurface {
        Header(ui)
        TabRow(ui)
        Box(Modifier.fillMaxWidth().height(520.dp)) {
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
private fun IconBox(icon: Int, size: Int = 40, iconSize: Int = 22) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(iconSize.dp))
    }
}

@Composable
private fun Badge(text: String, color: Color = MaterialTheme.colorScheme.primary, modifier: Modifier = Modifier) {
    Text(
        text, color = color, style = poppins(10, FontWeight.Bold),
        modifier = modifier.clip(RoundedCornerShape(8.dp)).background(color.copy(alpha = 0.14f)).padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
private fun Header(ui: SubtitleSheetUi) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBox(R.drawable.ic_round_subtitles_24)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(stringResource(R.string.subtitles), color = MaterialTheme.colorScheme.onSurface, style = poppins(17, FontWeight.Bold))
            Text(
                ui.activeBadge, color = MaterialTheme.colorScheme.primary, style = poppins(11),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            painterResource(R.drawable.ic_round_close_24), null, tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(32.dp).clip(CircleShape).clickable { ui.onClose() }.padding(MaterialTheme.padding.extraSmall),
        )
    }
}

@Composable
private fun TabRow(ui: SubtitleSheetUi) {
    val labels = listOf(R.string.tab_subtitles, R.string.tab_online, R.string.tab_local, R.string.tab_sync)
    val primary = MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(12.dp))
            .background(primary.copy(alpha = 0.08f)).padding(MaterialTheme.padding.extraSmall),
    ) {
        labels.forEachIndexed { index, label ->
            val selected = ui.tab == index
            Text(
                stringResource(label), textAlign = TextAlign.Center,
                color = if (selected) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                style = poppins(13, FontWeight.SemiBold),
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                    .background(if (selected) primary.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable { ui.onTab(index) }.padding(vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun SubtitleCardRow(card: SubtitleCard) {
    val primary = MaterialTheme.colorScheme.primary
    val border = if (card.selected) primary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surfaceVariant
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (card.selected) primary.copy(alpha = 0.14f) else Color.Transparent)
            .clickable { card.onClick() }
            .then(Modifier.padding(0.dp))
            .border1(border)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBox(card.icon)
        Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    card.title, color = MaterialTheme.colorScheme.onSurface, style = poppins(14, FontWeight.SemiBold),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                card.badge?.let { Badge(it, modifier = Modifier.padding(start = 4.dp)) }
            }
            Text(
                card.details, color = MaterialTheme.colorScheme.onSurfaceVariant, style = poppins(12),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (card.selected) {
            Icon(painterResource(R.drawable.ic_check), null, tint = primary, modifier = Modifier.padding(start = 4.dp).size(22.dp))
        }
        if (card.deletable) {
            Icon(
                painterResource(R.drawable.ic_round_delete_24), stringResource(R.string.delete_subtitle),
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 4.dp).size(32.dp).clip(CircleShape).clickable { card.onDelete() }.padding(6.dp),
            )
        }
    }
}

private fun Modifier.border1(color: Color): Modifier =
    this.then(Modifier.border(BorderStroke(1.dp, color), RoundedCornerShape(16.dp)))

@Composable
private fun Banner(icon: Int, title: Int, desc: Int, action: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(MaterialTheme.padding.large), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
        Text(
            stringResource(title), color = MaterialTheme.colorScheme.onSurface, style = poppins(14, FontWeight.SemiBold),
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            stringResource(desc), color = MaterialTheme.colorScheme.onSurfaceVariant, style = poppins(12),
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp),
        )
        action?.invoke()
    }
}

@Composable
private fun ServerTab(ui: SubtitleSheetUi) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            ui.translateText?.let { label ->
                FilledTonalButton(
                    onClick = ui.onTranslate, enabled = ui.translateEnabled,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_round_subtitles_24), null, Modifier.size(18.dp))
                    Text(label, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        if (ui.noServerBanner) {
            item {
                Banner(R.drawable.ic_round_subtitles_off_24, R.string.no_server_subtitles, R.string.no_server_subtitles_desc) {
                    FilledTonalButton(onClick = { ui.onTab(1) }, modifier = Modifier.padding(top = 12.dp)) {
                        Icon(painterResource(R.drawable.ic_round_search_24), null, Modifier.size(16.dp))
                        Text(stringResource(R.string.search_online_subtitles), fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
        }
        items(ui.serverCards) { SubtitleCardRow(it) }
    }
}

@Composable
private fun OnlineTab(ui: SubtitleSheetUi) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = ui.query, onValueChange = { ui.query = it }, singleLine = true,
                    placeholder = { Text(stringResource(R.string.search_online_hint), fontSize = 13.sp) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_round_search_24), null) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { ui.onSearch() }),
                    shape = RoundedCornerShape(16.dp), textStyle = poppins(13),
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(onClick = ui.onSearch, modifier = Modifier.padding(start = 8.dp)) {
                    Text(stringResource(R.string.search), fontSize = 13.sp)
                }
                FilledTonalButton(onClick = ui.onRefresh, modifier = Modifier.padding(start = 4.dp)) {
                    Icon(painterResource(R.drawable.ic_round_refresh_24), null, Modifier.size(18.dp))
                }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    stringResource(R.string.all_providers) to "All",
                    "Wyzie" to "Wyzie",
                    "OpenSubtitles" to "OpenSubtitles",
                    "SubSource" to "SubSource",
                ).forEach { (label, value) ->
                    FilterChip(ui.provider == value, { ui.onProvider(value) }, { Text(label, fontSize = 12.sp) })
                }
                listOf("English", "Spanish", "French", "German", "Portuguese", "Arabic").forEach { lang ->
                    FilterChip(ui.language == lang, { ui.onLanguage(lang) }, { Text(lang, fontSize = 12.sp) })
                }
            }
        }
        if (ui.onlineLoading) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(MaterialTheme.padding.large), horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.searching_subtitles), style = poppins(13), modifier = Modifier.padding(start = 12.dp))
                }
            }
        } else {
            if (ui.noOnlineBanner) {
                item { Banner(R.drawable.ic_round_search_24, R.string.no_online_subtitles, R.string.no_online_subtitles_desc) }
            }
            items(ui.onlineCards) { SubtitleCardRow(it) }
        }
    }
}

@Composable
private fun LocalTab(ui: SubtitleSheetUi) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(16.dp)).clickable { ui.onImport() }
                    .border1(MaterialTheme.colorScheme.surfaceVariant).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconBox(R.drawable.ic_round_folder_24)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(stringResource(R.string.add_local_subtitle), color = MaterialTheme.colorScheme.onSurface, style = poppins(14, FontWeight.SemiBold))
                    Text(stringResource(R.string.add_local_subtitle_desc), color = MaterialTheme.colorScheme.onSurfaceVariant, style = poppins(12))
                }
                Icon(painterResource(R.drawable.ic_add), null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        if (ui.noLocalBanner) {
            item { Banner(R.drawable.ic_round_folder_24, R.string.no_local_subtitles, R.string.no_local_subtitles_desc) }
        }
        items(ui.localCards) { SubtitleCardRow(it) }
    }
}

@Composable
private fun SyncTab(ui: SubtitleSheetUi) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DelayCard(R.drawable.ic_round_subtitles_24, R.string.subtitle_delay_title, ui.subDelayText, ui.subDelayKind, ui.onSubDelay)
        DelayCard(R.drawable.ic_round_volume_up_24, R.string.audio_delay_title, ui.audioDelayText, ui.audioDelayKind, ui.onAudioDelay)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border1(MaterialTheme.colorScheme.surfaceVariant).padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_round_sync_24), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(R.string.sync_helper_title), color = MaterialTheme.colorScheme.onSurface,
                    style = poppins(13, FontWeight.SemiBold), modifier = Modifier.padding(start = 8.dp),
                )
            }
            Text(stringResource(R.string.sync_helper_desc), color = MaterialTheme.colorScheme.onSurfaceVariant, style = poppins(10), modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(ui.onHearingAudio, Modifier.weight(1f)) {
                    Icon(painterResource(R.drawable.ic_round_volume_up_24), null, Modifier.size(16.dp))
                    Text(stringResource(R.string.sync_hearing_audio_btn), fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp))
                }
                FilledTonalButton(ui.onSeenSubtitle, Modifier.weight(1f)) {
                    Icon(painterResource(R.drawable.ic_round_subtitles_24), null, Modifier.size(16.dp))
                    Text(stringResource(R.string.sync_seen_subtitle_btn), fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp))
                }
            }
            Text(ui.syncStatus, color = MaterialTheme.colorScheme.onSurfaceVariant, style = poppins(10), modifier = Modifier.padding(top = 8.dp))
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
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border1(MaterialTheme.colorScheme.surfaceVariant).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text(
                stringResource(title), color = MaterialTheme.colorScheme.onSurface, style = poppins(13, FontWeight.SemiBold),
                modifier = Modifier.padding(start = 8.dp),
            )
            Text(value, color = MaterialTheme.colorScheme.primary, style = poppins(14, FontWeight.Bold), modifier = Modifier.padding(start = 8.dp))
            Box(Modifier.weight(1f))
            Badge(badgeText, badgeColor)
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("-0.5s" to -500L, "-0.1s" to -100L).forEach { (label, delta) ->
                FilledTonalButton({ onDelta(delta) }, Modifier.weight(1f), contentPadding = ButtonDefaults.TextButtonContentPadding) {
                    Text(label, fontSize = 11.sp)
                }
            }
            OutlinedButton({ onDelta(null) }, Modifier.weight(1f), contentPadding = ButtonDefaults.TextButtonContentPadding) {
                Text(stringResource(R.string.sync_reset), fontSize = 11.sp)
            }
            listOf("+0.1s" to 100L, "+0.5s" to 500L).forEach { (label, delta) ->
                FilledTonalButton({ onDelta(delta) }, Modifier.weight(1f), contentPadding = ButtonDefaults.TextButtonContentPadding) {
                    Text(label, fontSize = 11.sp)
                }
            }
        }
    }
}
