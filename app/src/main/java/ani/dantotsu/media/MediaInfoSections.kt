package ani.dantotsu.media

import ani.dantotsu.ui.components.fadeEdges
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.saveable.rememberSaveable
import ani.dantotsu.ui.theme.padding
import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.FadingEdgeRecyclerView
import ani.dantotsu.R
import ani.dantotsu.others.AnimeThemeTrack
import ani.dantotsu.others.AnimeThemeVideo
import ani.dantotsu.others.AnimeThemesRepository
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.PoppinsFamily

private val Bold14 = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)

@Composable
fun InfoHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text, color = MaterialTheme.colorScheme.onSurface,
        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
        modifier = modifier.padding(start = 32.dp, end = 32.dp, top = 8.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun InfoRow(
    label: String, value: String, onClick: (() -> Unit)? = null, onLongClick: (() -> Unit)? = null,
    stacked: Boolean = false,
    accent: Boolean = onClick != null,
    suffix: String? = null,
) {
    // old fragment_media_info TableRow: 24dp tall, dim bold label, Poppins-bold value aligned to the end
    val click = if (onClick != null || onLongClick != null) {
        Modifier.combinedClickable(onClick = { onClick?.invoke() }, onLongClick = onLongClick)
    } else Modifier
    val labelStyle = TextStyle(fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    val valueStyle = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    val valueColor = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    if (stacked) {
        Column(Modifier.fillMaxWidth().then(click)) {
            Text(label, color = MaterialTheme.colorScheme.onSurface, style = labelStyle, modifier = Modifier.alpha(0.58f))
            Text(value, color = valueColor, style = valueStyle)
        }
    } else {
        Row(Modifier.fillMaxWidth().heightIn(min = 24.dp).then(click), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = MaterialTheme.colorScheme.onSurface, style = labelStyle, modifier = Modifier.alpha(0.58f))
            Text(
                value, color = valueColor, style = valueStyle, textAlign = TextAlign.End,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
            )
            suffix?.let { Text(it, color = MaterialTheme.colorScheme.onSurface, style = valueStyle) }
        }
    }
}

/** The TableRow with the CC and microphone icons beside the subbed and dubbed episode counts. */
@Composable
fun SubDubInfoRow(sub: Int, dub: Int) {
    val color = MaterialTheme.colorScheme.onSurface
    val value = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    @Composable
    fun Count(icon: Int, count: Int) {
        Icon(painterResource(icon), null, tint = color, modifier = Modifier.size(17.dp))
        Text(count.toString(), color = color, style = value, modifier = Modifier.padding(start = 5.dp))
    }
    Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.sub_dub_label), color = color,
            style = TextStyle(fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp), modifier = Modifier.weight(1f).alpha(0.58f),
        )
        if (sub > 0) Count(R.drawable.ic_sub_cc_outline_24, sub)
        if (sub > 0 && dub > 0) Text("|", color = color, style = value, modifier = Modifier.padding(horizontal = 8.dp).alpha(0.45f))
        if (dub > 0) Count(R.drawable.ic_dub_mic_outline_24, dub)
    }
}

