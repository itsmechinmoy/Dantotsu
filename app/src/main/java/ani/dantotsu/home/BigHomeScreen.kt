package ani.dantotsu.home

import androidx.compose.runtime.CompositionLocalProvider
import ani.dantotsu.ui.tv.LocalFocusMemory
import ani.dantotsu.ui.tv.rememberFocusMemory
import ani.dantotsu.ui.tv.rememberedFocus
import android.content.Intent
import android.widget.ImageView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.media.anime.savedProgress
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.media.Media
import ani.dantotsu.profile.notification.NotificationActivity
import ani.dantotsu.ui.adaptive.LocalScreenLayout
import ani.dantotsu.ui.adaptive.ScreenLayout
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.uniqueKeys

/** Sizes that differ between a TV, seen from the sofa, and a tablet in the hand. */
class BigHomeSizes(
    val start: Dp,
    val end: Dp,
    val cardWidth: Dp,
    val cardHeight: Dp,
    val spotlight: Dp,
    val focusScale: Float,
)

// TV sizes follow Saikou Neo's 960 x 540 dp design with 196 x 110 dp cards. The spotlight takes about half the
// height, as Netflix's does, so the first row is on screen; a TV keeps a little more for its ~320 dp of text and buttons.
internal fun bigHomeSizes(layout: ScreenLayout, height: Dp) = if (layout == ScreenLayout.TV) {
    BigHomeSizes(24.dp, 48.dp, 196.dp, 110.dp, height * 0.62f, 1.05f)
} else {
    BigHomeSizes(32.dp, 32.dp, 236.dp, 133.dp, height * 0.5f, 1f)
}

/**
 * Home on tablets and TVs: a spotlight on a show from the user's lists over its art, then the same
 * rows as the phone's Home, in the user's order, as rows of wide cards. Resting on a card shows its
 * art behind the rows.
 */
@Composable
fun BigHomeScreen(state: HomeScreenState) {
    val layout = LocalScreenLayout.current
    val picks = spotlightPicks(state)
    var shown by remember { mutableIntStateOf(0) }
    var rested by remember { mutableStateOf<Media?>(null) }
    val list = rememberLazyListState()
    val browsing by remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0 } }
    val playFocus = remember { FocusRequester() }
    val art = (if (browsing) rested else null) ?: picks.getOrNull(shown)?.media ?: rested
    LaunchedEffect(layout, picks.isNotEmpty()) {
        // a TV starts on the spotlight's main button, so OK plays straight away
        if (layout == ScreenLayout.TV && picks.isNotEmpty()) runCatching { playFocus.requestFocus() }
    }
    val focusMemory = rememberFocusMemory()
    // text and icons without their own colour follow the theme, not Compose's default black
    CompositionLocalProvider(LocalFocusMemory provides focusMemory, LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val sizes = bigHomeSizes(layout, maxHeight)
        // the trailer plays only for the spotlight, not behind the rows
        val trailer = if (browsing) null else picks.getOrNull(shown)?.media?.trailer
        HomeBackdrop(art?.banner ?: art?.cover, if (browsing) 1f else 0f, trailer)
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            item(key = "spotlight") {
                SpotlightArea(state, picks, shown.coerceAtMost((picks.size - 1).coerceAtLeast(0)), { shown = it }, playFocus, sizes)
            }
            homeSections(state, sizes) { rested = it }
        }
    }
    }
}

/** The rows in the user's order, leaving out the ones they hid; section 7 is the status stories. */
private fun LazyListScope.homeSections(state: HomeScreenState, sizes: BigHomeSizes, onRest: (Media) -> Unit) {
    state.order.forEach { index ->
        if (!state.shown.getOrElse(index) { true }) return@forEach
        if (index == STATUS_SECTION) {
            item(key = "status") { StatusSection(state, true) }
            return@forEach
        }
        val row = state.rows.getOrNull(index) ?: return@forEach
        item(key = "row$index") { if (row.visible) BigMediaRow(row, sizes, onRest) }
    }
    item(key = "hidden") { if (state.hidden.visible) BigMediaRow(state.hidden, sizes, onRest) }
}

/**
 * Up to five shows for the spotlight: what the user is watching, else what's recommended to them,
 * else what they plan to watch.
 */
