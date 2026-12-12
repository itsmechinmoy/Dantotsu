package ani.dantotsu.home

import ani.dantotsu.slideEntrance
import ani.dantotsu.setSlideIn
import android.view.animation.LayoutAnimationController
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import ani.dantotsu.ui.theme.padding
import android.content.Intent
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.FadingEdgeRecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaAdaptor
import ani.dantotsu.media.MediaListViewActivity
import ani.dantotsu.media.SearchActivity
import ani.dantotsu.settings.SettingsDialogFragment
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.statusBarHeight
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.PoppinsFamily

/** One horizontal media row (title, "more" arrow, recycler); [adapter] stays null while it is loading. */
class HomeRow(var title: String) {
    var adapter by mutableStateOf<MediaAdaptor?>(null)
    var media: MutableList<Media> = mutableListOf()
    var gone by mutableStateOf(false)

    fun load(adaptor: MediaAdaptor, list: MutableList<Media>) {
        media = list
        adapter = adaptor
    }
}

/** State behind the trending header (pager adapter, avatar and notification dot refresh ticks). */
class HomeHeaderState {
    var trendingAdapter by mutableStateOf<MediaAdaptor?>(null)
    var avatarTick by mutableIntStateOf(0)
    var notificationTick by mutableIntStateOf(0)
    var viewPager: ViewPager2? = null
}

@Composable
fun HomeRowSection(row: HomeRow) {
    if (row.gone) return
    val context = LocalContext.current
    val adapter = row.adapter
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.title, color = MaterialTheme.colorScheme.onBackground,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                modifier = Modifier.weight(1f).padding(start = 24.dp, top = 8.dp, bottom = 8.dp, end = 8.dp).alpha(if (adapter != null) 1f else 0f),
            )
            if (adapter != null) {
                Icon(
                    painterResource(eltos.simpledialogfragment.R.drawable.ic_arrow_forward), null, tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(end = 12.dp).clickable {
                        MediaListViewActivity.passedMedia = ArrayList(row.media)
                        ContextCompat.startActivity(context, Intent(context, MediaListViewActivity::class.java).putExtra("title", row.title), null)
                    }.padding(MaterialTheme.padding.small),
                )
            }
        }
        if (adapter == null) {
            Box(Modifier.fillMaxWidth().height(250.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(48.dp)) }
        } else {
            AndroidView(
                factory = { ctx ->
                    FadingEdgeRecyclerView(ctx).apply {
                        setHasFixedSize(true)
                        layoutManager = LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false).apply { initialPrefetchItemCount = 4 }
                        clipToPadding = false
                        val pad = (20 * ctx.resources.displayMetrics.density).toInt()
                        setPadding(pad, 0, pad, 0)
                        layoutAnimation = LayoutAnimationController(setSlideIn(), 0.25f)
                    }
                },
                update = { if (it.adapter !== adapter) it.adapter = adapter },
                modifier = Modifier.fillMaxWidth().height(250.dp),
            )
        }
    }
}

/** One of the two side-by-side banner buttons under the header (72dp, dimmed image, caps title, underline). */
@Composable
fun RowScope.BannerCard(title: String, image: String, dim: Float, margins: PaddingValues, onClick: () -> Unit) {
    Box(
        Modifier.weight(1f, fill = false).widthIn(max = 272.dp).fillMaxWidth().padding(margins)
            .height(72.dp).clip(RoundedCornerShape(16.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        NetworkImage(image, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(colorResource(R.color.bg_black).copy(alpha = dim)))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                title.uppercase(), color = colorResource(R.color.bg_white),
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
            )
            Box(Modifier.size(width = 64.dp, height = 2.dp).background(MaterialTheme.colorScheme.primary))
        }
    }
}

/** The old ConstraintLayout chain: two cards next to each other, the second with a 16dp bottom margin. */
@Composable
fun BannerPair(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.slideEntrance(fromSide = true).fillMaxWidth().padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.SpaceEvenly, content = content,
    )
}

val FirstBannerMargins = PaddingValues(start = 8.dp, top = 12.dp, end = 8.dp, bottom = 12.dp)
val SecondBannerMargins = PaddingValues(start = 8.dp, top = 8.dp, end = 8.dp, bottom = 16.dp)