class InfoChip(
    val text: String,
    val icon: Int? = null,
    val alpha: Float = 1f,
    val onClick: (() -> Unit)? = null,
    val onLongClick: (() -> Unit)? = null,
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun ChipSection(title: String, chips: List<InfoChip>, titleIcon: Int? = null, onTitleClick: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(
            Modifier.then(if (onTitleClick != null) Modifier.clickable(onClick = onTitleClick) else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InfoHeading(title)
            if (titleIcon != null) Icon(painterResource(titleIcon), null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
        }
        // old item_title_chipgroup: a single horizontally scrolling ChipGroup of Material chips
        Row(
            Modifier.padding(bottom = 8.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            chips.forEach { chip ->
                Row(
                    Modifier.alpha(chip.alpha).padding(horizontal = 4.dp).height(32.dp).clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(BorderStroke(1.dp, MaterialTheme.colorScheme.primaryContainer), RoundedCornerShape(8.dp))
                        .combinedClickable(onClick = { chip.onClick?.invoke() }, onLongClick = chip.onLongClick)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (chip.icon != null) {
                        Icon(painterResource(chip.icon), null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(end = 6.dp).size(18.dp))
                    }
                    Text(chip.text, color = MaterialTheme.colorScheme.onSurface, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp))
                }
            }
        }
    }
}

/** A titled horizontal RecyclerView driven by one of the existing adapters (rebuilt whenever [key] changes). */
@Composable
fun TitledRecycler(title: String?, key: Any?, onMore: (() -> Unit)? = null, adapter: () -> RecyclerView.Adapter<*>) {
    Column(Modifier.fillMaxWidth()) {
        if (title != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f).padding(start = 32.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                )
                if (onMore != null) {
                    Icon(
                        painterResource(eltos.simpledialogfragment.R.drawable.ic_arrow_forward), null, tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(end = 16.dp).clickable(onClick = onMore).padding(MaterialTheme.padding.small),
                    )
                }
            }
        }
        val remembered = remember(key) { adapter() }
        AndroidView(
            factory = { ctx ->
                FadingEdgeRecyclerView(ctx).apply {
                    fadeEdges(horizontal = true)
                    layoutManager = LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false)
                    clipToPadding = false
                    setPadding((20 * ctx.resources.displayMetrics.density).toInt(), 0, (20 * ctx.resources.displayMetrics.density).toInt(), 0)
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                }
            },
            update = { if (it.adapter !== remembered) it.adapter = remembered },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** A titled, vertically stacked RecyclerView (used for the review cards). */
@Composable
fun VerticalCards(title: String, onMore: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f).padding(start = 32.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
            )
            Icon(painterResource(eltos.simpledialogfragment.R.drawable.ic_arrow_forward), null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(end = 16.dp).clickable(onClick = onMore).padding(MaterialTheme.padding.small))
        }
        // the old RecyclerView kept 20dp at both sides
        Column(Modifier.padding(horizontal = 20.dp)) { content() }
    }
}

@Composable
fun QuelCard(title: String, image: String?, modifier: Modifier, primaryLine: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier.height(72.dp).clip(shape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        NetworkImage(image, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.75f)))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                title.uppercase(), color = Color.White,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
            )
            Box(
                Modifier.size(width = 64.dp, height = 2.dp)
                    .background(if (primaryLine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary)
            )
        }
    }
}

@Composable
fun QuelRow(first: Triple<String, String?, () -> Unit>?, second: Triple<String, String?, () -> Unit>?) {
    // item_quels: 24dp container margin plus 8dp around each card; a lone card takes the whole row, up to 256dp
    Row(
        Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 16.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
    ) {
        first?.let { Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { QuelCard(it.first, it.second, Modifier.widthIn(max = 256.dp).fillMaxWidth(), onClick = it.third) } }
        second?.let { Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { QuelCard(it.first, it.second, Modifier.widthIn(max = 256.dp).fillMaxWidth(), primaryLine = true, onClick = it.third) } }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TrailerSection(trailerId: String, chrome: WebChromeClient) {
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        InfoHeading(stringResource(R.string.trailer))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        // must fill the box: a wrap-content WebView gives the page no height and shows nothing
                        layoutParams = android.view.ViewGroup.LayoutParams(
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        }
                        settings.userAgentString = null
                        isSoundEffectsEnabled = true
                        webChromeClient = chrome
                        val web = this
                        addJavascriptInterface(object {
                            @android.webkit.JavascriptInterface
                            fun loadVideo() {
                                (ctx as? android.app.Activity)?.runOnUiThread {
                                    web.loadDataWithBaseURL("https://www.youtube-nocookie.com", trailerPlayerHtml(trailerId), "text/html", "utf-8", null)
                                }
                            }
                        }, "Android")
                        loadDataWithBaseURL("https://www.youtube-nocookie.com", trailerPlaceholderHtml(trailerId), "text/html", "utf-8", null)
                    }
                },
                onRelease = { it.destroy() },
                modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 8.dp).widthIn(max = 384.dp).fillMaxWidth().height(216.dp).clip(RoundedCornerShape(16.dp)),
            )
        }
    }
}