@Composable
private fun spotlightPicks(state: HomeScreenState): List<SpotlightPick> {
    val sources = listOf(
        CONTINUE_SECTION to stringResource(R.string.continue_watching),
        RECOMMENDED_SECTION to stringResource(R.string.recommended),
        PLANNED_SECTION to stringResource(R.string.planned_anime),
    )
    // reading each row's tick recomposes this when the row's list changes
    val lists = sources.map { (index, reason) ->
        val row = state.rows.getOrNull(index)
        row?.mediaTick
        reason to row?.media.orEmpty()
    }
    val (reason, media) = lists.firstOrNull { it.second.isNotEmpty() } ?: return emptyList()
    return media.take(SPOTLIGHT_SHOWS).map { SpotlightPick(it, reason) }
}

@Composable
private fun SpotlightArea(
    state: HomeScreenState,
    picks: List<SpotlightPick>,
    shown: Int,
    onShow: (Int) -> Unit,
    playFocus: FocusRequester,
    sizes: BigHomeSizes,
) {
    Box(Modifier.fillMaxWidth().height(sizes.spotlight)) {
        HomeTopBar(state, Modifier.align(Alignment.TopEnd).padding(top = 24.dp, end = sizes.end))
        if (picks.isEmpty()) {
            Text(
                stringResource(R.string.welcome_user, state.userName),
                fontSize = 30.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = sizes.start, bottom = 24.dp),
            )
        } else {
            Spotlight(
                picks, shown, onShow, playFocus,
                Modifier.align(Alignment.BottomStart).padding(start = sizes.start, bottom = 8.dp, end = sizes.end),
            )
        }
    }
}

/**
 * What the phone's Home header offers, in one line: the user's totals, the anime and manga lists,
 * refresh and notifications. The profile picture lives in the side menu.
 */
@Composable
private fun HomeTopBar(state: HomeScreenState, modifier: Modifier) {
    val context = LocalContext.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.rateLimitVisible) Text(state.rateLimitText, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
        if (state.userLoaded) {
            Text(
                listOfNotNull(
                    state.episodes.takeIf { state.showEpisodes && it.isNotBlank() }?.let { stringResource(R.string.home_episodes_total, it) },
                    state.chapters.takeIf { it.isNotBlank() }?.let { stringResource(R.string.home_chapters_total, it) },
                ).joinToString(" · "),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
            )
        }
        if (state.animeListVisible) SmallPill(stringResource(state.animeListLabel), state.onAnimeList)
        SmallPill(stringResource(R.string.manga_list), state.onMangaList)
        RoundIconButton(R.drawable.ic_round_refresh_24, stringResource(R.string.refresh), state.onRefresh)
        Box {
            RoundIconButton(R.drawable.ic_round_notifications_none_24, stringResource(R.string.notifications)) {
                context.startActivity(Intent(context, NotificationActivity::class.java))
            }
            if (state.notificationVisible && state.notificationCount > 0) {
                NotificationBadge(state.notificationCount, Modifier.align(Alignment.TopEnd))
            }
        }
    }
}

@Composable
private fun SmallPill(label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier.height(36.dp).clip(shape).background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f), shape)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), shape)
            .clickable(onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = MaterialTheme.colorScheme.onBackground, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun RoundIconButton(icon: Int, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f), CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), label, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onBackground)
    }
}

/** A row's title, which opens the full list like the phone's, then its cards. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BigMediaRow(row: HomeMediaRow, sizes: BigHomeSizes, onRest: (Media) -> Unit) {
    row.mediaTick
    val media = row.media.orEmpty().toList()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            row.title, color = MaterialTheme.colorScheme.onBackground,
            fontSize = 18.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = sizes.start)
                .clip(RoundedCornerShape(8.dp))
                .combinedClickable(onClick = row.onMore, onLongClick = row.onTitleLongClick)
                .padding(horizontal = 4.dp, vertical = 2.dp),
        )
        when {
            row.loading -> SkeletonCards(sizes)
            media.isEmpty() -> EmptyRow(row, sizes)
            else -> CardRow(row, media, sizes, onRest)
        }
    }
}

@Composable
private fun CardRow(row: HomeMediaRow, media: List<Media>, sizes: BigHomeSizes, onRest: (Media) -> Unit) {
    val list = rememberLazyListState()
    val nearEnd by remember(media.size) {
        derivedStateOf { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= media.size - END_REACH }
    }
    LaunchedEffect(nearEnd) { if (nearEnd) row.onEndReached?.invoke() }
    val keys = remember(media) { media.uniqueKeys { it.id } }
    LazyRow(
        state = list,
        contentPadding = PaddingValues(start = sizes.start, end = sizes.end, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        itemsIndexed(media, key = { index, _ -> keys[index] }) { index, item ->
            WideCard(item, sizes, onRest, Modifier.rememberedFocus(row.title to keys[index]))
        }
    }
}

/** A show as a wide card: its banner, title, and how far the user is or what it is. */
@Composable
internal fun WideCard(media: Media, sizes: BigHomeSizes, onRest: (Media) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) sizes.focusScale else 1f, label = "cardScale")
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier.size(sizes.cardWidth, sizes.cardHeight)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant, shape)
            .onFocusChanged { if (it.isFocused) onRest(media) }
            .clickable(interactionSource = interaction, indication = ripple()) { openMedia(context, media) },
    ) {
        NetworkImage(media.banner ?: media.cover, Modifier.fillMaxSize(), ImageView.ScaleType.CENTER_CROP)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.88f))))
        CardText(media, Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 12.dp, bottom = 10.dp))
    }
}

