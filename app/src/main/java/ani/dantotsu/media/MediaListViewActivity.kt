package ani.dantotsu.media

import androidx.compose.foundation.lazy.grid.itemsIndexed
import ani.dantotsu.ui.components.uniqueKeys
import ani.dantotsu.ui.theme.padding
import android.os.Bundle
import android.view.Window
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.getThemeColor
import ani.dantotsu.hideSystemBarsExtendView
import ani.dantotsu.initActivity
import ani.dantotsu.others.getSerialized
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.util.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MediaListViewActivity : AppCompatActivity() {
    private var title by mutableStateOf("")
    private var loadingMore by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        configureSystemBars()

        val screenWidth = resources.displayMetrics.run { widthPixels / density }
        val passed = passedMedia ?: intent.getSerialized("media") as? ArrayList<Media> ?: ArrayList()
        if (passedMedia != null) passedMedia = null
        val mediaList = mutableStateListOf<Media>().apply { addAll(passed) }
        val baseTitle = intent.getStringExtra("title")
        title = "$baseTitle (${mediaList.count()})"

        setContent {
            DantotsuTheme {
                var mode by remember { mutableStateOf(PrefManager.getCustomVal("mediaView", 0)) }
                val gridState = rememberLazyGridState()
                val paging = isRecommended() && !PrefManager.getVal<Boolean>(PrefName.RescueMode)
                if (paging) PagingEffect(gridState, mediaList, baseTitle)
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    ViewModeHeader(mode) { mode = it; PrefManager.setCustomVal("mediaView", it) }
                    Box(Modifier.weight(1f)) {
                        val columns = if (mode == 1) 1 else (screenWidth / 120f).toInt().coerceAtLeast(1)
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            state = gridState,
                            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
                            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                        ) {
                            val keys = mediaList.uniqueKeys { it.id }
                            itemsIndexed(mediaList, key = { i, _ -> keys[i] }) { _, media ->
                                if (mode == 1) MediaLargeCard(media, this@MediaListViewActivity)
                                else MediaCompactCard(media, this@MediaListViewActivity)
                            }
                        }
                        if (loadingMore) {
                            CircularProgressIndicator(Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp))
                        }
                    }
                }
            }
        }
    }

    private fun configureSystemBars() {
        if (!PrefManager.getVal<Boolean>(PrefName.ImmersiveMode)) {
            this.window.statusBarColor = ContextCompat.getColor(this, R.color.nav_bg_inv)
        } else {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            hideSystemBarsExtendView()
        }
        val surface = getThemeColor(com.google.android.material.R.attr.colorSurface)
        window.statusBarColor = surface
        window.navigationBarColor = surface
    }

    @Composable
    private fun PagingEffect(gridState: LazyGridState, mediaList: MutableList<Media>, baseTitle: String?) {
        var page = remember { intent.getIntExtra("page", 1) }
        var hasNextPage = remember { true }
        LaunchedEffect(Unit) {
            snapshotFlow { !gridState.canScrollForward }.collect { atEnd ->
                if (atEnd && hasNextPage && !loadingMore && mediaList.isNotEmpty()) {
                    loadingMore = true
                    val (added, curPage, more) = withContext(Dispatchers.IO) {
                        loadMoreRecommendations(page, mediaList.toList(), hasNextPage)
                    }
                    page = curPage
                    hasNextPage = more
                    if (added.isNotEmpty()) {
                        mediaList.addAll(added)
                        title = "${baseTitle ?: getString(R.string.recommended)} (${mediaList.size})"
                    }
                    loadingMore = false
                }
            }
        }
    }

    @Composable
    private fun ViewModeHeader(mode: Int, onMode: (Int) -> Unit) {
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).statusBarsPadding(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title.toString(),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                modifier = Modifier.weight(1f).height(48.dp).padding(start = 24.dp).wrapContentHeight(Alignment.CenterVertically),
            )
            Icon(
                painterResource(R.drawable.ic_round_view_list_24), null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.alpha(if (mode == 1) 1f else 0.33f).clickable { onMode(1) }.padding(MaterialTheme.padding.small),
            )
            Icon(
                painterResource(R.drawable.ic_round_grid_view_24), null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.alpha(if (mode != 1) 1f else 0.33f).clickable { onMode(0) }.padding(MaterialTheme.padding.small).padding(end = 24.dp),
            )
        }
    }

    private fun isRecommended(): Boolean =
        intent.getStringExtra("type") == "RECOMMENDED" ||
            intent.getStringExtra("title") == getString(R.string.recommended)

    /** Fetches the next page(s) of recommendations that are not already listed. */
    private suspend fun loadMoreRecommendations(
        startPage: Int,
        existing: List<Media>,
        hasNext: Boolean,
    ): Triple<List<Media>, Int, Boolean> {
        var page = startPage
        var hasNextPage = hasNext
        val added = arrayListOf<Media>()
        var attempts = 0
        var curPage = page
        while (added.isEmpty() && hasNextPage && attempts < 3) {
            attempts++
            curPage++
            try {
                val (newMedia, more) = Anilist.query.getRecommendations(curPage)
                hasNextPage = more
                page = curPage
                val ids = existing.map { it.id }.toSet()
                added.addAll(newMedia.filter { it.id !in ids })
            } catch (e: Exception) {
                Logger.log("Failed to load more recommendations: ${e.message}")
                break
            }
        }
        return Triple(added, page, hasNextPage)
    }

    companion object {
        var passedMedia: ArrayList<Media>? = null
    }
}
