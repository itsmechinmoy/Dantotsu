package ani.dantotsu.home

import ani.dantotsu.ui.components.fadeEdges
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.draw.clipToBounds
import ani.dantotsu.slideEntrance
import ani.dantotsu.setSlideIn
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.border
import android.view.animation.LayoutAnimationController
import ani.dantotsu.ui.theme.padding
import android.app.Activity
import android.graphics.drawable.Animatable
import android.view.View
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import ani.dantotsu.ui.components.ProgressSpinner
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.FadingEdgeRecyclerView
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaAdaptor
import ani.dantotsu.others.SkeletonView
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.statusBarHeight
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.PoppinsFamily
import com.flaviofaria.kenburnsview.KenBurnsView

/** One media row on the home page: loading skeleton, empty state, or a horizontal list. */
class HomeMediaRow(
    val title: String,
    @DrawableRes val emptyIcon: Int,
    @StringRes val emptyText: Int,
    @StringRes val browseText: Int? = null,
    val onBrowse: (() -> Unit)? = null,
) {
    var visible by mutableStateOf(true)
    var loading by mutableStateOf(true)
    var empty by mutableStateOf(false)
    var adapter by mutableStateOf<MediaAdaptor?>(null)
    var media: ArrayList<Media>? = null

    /** Goes up whenever [media] changes, so screens that read the list itself redraw. */
    var mediaTick by mutableIntStateOf(0)
    var onMore: () -> Unit = {}
    var onTitleLongClick: (() -> Unit)? = null
    var onEndReached: (() -> Unit)? = null

    fun submit(list: ArrayList<Media>, activity: androidx.fragment.app.FragmentActivity) {
        val current = adapter
        if (current != null && current.type == 0 && current.mediaList === list) {
            current.notifyDataSetChanged()
        } else {
            adapter = MediaAdaptor(0, list, activity)
        }
        media = list
        mediaTick++
    }
}

class HomeScreenState(hiddenTitle: String) {
    var userName by mutableStateOf("")
    var showEpisodes by mutableStateOf(true)
    var episodes by mutableStateOf("")
    var chapters by mutableStateOf("")
    var notificationCount by mutableIntStateOf(0)
    var notificationVisible by mutableStateOf(false)
    var bannerUrl by mutableStateOf<String?>(null)
    var bannerTick by mutableIntStateOf(0)
    var avatarTick by mutableIntStateOf(0)
    var userLoaded by mutableStateOf(false)
    var userDataLoading by mutableStateOf(true)

    var animeListLabel by mutableIntStateOf(R.string.anime_list)
    var animeListVisible by mutableStateOf(true)
    var animeListImage by mutableStateOf("https://bit.ly/31bsIHq")
    var mangaListImage by mutableStateOf("https://bit.ly/2ZGfcuG")

    var rateLimitVisible by mutableStateOf(false)
    var rateLimitProgress by mutableStateOf(false)
    var rateLimitText by mutableStateOf("")

    var refreshing by mutableStateOf(false)
    var empty by mutableStateOf(false)
    var emptyTick by mutableIntStateOf(0)

    /** Media rows by section index; index 7 (status stories) is [status] instead. */
    var rows: List<HomeMediaRow?> = emptyList()
    var order by mutableStateOf((0 until 9).toList())
    var shown by mutableStateOf(List(9) { true })

    val hidden = HomeMediaRow(hiddenTitle, R.drawable.ic_round_movie_filter_24, R.string.empty).also {
        it.visible = false
        it.loading = false
    }

    var statusVisible by mutableStateOf(false)
    var statusLoading by mutableStateOf(true)
    var statusAdapter by mutableStateOf<RecyclerView.Adapter<*>?>(null)

    var onAnimeList: () -> Unit = {}
    var onMangaList: () -> Unit = {}
    var onSearch: () -> Unit = {}
    var onSettings: () -> Unit = {}
    var onProfile: () -> Unit = {}
    var onRefresh: () -> Unit = {}
    var onDantotsuClick: () -> Unit = {}
    var onBottomEdge: (Boolean) -> Unit = {}
    var onHiddenMore: () -> Unit = {}
}

@Composable
private fun HomeText(text: String, size: Int, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Bold, color: Color = MaterialTheme.colorScheme.onBackground) =
    Text(text, color = color, modifier = modifier, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = weight, fontSize = size.sp))

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SectionTitle(title: String, onMore: () -> Unit, onLongClick: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            title, color = MaterialTheme.colorScheme.onBackground,
            style = ani.dantotsu.ui.components.emphasized(TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp)),
            modifier = Modifier.weight(1f).padding(start = 24.dp)
                .combinedClickable(onClick = {}, onLongClick = onLongClick).padding(MaterialTheme.padding.small),
        )
        Icon(
            painterResource(eltos.simpledialogfragment.R.drawable.ic_arrow_forward), null, tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(end = 8.dp).clickable { onMore() }.padding(MaterialTheme.padding.small),
        )
    }
}

