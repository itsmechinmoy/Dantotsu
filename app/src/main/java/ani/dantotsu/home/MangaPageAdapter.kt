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
    private val novel = HomeRow(getAppString(R.string.trending_novel)).also {
        it.gone = !isNovel && MediaServiceType.current() == MediaServiceType.MANGABAKA
    }
    private val topRated = HomeRow(getAppString(R.string.top_rated))
    private val mostFav = HomeRow(getAppString(if (isNovel) R.string.latest_releases else R.string.most_favourite))
    private var popularVisible by mutableStateOf(false)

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
        holder.show {
            val context = LocalContext.current
            Column(Modifier.fillMaxWidth()) {
                TrendingHeader(header, isAnime = false, ready = readyState)
                Column(Modifier.padding(horizontal = 24.dp)) {
                    WideBannerCard(
                        stringResource(R.string.genres),
                        "https://s4.anilist.co/file/anilistcdn/media/manga/banner/105778-wk5qQ7zAaTGl.jpg",
                    ) {
                        ContextCompat.startActivity(context, Intent(context, GenreActivity::class.java).putExtra("type", "MANGA"), null)
                    }
                    WideBannerCard(
                        stringResource(R.string.top_score),
                        "https://s4.anilist.co/file/anilistcdn/media/manga/banner/30002-3TuoSMl20fUX.jpg",
                        Modifier.padding(bottom = 8.dp),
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

    fun updateHeight() {}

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