class NowPlaying(val title: String, val playing: Boolean, val hasVideo: Boolean)

/** Callbacks the themes section needs from the fragment (player, audio preference, external links). */
class ThemeActions(
    val launchTrack: (AnimeThemeTrack, AnimeThemeVideo?, Boolean) -> Unit,
    val openUrl: (String) -> Unit,
    val searchYoutube: (AnimeThemeTrack) -> Unit,
    val toggleAudioOnly: () -> Boolean,
    val togglePause: () -> Unit,
    val openNowPlayingVideo: () -> Unit,
    val stop: () -> Unit,
)

@Composable
fun ThemesSection(media: Media, nowPlaying: NowPlaying?, actions: ThemeActions) {
    val anime = media.anime ?: return
    val fallback = remember(media.id) { AnimeThemesRepository.buildFallbackFromMal(media) }
    var tracks by remember(media.id) { mutableStateOf(fallback.themes) }
    var slug by remember(media.id) { mutableStateOf(fallback.animeSlug ?: anime.slug) }
    var expanded by remember(media.id) { mutableStateOf(false) }
    var audioOnly by remember { mutableStateOf(PrefManager.getVal<Boolean>(PrefName.AnimeThemesAudioOnly)) }
    val selected = remember(media.id) { mutableStateMapOf<String, AnimeThemeVideo>() }
    LaunchedEffect(media.id) {
        val collection = AnimeThemesRepository.getThemes(media)
        if (collection.themes.isNotEmpty()) {
            tracks = collection.themes
            slug = collection.animeSlug ?: slug
        }
    }
    if (tracks.isEmpty()) return

    val externalUrl = when {
        !slug.isNullOrBlank() -> "https://animethemes.moe/anime/$slug"
        media.idMAL != null -> "https://myanimelist.net/anime/${media.idMAL}"
        else -> null
    }
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        ThemesHeader(audioOnly, externalUrl, actions) { audioOnly = it }
        if (nowPlaying != null) NowPlayingBar(nowPlaying, actions)
        Spacer(Modifier.height(8.dp))
        val shown = if (expanded || tracks.size <= 6) tracks else tracks.take(6)
        listOf(R.string.opening to shown.filter { it.type != "ED" }, R.string.ending to shown.filter { it.type == "ED" }).forEach { (titleRes, list) ->
            ThemeGroup(titleRes, list, selected, actions)
        }
        if (tracks.size > 6) {
            TextButton(onClick = { expanded = !expanded }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp)) {
                Text(
                    if (expanded) stringResource(R.string.show_less) else stringResource(R.string.show_all_count, tracks.size),
                    fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun ThemesHeader(audioOnly: Boolean, externalUrl: String?, actions: ThemeActions, onAudioOnly: (Boolean) -> Unit) {
    Row(Modifier.padding(start = 32.dp, end = 24.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.themes), color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f),
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
        )
        Icon(
            painterResource(R.drawable.ic_round_audiotrack_24), null,
            tint = if (audioOnly) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.alpha(if (audioOnly) 1f else 0.65f).size(36.dp).clickable { onAudioOnly(actions.toggleAudioOnly()) }.padding(6.dp),
        )
        if (externalUrl != null) {
            Icon(
                painterResource(R.drawable.ic_open_24), null, tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp).clickable { actions.openUrl(externalUrl) }.padding(6.dp),
            )
        }
    }
}

@Composable
private fun NowPlayingBar(nowPlaying: NowPlaying, actions: ThemeActions) {
    val tint = MaterialTheme.colorScheme.onSecondaryContainer
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp).clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_round_audiotrack_24), null, tint = tint, modifier = Modifier.size(20.dp))
        Text(
            nowPlaying.title, color = tint, fontSize = 13.sp, fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        NowPlayingButton(if (nowPlaying.playing) R.drawable.ic_round_pause_24 else R.drawable.ic_round_play_arrow_24, tint, actions.togglePause)
        if (nowPlaying.hasVideo) NowPlayingButton(R.drawable.ic_round_play_circle_24, tint, actions.openNowPlayingVideo)
        NowPlayingButton(R.drawable.ic_round_close_24, tint, actions.stop)
    }
}