@Composable
private fun MediaRecycler(row: HomeMediaRow, adapter: MediaAdaptor) {
    AndroidView(
        factory = { ctx ->
            FadingEdgeRecyclerView(ctx).apply {
                fadeEdges(horizontal = true)
                layoutManager = LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false)
                clipToPadding = false
                val pad = (20 * ctx.resources.displayMetrics.density).toInt()
                setPadding(pad, 0, pad, 0)
                layoutAnimation = LayoutAnimationController(setSlideIn(), 0.25f)
                addOnScrollListener(object : RecyclerView.OnScrollListener() {
                    override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                        if (!recyclerView.canScrollHorizontally(1)) row.onEndReached?.invoke()
                    }
                })
            }
        },
        update = { if (it.adapter !== adapter) it.adapter = adapter },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun EmptyState(row: HomeMediaRow) {
    val favourites = row.emptyText == R.string.empty_fav
    val wideText = row.emptyText == R.string.no_missing_sequels || row.emptyText == R.string.get_recommendations
    Column(Modifier.fillMaxWidth().height(250.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(
            painterResource(row.emptyIcon), null,
            tint = if (favourites) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.size(32.dp).alpha(if (favourites) 1f else 0.58f),
        )
        Text(
            stringResource(row.emptyText), color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center,
            modifier = Modifier.padding(if (wideText) 16.dp else 0.dp)
                .padding(horizontal = if (favourites) 32.dp else 0.dp).alpha(0.58f),
        )
        if (row.browseText != null) {
            Button(onClick = { row.onBrowse?.invoke() }, shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(top = 12.dp).width(128.dp)) {
                Text(stringResource(row.browseText), textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
fun HomeMediaSection(row: HomeMediaRow, visible: Boolean = true, minHeight: Dp = 250.dp) {
    if (!visible || !row.visible) return
    Column(Modifier.fillMaxWidth()) {
        SectionTitle(row.title, row.onMore, row.onTitleLongClick)
        Box(Modifier.fillMaxWidth().heightIn(min = minHeight), contentAlignment = Alignment.Center) {
            val adapter = row.adapter
            when {
                row.loading -> AndroidView({ SkeletonView(it).apply { tag = "covers" } }, Modifier.fillMaxWidth())
                row.empty -> EmptyState(row)
                adapter != null -> MediaRecycler(row, adapter)
            }
        }
    }
}

@Composable
internal fun StatusSection(state: HomeScreenState, visible: Boolean) {
    if (!visible || !state.statusVisible) return
    Box(Modifier.fillMaxWidth().heightIn(min = 120.dp).padding(vertical = 8.dp)) {
        val adapter = state.statusAdapter
        if (state.statusLoading || adapter == null) {
            AndroidView({ SkeletonView(it).apply { tag = "circles" } }, Modifier.fillMaxWidth())
        } else {
            AndroidView(
                factory = { ctx ->
                    FadingEdgeRecyclerView(ctx).apply {
                        fadeEdges(horizontal = true)
                        layoutManager = LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false)
                        clipToPadding = false
                        val pad = (20 * ctx.resources.displayMetrics.density).toInt()
                        setPadding(pad, 0, pad, 0)
                        layoutAnimation = LayoutAnimationController(setSlideIn(), 0.25f)
                    }
                },
                update = { if (it.adapter !== adapter) it.adapter = adapter },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun HomeHeader(state: HomeScreenState) {
    val density = LocalDensity.current
    val statusBar = with(density) { statusBarHeight.toDp() }
    val navBg = colorResource(R.color.nav_bg_inv)
    val animated = remember { PrefManager.getVal<Boolean>(PrefName.BannerAnimations) }
    Box(Modifier.fillMaxWidth()) {
        AndroidView(
            factory = { ctx -> if (animated) KenBurnsView(ctx) else ImageView(ctx) },
            update = { img ->
                img as ImageView
                img.scaleType = ImageView.ScaleType.CENTER_CROP
                state.bannerTick
                val url = state.bannerUrl
                if (url != null) {
                    blurImage(img, url)
                } else {
                    com.bumptech.glide.Glide.with(img).clear(img)
                    img.setImageDrawable(null)
                }
            },
            modifier = Modifier.fillMaxWidth().height(216.dp + statusBar).clipToBounds(),
        )
        val background = MaterialTheme.colorScheme.background
        Box(
            Modifier.matchParentSize().drawBehind {
                drawRect(
                    Brush.verticalGradient(
                        listOf(background.copy(alpha = 0f), background),
                        // solid by the foot of the picture, or a taller header leaves a hard edge there
                        startY = -94.dp.toPx(), endY = (216.dp + statusBar).toPx(),
                    )
                )
            }
        )
        Column(Modifier.padding(top = statusBar)) {
            Row(Modifier.fillMaxWidth().padding(MaterialTheme.padding.extraLarge), verticalAlignment = Alignment.Top) {
                Box(Modifier.weight(1f).heightIn(min = 64.dp)) {
                    if (state.userLoaded) {
                        Column(Modifier.slideEntrance()) {
                            HomeText(state.userName, 16, Modifier.padding(bottom = 0.dp))
                            if (state.showEpisodes) {
                                Row {
                                    Text(stringResource(R.string.episodes_watched), fontSize = 12.sp, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.alignByBaseline().alpha(0.58f))
                                    ani.dantotsu.ui.components.RollingText(state.episodes, TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp), MaterialTheme.colorScheme.primary, Modifier.alignByBaseline().padding(start = 4.dp))
                                }
                            }
                            Row {
                                Text(stringResource(R.string.chapters_read), fontSize = 12.sp, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.alignByBaseline().alpha(0.58f))
                                ani.dantotsu.ui.components.RollingText(state.chapters, TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp), MaterialTheme.colorScheme.primary, Modifier.alignByBaseline().padding(start = 4.dp))
                            }
                        }
                    }
                    if (state.userDataLoading) {
                        ani.dantotsu.ui.components.AppLinearProgress(Modifier.fillMaxWidth().padding(end = 16.dp).align(Alignment.Center))
                    }
                }
                Box(Modifier.padding(end = 10.dp, top = 4.dp).size(52.dp).padding(1.dp).clip(CircleShape).background(navBg)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape).clickable { state.onSearch() }, contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_round_search_24), null, tint = Color.White, modifier = Modifier.size(28.dp))
                }
                Box(Modifier.slideEntrance()) {
                    val haptics = LocalHapticFeedback.current
                    @OptIn(ExperimentalFoundationApi::class)
                    Box(
                        Modifier.padding(top = 4.dp).size(52.dp).clip(ani.dantotsu.ui.components.avatarShape()).background(navBg)
                            .combinedClickable(
                                onClick = { state.onSettings() },
                                onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); state.onProfile() },
                            ),
                    ) {
                        AndroidView(
                            factory = { ctx -> ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER; setImageResource(R.drawable.ic_round_settings_24) } },
                            update = { state.avatarTick; HomePageAdapterHelper.bindServiceAvatar(it) },
                            modifier = Modifier.fillMaxSize(),
                        )
                        // the MaterialCardView outline sat on top of the picture
                        Box(Modifier.matchParentSize().border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape))
                    }
                    if (state.notificationVisible) NotificationBadge(state.notificationCount, Modifier.align(Alignment.BottomEnd))
                }
            }
            if (state.userLoaded) {
                BannerPair {
                    if (state.animeListVisible) {
                        BannerCard(stringResource(state.animeListLabel), state.animeListImage, 0.6f, order = 0) { state.onAnimeList() }
                    }
                    BannerCard(stringResource(R.string.manga_list), state.mangaListImage, 0.6f, order = 1) { state.onMangaList() }
                }
            }
        }
    }
}

