package ani.dantotsu.home

import android.content.Intent
import android.view.ViewGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.MutableLiveData
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.R
import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.connections.mangabaka.MangaBakaStack
import ani.dantotsu.media.stacks.StackRow
import ani.dantotsu.media.stacks.StacksActivity
import ani.dantotsu.media.stacks.openStack
import ani.dantotsu.ui.adaptive.screenLayout
import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.getAppString
import ani.dantotsu.media.GenreActivity
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaAdaptor
import ani.dantotsu.media.SearchActivity
import ani.dantotsu.px
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.components.ComposeItemHolder

class MangaPageAdapter(
    private val isNovel: Boolean = false
) : RecyclerView.Adapter<ComposeItemHolder>() {
    val ready = MutableLiveData(false)
    private val header = HomeHeaderState()
    private var readyState by mutableStateOf(false)
    private val trendingManga = HomeRow(getAppString(R.string.trending_manga)).also { it.gone = isNovel }
    private val trendingManhwa = HomeRow(getAppString(R.string.trending_manhwa)).also { it.gone = isNovel }
    private val service = MediaServiceType.current()
    // Comick has no novels; MangaBaka shows novels on their own tab.
    private val novel = HomeRow(getAppString(R.string.trending_novel)).also {
        it.gone = !isNovel && (service == MediaServiceType.MANGABAKA || service == MediaServiceType.COMICK)
    }
    private val topRated = HomeRow(getAppString(R.string.top_rated))
    // Neither MangaBaka nor Comick has favourites, so that row shows what each one does have.
    private val mostFav = HomeRow(
        getAppString(
            when {
                isNovel || service == MediaServiceType.MANGABAKA -> R.string.latest_releases
                service == MediaServiceType.COMICK -> R.string.most_followed
                else -> R.string.most_favourite
            }
        )
    )
    private var popularVisible by mutableStateOf(false)

    // MangaBaka's community stacks, shown as their own row on the manga page.
    private val showStacks = service == MediaServiceType.MANGABAKA && !isNovel
    private var stacks by mutableStateOf<List<MangaBakaStack>>(emptyList())
    private var stacksRequested = false

    @androidx.compose.runtime.Composable
    private fun StacksSection() {
        if (!showStacks) return
        androidx.compose.runtime.LaunchedEffect(Unit) {
            if (stacksRequested) return@LaunchedEffect
            stacksRequested = true
            stacks = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { MangaBaka.stacks.browse().stacks }
        }
        val context = LocalContext.current
        if (stacks.isNotEmpty()) {
            StackRow(stringResource(R.string.stacks), stacks, onMore = { StacksActivity.open(context) }) { openStack(context, it) }
        }
    }

    /** Service shortcuts beside the search bar: MangaBaka's news, Comick's latest chapters. */
    @androidx.compose.runtime.Composable
    private fun headerActions(context: android.content.Context): List<HeaderAction> = when (service) {
        MediaServiceType.MANGABAKA -> listOf(
            HeaderAction(R.drawable.ic_round_newspaper_24, stringResource(R.string.news)) {
                ani.dantotsu.media.mangabaka.MangaBakaNewsActivity.open(context)
            }
        )
        MediaServiceType.COMICK -> listOf(
            HeaderAction(R.drawable.ic_round_menu_book_24, stringResource(R.string.latest_chapters)) {
                ani.dantotsu.media.comick.ComickChaptersActivity.open(context)
            }
        )
        else -> emptyList()
    }

    /** Comick's own genres and categories under Comick; AniList's genre page otherwise. */
    private fun openGenres(context: android.content.Context) {
        if (service == MediaServiceType.COMICK) ani.dantotsu.media.comick.ComickBrowseActivity.open(context, "MANGA")
        else ContextCompat.startActivity(context, Intent(context, GenreActivity::class.java).putExtra("type", "MANGA"), null)
    }

    val trendingViewPager: ViewPager2? get() = header.viewPager

    lateinit var onIncludeListClick: ((Boolean) -> Unit)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ComposeItemHolder =
        ComposeItemHolder.create(parent, matchWidth = true).also {
            (it.itemView.layoutParams as ViewGroup.MarginLayoutParams).apply {
                marginStart = (-16f).px
                marginEnd = (-16f).px
            }
        }

    override fun onBindViewHolder(holder: ComposeItemHolder, position: Int) {
        big = holder.itemView.context.screenLayout().isBigScreen
        holder.show {
            val context = LocalContext.current
            if (big) {
                BigMangaHeader()
                return@show
            }
            Column(Modifier.fillMaxWidth()) {
                TrendingHeader(header, isAnime = false, ready = readyState, actions = headerActions(context))
                BannerPair {
                    BannerCard(
                        stringResource(R.string.genres),
                        "https://s4.anilist.co/file/anilistcdn/media/manga/banner/105778-wk5qQ7zAaTGl.jpg",
                        0.75f, order = 0,
                    ) { openGenres(context) }
                    BannerCard(
                        stringResource(R.string.top_score),
                        "https://s4.anilist.co/file/anilistcdn/media/manga/banner/30002-3TuoSMl20fUX.jpg",
                        0.75f, order = 1,
                    ) {
                        ContextCompat.startActivity(
                            context,
                            Intent(context, SearchActivity::class.java)
                                .putExtra("type", "MANGA")
                                .apply { if (isNovel) putExtra("format", "NOVEL") }
                                .putExtra("sortBy", Anilist.sortBy[0])
                                .putExtra("search", true),
                            null
                        )
                    }
                }
                // Stacks lead the rows on MangaBaka.
                StacksSection()
                HomeRowSection(trendingManga)
                HomeRowSection(trendingManhwa)
                HomeRowSection(novel)
                HomeRowSection(topRated)
                HomeRowSection(mostFav)
                PopularHeader(
                    stringResource(if (isNovel) R.string.popular_novels else R.string.popular_manga),
                    PrefManager.getVal(PrefName.PopularMangaList), popularVisible,
                ) {
                    onIncludeListClick.invoke(it)
                    PrefManager.setVal(PrefName.PopularMangaList, it)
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
    private fun BigMangaHeader() {
        val context = LocalContext.current
        BigBrowseHeader(
            header,
            reason = stringResource(if (isNovel) R.string.trending_novel else R.string.trending_manga),
            rows = listOf(trendingManga, trendingManhwa, novel, topRated, mostFav),
            shortcuts = {
                BrowsePill(stringResource(R.string.genres)) { openGenres(context) }
                if (service == MediaServiceType.COMICK) BrowsePill(stringResource(R.string.latest_chapters)) {
                    ani.dantotsu.media.comick.ComickChaptersActivity.open(context)
                }
                BrowsePill(stringResource(R.string.top_score)) {
                    ContextCompat.startActivity(
                        context,
                        Intent(context, SearchActivity::class.java)
                            .putExtra("type", "MANGA")
                            .apply { if (isNovel) putExtra("format", "NOVEL") }
                            .putExtra("sortBy", Anilist.sortBy[0])
                            .putExtra("search", true),
                        null
                    )
                }
                if (showStacks) BrowsePill(stringResource(R.string.stacks)) { StacksActivity.open(context) }
                if (showStacks) BrowsePill(stringResource(R.string.news)) { ani.dantotsu.media.mangabaka.MangaBakaNewsActivity.open(context) }
            },
            popular = {
                PopularHeader(
                    stringResource(if (isNovel) R.string.popular_novels else R.string.popular_manga),
                    PrefManager.getVal(PrefName.PopularMangaList), popularVisible,
                ) {
                    onIncludeListClick.invoke(it)
                    PrefManager.setVal(PrefName.PopularMangaList, it)
                }
            },
        )
    }

    fun updateTrending(adaptor: MediaAdaptor) {
        header.trendingAdapter = adaptor
    }

    fun updateTrendingManga(adaptor: MediaAdaptor, media: MutableList<Media>) = trendingManga.load(adaptor, media)

    fun updateTrendingManhwa(adaptor: MediaAdaptor, media: MutableList<Media>) = trendingManhwa.load(adaptor, media)

    fun updateNovel(adaptor: MediaAdaptor, media: MutableList<Media>) = novel.load(adaptor, media)

    fun updateTopRated(adaptor: MediaAdaptor, media: MutableList<Media>) = topRated.load(adaptor, media)

    fun updateMostFav(adaptor: MediaAdaptor, media: MutableList<Media>) {
        mostFav.load(adaptor, media)
        popularVisible = true
    }

    fun updateAvatar() {
        readyState = ready.value == true
        header.avatarTick++
    }

    fun updateNotificationCount() {
        header.notificationTick++
    }
}