@Composable
private fun NowPlayingButton(icon: Int, tint: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(36.dp).clickable(onClick = onClick).padding(6.dp))
}

@Composable
private fun ThemeGroup(titleRes: Int, list: List<AnimeThemeTrack>, selected: MutableMap<String, AnimeThemeVideo>, actions: ThemeActions) {
    if (list.isEmpty()) return
    // the old label was built in code with its padding in raw pixels, inside the 16dp list margin
    val density = LocalDensity.current
    Text(
        stringResource(titleRes), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
        fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold,
        modifier = with(density) { Modifier.padding(start = 16.dp + 24.toDp(), end = 16.dp + 24.toDp(), top = 12.toDp(), bottom = 8.toDp()) },
    )
    list.forEach { track ->
        ThemeSongRow(
            track = track,
            onPlay = { actions.launchTrack(track, selected[track.slug], PrefManager.getVal(PrefName.AnimeThemesAudioOnly)) },
            onSelect = { vid, audio ->
                selected[track.slug] = vid
                actions.launchTrack(track, vid, audio)
            },
            onYoutube = { actions.searchYoutube(track) },
            selected = selected[track.slug],
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ThemeSongRow(
    track: AnimeThemeTrack,
    selected: AnimeThemeVideo?,
    onPlay: () -> Unit,
    onSelect: (AnimeThemeVideo, Boolean) -> Unit,
    onYoutube: () -> Unit,
) {
    var menu by rememberSaveable { mutableStateOf(false) }
    val isEd = track.type == "ED"
    val subtitle = buildList {
        track.artist?.takeIf { it.isNotBlank() }?.let { add(it) }
        track.primaryEpisodes?.let { add("eps $it") }
        if (track.hasSpoiler) add("Spoiler")
    }.joinToString(" · ")
    val hasVariants = track.entries.sumOf { it.videos.size } > 1 || track.primaryVideo?.audioUrl != null
    // item_theme_song: an outlined card 24dp from the edges, 8dp between cards
    val shape = RoundedCornerShape(14.dp)
    Box(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainer)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                .combinedClickable(onClick = onPlay, onLongClick = { menu = true }).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.clip(RoundedCornerShape(16.dp))
                    .background(if (isEd) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    track.slug, fontSize = 12.sp, fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold,
                    color = if (isEd) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
                Text(
                    track.songTitle, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp,
                    fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotEmpty()) Text(
                    subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, fontFamily = PoppinsFamily,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.alpha(0.78f),
                )
            }
            if (hasVariants) Icon(
                painterResource(R.drawable.ic_round_audiotrack_24), null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp).clickable { menu = true }.padding(6.dp),
            )
            Icon(
                painterResource(R.drawable.ic_round_play_arrow_24), null, tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primaryContainer)
                    .clickable(onClick = onPlay).padding(7.dp),
            )
        }
        ani.dantotsu.ui.components.AppDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            track.entries.forEachIndexed { entryIdx, entry ->
                val prefix = entry.version?.let { "v$it" } ?: "v${entryIdx + 1}"
                entry.videos.forEach { vid ->
                    DropdownMenuItem(
                        text = { Text((if (selected == vid) "✓ " else "") + "$prefix · ${vid.label}") },
                        onClick = { menu = false; onSelect(vid, false) },
                    )
                    if (!vid.audioUrl.isNullOrBlank()) {
                        DropdownMenuItem(text = { Text("$prefix Audio only") }, onClick = { menu = false; onSelect(vid, true) })
                    }
                }
            }
            DropdownMenuItem(text = { Text(stringResource(R.string.search_on_youtube)) }, onClick = { menu = false; onYoutube() })
        }
    }
}