@Composable
private fun Banner(text: String, progress: Boolean) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (progress) ProgressSpinner(Modifier.padding(end = 10.dp).size(16.dp), strokeWidth = 2.dp)
            Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, fontFamily = PoppinsFamily)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(state: HomeScreenState, bottomInset: Int) {
    val scroll = rememberScrollState()
    LaunchedEffect(scroll) {
        snapshotFlow { scroll.canScrollForward }.collect { state.onBottomEdge(!it) }
    }
    ani.dantotsu.ui.components.AppPullToRefreshBox(isRefreshing = state.refreshing, onRefresh = { state.onRefresh() }, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            HomeHeader(state)
            if (state.rateLimitVisible) Banner(state.rateLimitText, state.rateLimitProgress)
            if (7 !in state.order) StatusSection(state, state.shown.getOrElse(7) { true })
            HomeMediaSection(state.hidden, minHeight = 0.dp)
            state.order.forEach { i ->
                val shown = state.shown.getOrElse(i) { true }
                if (i == 7) StatusSection(state, shown) else state.rows.getOrNull(i)?.let { HomeMediaSection(it, shown) }
            }
            if (state.empty) {
                Column(Modifier.fillMaxWidth()) {
                    AndroidView(
                        factory = { ctx ->
                            ImageView(ctx).apply {
                                scaleType = ImageView.ScaleType.CENTER_CROP
                                contentDescription = ctx.getString(R.string.app_name)
                                (32 * ctx.resources.displayMetrics.density).toInt().let { setPadding(it, it, it, it) }
                                setImageResource(R.drawable.anim_splash)
                                setOnClickListener { (drawable as? Animatable)?.start(); state.onDantotsuClick() }
                            }
                        },
                        update = { state.emptyTick; (it.drawable as? Animatable)?.start() },
                        modifier = Modifier.fillMaxWidth().height(480.dp),
                    )
                    Text(
                        stringResource(R.string.app_name), color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Thin, fontSize = 64.sp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
                    )
                }
            }
            Box(Modifier.height(128.dp + with(LocalDensity.current) { bottomInset.toDp() }))
        }
    }
}