@Composable
fun PopularHeader(title: String, includeList: Boolean, visible: Boolean, onChange: (Boolean) -> Unit) {
    var checked by remember { mutableStateOf(includeList) }
    Row(
        // slides up when the list it heads arrives
        (if (visible) Modifier.slideEntrance() else Modifier.alpha(0f)).fillMaxWidth().padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f).padding(MaterialTheme.padding.small),
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
        )
        if (HomePageAdapterHelper.isCurrentServiceLoggedIn()) {
            Text(
                stringResource(R.string.include_media_in_list), color = MaterialTheme.colorScheme.onBackground,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp),
                modifier = Modifier.padding(end = 8.dp),
            )
            Switch(checked, onCheckedChange = { checked = it; onChange(it) })
        }
    }
}

/** The trending pager with the floating search bar, avatar and notification dot over it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrendingHeader(state: HomeHeaderState, isAnime: Boolean, ready: Boolean) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val statusBar = with(density) { statusBarHeight.toDp() }
    val haptics = LocalHapticFeedback.current
    val glass = MaterialTheme.colorScheme.background.copy(alpha = 0x28 / 255f)
    val compactBottom = remember { PrefManager.getVal<Boolean>(PrefName.SmallView) }
    // old layout_trending: 16dp below the pager, or pulled up 108dp for the compact carousel
    val bottom = if (compactBottom) (-108).dp else 16.dp
    Box(
        Modifier.fillMaxWidth().layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            val height = (placeable.height + bottom.roundToPx()).coerceAtLeast(0)
            layout(placeable.width, height) { placeable.place(0, 0) }
        },
    ) {
        AndroidView(
            factory = { ctx -> ViewPager2(ctx).also { state.viewPager = it } },
            update = { pager ->
                val a = state.trendingAdapter
                if (a != null && pager.adapter !== a) pager.setupTrending(a)
            },
            modifier = Modifier.fillMaxWidth().height(464.dp + statusBar),
        )
        Row(Modifier.slideEntrance().padding(32.dp).padding(top = statusBar), verticalAlignment = Alignment.Top) {
            Box(
                Modifier.weight(1f).height(56.dp).padding(end = 8.dp).clip(RoundedCornerShape(28.dp)).background(glass)
                    .border(1.dp, MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(28.dp))
                    .clickable {
                        val type = if (isAnime) "ANIME" else "MANGA"
                        if (PrefManager.getVal(PrefName.AniMangaSearchDirect) && HomePageAdapterHelper.isCurrentServiceLoggedIn()) {
                            ContextCompat.startActivity(context, Intent(context, SearchActivity::class.java).putExtra("type", type), null)
                        } else {
                            SearchBottomSheet.newInstance().show((context as AppCompatActivity).supportFragmentManager, "search")
                        }
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    stringResource(R.string.search), color = colorResource(R.color.bg_opp),
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                    modifier = Modifier.padding(start = 20.dp),
                )
                Icon(
                    painterResource(R.drawable.ic_round_search_24), null, tint = colorResource(R.color.bg_opp),
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 16.dp),
                )
            }
            Box {
                Box(
                    Modifier.padding(top = 4.dp).size(52.dp).clip(CircleShape).background(glass)
                        .combinedClickable(
                            onClick = {
                                SettingsDialogFragment.newInstance(
                                    if (isAnime) SettingsDialogFragment.Companion.PageType.ANIME else SettingsDialogFragment.Companion.PageType.MANGA
                                ).show((context as AppCompatActivity).supportFragmentManager, "dialog")
                            },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                HomePageAdapterHelper.openCurrentServiceProfile(context)
                            },
                        )
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                ) {
                    AndroidView(
                        factory = { ctx -> ImageView(ctx) },
                        update = { img ->
                            state.avatarTick
                            HomePageAdapterHelper.bindServiceAvatar(img, ready)
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                state.notificationTick
                val show = MediaServiceType.current() == MediaServiceType.ANILIST &&
                    Anilist.unreadNotificationCount > 0 &&
                    PrefManager.getVal<Boolean>(PrefName.ShowNotificationRedDot)
                if (show) {
                    Box(Modifier.align(Alignment.BottomEnd).size(18.dp).clip(CircleShape).background(Color(0xFFC6140A)), contentAlignment = Alignment.Center) {
                        Text(Anilist.unreadNotificationCount.toString(), color = Color(0xFFF3F3F3), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        if (state.trendingAdapter == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center).padding(top = 64.dp))
        }
    }
}
