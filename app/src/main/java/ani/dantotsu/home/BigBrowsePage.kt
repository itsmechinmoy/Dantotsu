package ani.dantotsu.home

import android.content.Context
import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.media.MediaListViewActivity
import ani.dantotsu.media.SearchActivity
import ani.dantotsu.settings.SettingsDialogFragment
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.adaptive.LocalScreenLayout
import ani.dantotsu.ui.components.uniqueKeys

/**
 * The top of the Anime and Manga tabs on tablets and TVs, built like the big Home: the trending
 * shows in a spotlight over their art, the page's shortcuts as pills, then its rows as wide cards.
 * The popular grid follows below it, as on the phone.
 */
@Composable
internal fun BigBrowseHeader(
    header: HomeHeaderState,
    isAnime: Boolean,
    reason: String,
    rows: List<HomeRow>,
    shortcuts: @Composable RowScope.() -> Unit,
    popular: @Composable () -> Unit,
) {
    val sizes = bigHomeSizes(LocalScreenLayout.current, LocalConfiguration.current.screenHeightDp.dp)
    val trending = header.trendingAdapter?.mediaList.orEmpty()
    val picks = remember(trending) { trending.take(SPOTLIGHT_SHOWS).map { SpotlightPick(it, reason) } }
    var shown by remember { mutableIntStateOf(0) }
    val playFocus = remember { FocusRequester() }
    // this sits in a plain view, not a Surface, so set the text colour the theme expects
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Box(Modifier.fillMaxWidth().height(sizes.spotlight)) {
            val art = picks.getOrNull(shown)?.media
            HomeBackdrop(art?.banner ?: art?.cover, 0f, art?.trailer)
            BrowseTopBar(isAnime, Modifier.align(Alignment.TopEnd).padding(top = 24.dp, end = sizes.end))
            Spotlight(
                picks, shown.coerceAtMost((picks.size - 1).coerceAtLeast(0)), { shown = it }, playFocus,
                Modifier.align(Alignment.BottomStart).padding(start = sizes.start, bottom = 8.dp, end = sizes.end),
            )
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = sizes.start, end = sizes.end),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            content = shortcuts,
        )
        rows.forEach { if (!it.gone) BrowseRow(it, sizes) }
        popular()
    }
    }
}

/** Search and the page's settings, which the phone keeps in its header. */
@Composable
private fun BrowseTopBar(isAnime: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BrowsePill(stringResource(R.string.search), R.drawable.ic_round_search_24, accent = true, onClick = { openPageSearch(context, isAnime) })
        Box(
            Modifier.size(40.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.background.copy(alpha = GLASS_ALPHA), CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.primary, CircleShape)
                .clickable {
                    val page = if (isAnime) SettingsDialogFragment.Companion.PageType.ANIME else SettingsDialogFragment.Companion.PageType.MANGA
                    SettingsDialogFragment.newInstance(page).show((context as AppCompatActivity).supportFragmentManager, "dialog")
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_round_settings_24), stringResource(R.string.settings), Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

private fun openPageSearch(context: Context, isAnime: Boolean) {
    val type = if (isAnime) "ANIME" else "MANGA"
    if (PrefManager.getVal(PrefName.AniMangaSearchDirect) && HomePageAdapterHelper.isCurrentServiceLoggedIn()) {
        context.startActivity(Intent(context, SearchActivity::class.java).putExtra("type", type))
    } else {
        SearchBottomSheet.newInstance().show((context as AppCompatActivity).supportFragmentManager, "search")
    }
}

/** A tonal pill for the page's shortcuts; a long press does what it does on the phone's chip. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BrowsePill(
    label: String,
    icon: Int? = null,
    accent: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    val colors = MaterialTheme.colorScheme
    // the accent pills sit over the art: see-through like the phone's search bar, with the theme's colour on the edge and label
    val container = if (accent) colors.background.copy(alpha = GLASS_ALPHA) else colors.onBackground.copy(alpha = 0.12f)
    val content = if (accent) colors.primary else colors.onBackground
    Row(
        Modifier.height(40.dp).clip(shape).background(container, shape)
            .border(1.dp, if (accent) colors.primary else colors.primary.copy(alpha = 0.6f), shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.size(18.dp), tint = content)
        Text(label, color = content, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** A row's title, which opens the full list as the phone's arrow does, then its cards. */
@Composable
private fun BrowseRow(row: HomeRow, sizes: BigHomeSizes) {
    val context = LocalContext.current
    val adapter = row.adapter
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            row.title, fontSize = 18.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = sizes.start).clip(RoundedCornerShape(8.dp))
                .clickable(enabled = adapter != null) {
                    MediaListViewActivity.passedMedia = ArrayList(row.media)
                    context.startActivity(Intent(context, MediaListViewActivity::class.java).putExtra("title", row.title))
                }
                .padding(horizontal = 4.dp, vertical = 2.dp),
        )
        if (adapter == null) {
            SkeletonCards(sizes)
            return@Column
        }
        val media = row.media.toList()
        val keys = remember(media) { media.uniqueKeys { it.id } }
        LazyRow(
            contentPadding = PaddingValues(start = sizes.start, end = sizes.end, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            itemsIndexed(media, key = { index, _ -> keys[index] }) { _, item -> WideCard(item, sizes, onRest = {}) }
        }
    }
}

private const val SPOTLIGHT_SHOWS = 5
private const val GLASS_ALPHA = 0.45f