@Composable
private fun CardText(media: Media, modifier: Modifier) {
    val context = LocalContext.current
    val progress = media.userProgress ?: 0
    val total = media.anime?.totalEpisodes ?: media.manga?.totalChapters
    val resume = remember(media.id, progress) { resumePoint(media, progress) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            media.userPreferredName, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        val line = when {
            resume != null && media.anime != null -> stringResource(
                R.string.card_resume_episode, resume.number, clock(resume.done), clock(resume.length), resume.percent,
            )
            resume != null -> stringResource(R.string.card_resume_chapter, resume.number, resume.done, resume.length, resume.percent)
            progress > 0 -> stringResource(R.string.card_progress, progress, total?.toString() ?: "?")
            else -> metaLine(context, media)
        }
        Text(line, color = Color.White.copy(alpha = 0.75f), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // how far into the episode or chapter to resume, as the player and reader saved it; else the list progress
        when {
            resume != null -> ProgressLine(resume.fraction)
            progress > 0 && total != null && total > 0 -> ProgressLine(progress.toFloat() / total)
        }
    }
}

/**
 * The episode or chapter the user is part-way through and how far in they are (0..1), or null when
 * there is none. It is the one the details page would resume: the next after the list progress, or a
 * later one last opened in the app.
 */
private fun resumePoint(media: Media, progress: Int): ResumePoint? {
    val opened = if (media.anime != null) {
        PrefManager.getNullableCustomVal("${media.id}_current_ep", null, String::class.java)
            ?.let { MediaNameAdapter.findEpisodeNumber(it)?.toInt() ?: it.toIntOrNull() }
    } else {
        PrefManager.getNullableCustomVal("${media.id}_current_chp", null, String::class.java)
            ?.let { MediaNameAdapter.findChapterNumber(it)?.toInt() ?: it.toIntOrNull() }
            ?: PrefManager.getNullableCustomVal("${media.id}_current_chp_num", null, String::class.java)?.toIntOrNull()
    }
    val number = maxOf(progress + 1, opened ?: 0)
    val (done, length) = savedProgress(media.id, number.toString()) ?: return null
    val point = ResumePoint(number, done, length)
    return if (point.fraction > 0f && point.fraction < 0.98f) point else null
}

/** How far into episode or chapter [number] the user is: [done] of [length] milliseconds or pages. */
private class ResumePoint(val number: Int, val done: Long, val length: Long) {
    val fraction = done.toFloat() / length
    val percent = (fraction * 100).toInt()
}

/** A position in milliseconds as m:ss, or h:mm:ss from an hour up. */
private fun clock(ms: Long): String {
    val total = ms / 1000
    val (h, m, s) = Triple(total / 3600, total / 60 % 60, total % 60)
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

@Composable
private fun ProgressLine(fraction: Float) {
    Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f))) {
        Box(
            Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(4.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}

@Composable
internal fun SkeletonCards(sizes: BigHomeSizes) {
    Row(Modifier.padding(start = sizes.start, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        repeat(SKELETON_CARDS) {
            Box(
                Modifier.size(sizes.cardWidth, sizes.cardHeight).clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f)),
            )
        }
    }
}

/** What the phone shows for an empty row: a line, and a way to go and find something. */
@Composable
private fun EmptyRow(row: HomeMediaRow, sizes: BigHomeSizes) {
    Row(
        Modifier.padding(start = sizes.start).height(sizes.cardHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(row.emptyText), color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f), fontSize = 14.sp)
        val browse = row.browseText
        val onBrowse = row.onBrowse
        if (browse != null && onBrowse != null) SmallPill(stringResource(browse), onBrowse)
    }
}

private const val CONTINUE_SECTION = 0
private const val PLANNED_SECTION = 2
private const val RECOMMENDED_SECTION = 6
private const val STATUS_SECTION = 7
private const val SPOTLIGHT_SHOWS = 5
private const val SKELETON_CARDS = 5
private const val END_REACH = 3
