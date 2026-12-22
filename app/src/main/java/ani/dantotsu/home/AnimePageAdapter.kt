package ani.dantotsu.home

import ani.dantotsu.ui.components.SeasonSwitcher
import ani.dantotsu.ui.theme.LocalExpressive
import ani.dantotsu.ui.theme.PoppinsFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import android.content.Intent
import android.view.ViewGroup
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.MutableLiveData
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.R
import ani.dantotsu.ui.adaptive.screenLayout
import ani.dantotsu.media.CalendarActivity
import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.getAppString
import ani.dantotsu.media.GenreActivity
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaAdaptor
import ani.dantotsu.px
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.components.ComposeItemHolder

class AnimePageAdapter : RecyclerView.Adapter<ComposeItemHolder>() {
    val ready = MutableLiveData(false)
    private val header = HomeHeaderState()
    private var readyState by mutableStateOf(false)
    /** Comick has its own anime catalog, genres and schedule, but no movie or favourite feeds. */
    private val comick = MediaServiceType.current() == MediaServiceType.COMICK
    private val recently = HomeRow(getAppString(if (comick) R.string.trending_anime else R.string.updated))
    private val movies = HomeRow(getAppString(R.string.trending_movies)).apply { gone = comick }
    private val topRated = HomeRow(getAppString(R.string.top_rated))
    private val mostFav = HomeRow(getAppString(R.string.most_favourite)).apply { gone = comick }
    private var popularVisible by mutableStateOf(false)
    private var seasonsVisible by mutableStateOf(false)

    val trendingViewPager: ViewPager2? get() = header.viewPager

    lateinit var onSeasonClick: ((Int) -> Unit)
    lateinit var onSeasonLongClick: ((Int) -> Boolean)
    lateinit var onIncludeListClick: ((Boolean) -> Unit)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ComposeItemHolder =
        ComposeItemHolder.create(parent, matchWidth = true).also {
            (it.itemView.layoutParams as ViewGroup.MarginLayoutParams).apply {
                marginStart = (-16f).px
                marginEnd = (-16f).px
            }
        }

    @OptIn(ExperimentalFoundationApi::class)
    override fun onBindViewHolder(holder: ComposeItemHolder, position: Int) {
        big = holder.itemView.context.screenLayout().isBigScreen
        holder.show {
            val context = LocalContext.current
            if (big) {
                BigAnimeHeader()
                return@show
            }
            Column(Modifier.fillMaxWidth()) {
                // Comick's episode activity sits beside the search bar.
                val actions = if (comick) listOf(
                    HeaderAction(R.drawable.ic_round_video_library_24, stringResource(R.string.episode_activity)) {
                        ani.dantotsu.media.comick.ComickEpisodesActivity.open(context)
                    }
                ) else emptyList()
                TrendingHeader(header, isAnime = true, ready = readyState, actions = actions)
                if (LocalExpressive.current) {
                    SeasonSwitcher(
                        listOf(R.string.previous_season, R.string.this_season, R.string.next_season).map { stringResource(it) },
                        listOf(R.string.previous, R.string.season_short_current, R.string.next).map { stringResource(it) },
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        onOpen = { onSeasonClick(it) }, onLongClick = { onSeasonLongClick(it) },
                    )
                } else Row(Modifier.align(Alignment.CenterHorizontally).horizontalScroll(rememberScrollState()).padding(horizontal = 2.dp)) {
                    listOf(R.string.previous_season, R.string.this_season, R.string.next_season).forEachIndexed { i, res ->
                        // Material chip: 48dp touch height around a 32dp outlined chip
                        Box(Modifier.height(48.dp).padding(end = 8.dp), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier.height(32.dp).clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surface)
                                    .border(1.dp, MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(8.dp))
                                    .combinedClickable(onClick = { onSeasonClick(i) }, onLongClick = { onSeasonLongClick(i) })
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    stringResource(res), color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                                )
                            }
                        }
                    }
                }
                BannerPair {
                    BannerCard(
                        stringResource(R.string.genres),
                        "https://s4.anilist.co/file/anilistcdn/media/anime/banner/16498-8jpFCOcDmneX.jpg",
                        0.75f, order = 0,
                    ) { openGenres(context) }
                    BannerCard(
                        stringResource(R.string.release_calendar),
                        "https://s4.anilist.co/file/anilistcdn/media/anime/banner/125367-hGPJLSNfprO3.jpg",
                        0.75f, order = 1,
                    ) {
                        ContextCompat.startActivity(context, Intent(context, CalendarActivity::class.java), null)
                    }
                }
                HomeRowSection(recently)
                HomeRowSection(movies)
                HomeRowSection(topRated)
                HomeRowSection(mostFav)
                PopularHeader(
                    stringResource(R.string.popular_anime), PrefManager.getVal(PrefName.PopularAnimeList), popularVisible,
                ) {
                    onIncludeListClick.invoke(it)
                    PrefManager.setVal(PrefName.PopularAnimeList, it)
                }
            }
        }
        if (ready.value == false) {
            readyState = true
            ready.postValue(true)
        }
    }

    override fun getItemCount(): Int = 1

    /** Whether this page is on a tablet or TV, where it has no trending pager but still wants the trending shows. */
    var big = false
        private set

    val wantsTrending get() = big || trendingViewPager != null

    @androidx.compose.runtime.Composable
    private fun BigAnimeHeader() {
        val context = LocalContext.current
        BigBrowseHeader(
            header, reason = stringResource(R.string.trending_anime),
            rows = listOf(recently, movies, topRated, mostFav),
            shortcuts = {
                listOf(R.string.previous_season, R.string.this_season, R.string.next_season).forEachIndexed { i, res ->
                    BrowsePill(stringResource(res), onLongClick = { onSeasonLongClick(i) }) { onSeasonClick(i) }
                }
                BrowsePill(stringResource(R.string.genres)) { openGenres(context) }
                if (comick) BrowsePill(stringResource(R.string.episode_activity)) { ani.dantotsu.media.comick.ComickEpisodesActivity.open(context) }
                BrowsePill(stringResource(R.string.release_calendar)) {
                    ContextCompat.startActivity(context, Intent(context, CalendarActivity::class.java), null)
                }
            },
            popular = {
                PopularHeader(stringResource(R.string.popular_anime), PrefManager.getVal(PrefName.PopularAnimeList), popularVisible) {
                    onIncludeListClick.invoke(it)
                    PrefManager.setVal(PrefName.PopularAnimeList, it)
                }
            },
        )
    }

    /** Comick's own genres and categories under Comick; AniList's genre page otherwise. */
    private fun openGenres(context: android.content.Context) {
        if (comick) ani.dantotsu.media.comick.ComickBrowseActivity.open(context, "ANIME")
        else ContextCompat.startActivity(context, Intent(context, GenreActivity::class.java).putExtra("type", "ANIME"), null)
    }

    fun updateTrending(adaptor: MediaAdaptor) {
        header.trendingAdapter = adaptor
    }

    fun updateRecent(adaptor: MediaAdaptor, media: MutableList<Media>) {
        recently.load(adaptor, media)
        popularVisible = true
        if (adaptor.itemCount == 0) recently.gone = true
    }

    fun updateMovies(adaptor: MediaAdaptor, media: MutableList<Media>) = movies.load(adaptor, media)

    fun updateTopRated(adaptor: MediaAdaptor, media: MutableList<Media>) = topRated.load(adaptor, media)

    fun updateMostFav(adaptor: MediaAdaptor, media: MutableList<Media>) = mostFav.load(adaptor, media)

    fun updateAvatar() {
        readyState = ready.value == true
        header.avatarTick++
    }

    fun updateNotificationCount() {
        header.notificationTick++
    }
}
