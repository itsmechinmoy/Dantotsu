package ani.dantotsu.media

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistMutations
import ani.dantotsu.initActivity
import ani.dantotsu.others.getSerialized
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.components.uniqueKeys
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class StudioActivity : AppCompatActivity() {
    private val scope = lifecycleScope
    private val model: OtherDetailsViewModel by viewModels()
    private var studio by mutableStateOf<Studio?>(null)
    private var loaded by mutableStateOf(false)
    private var isFav by mutableStateOf(false)

    @OptIn(ExperimentalFoundationApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()
        initActivity(this)
        this.window.statusBarColor = ContextCompat.getColor(this, R.color.nav_bg)

        val screenWidth = resources.displayMetrics.run { widthPixels / density }
        studio = intent.getSerialized("studio")

        if (anilistIds) loadFavState()
        model.getStudio().observe(this) {
            if (it != null) {
                studio = it
                loaded = true
            }
        }
        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(true) }
        live.observe(this) {
            if (it) {
                scope.launch {
                    studio?.let { s -> withContext(Dispatchers.IO) { model.loadStudio(s) } }
                    live.postValue(false)
                }
            }
        }

        setContent {
            DantotsuTheme {
                val navBg = colorResource(R.color.nav_bg)
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
                    Column(Modifier.fillMaxSize()) {
                        Text(
                            studio?.name.orEmpty(),
                            color = colorResource(R.color.bg_opp),
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(16.dp).basicMarquee(),
                        )
                        val map = studio?.yearMedia
                        if (!loaded || map == null) {
                            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                if (!loaded) CircularProgressIndicator()
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(124.dp),
                                contentPadding = PaddingValues(top = 16.dp, bottom = 64.dp),
                                modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                            ) {
                                map.keys.forEach { year ->
                                    val medias = map[year] ?: return@forEach
                                    item(key = "title-$year", span = { GridItemSpan(maxLineSpan) }) {
                                        YearTitle("$year (${medias.size})")
                                    }
                                    val keys = medias.uniqueKeys { "$year-${it.id}" }
                                    itemsIndexed(medias, key = { i, _ -> keys[i] }) { _, media ->
                                        MediaCompactCard(media, this@StudioActivity)
                                    }
                                }
                            }
                        }
                    }
                    Row(Modifier.align(Alignment.TopEnd).padding(16.dp)) {
                        if (Anilist.token != null && anilistIds) {
                            Box(
                                Modifier.padding(end = 8.dp).size(32.dp).clip(CircleShape).background(navBg).clickable { toggleFav() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_round_favorite_24), null,
                                    tint = colorResource(if (isFav) R.color.yt_red else R.color.bg_opp),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Box(
                            Modifier.size(32.dp).clip(CircleShape).background(navBg).clickable { onBackPressedDispatcher.onBackPressed() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(painterResource(R.drawable.ic_round_close_24), null, tint = colorResource(R.color.bg_opp), modifier = Modifier.size(24.dp))
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        if (Refresh.activity.containsKey(this.hashCode())) {
            Refresh.activity.remove(this.hashCode())
        }
        super.onDestroy()
    }

    /**
     * Rescue mode or MAL active: the studio came from MAL (Jikan), so its id is a MAL id and
     * AniList favourites don't apply.
     */
    private val anilistIds: Boolean
        get() = !ani.dantotsu.settings.saving.PrefManager.getVal<Boolean>(ani.dantotsu.settings.saving.PrefName.RescueMode) &&
            ani.dantotsu.connections.MediaServiceType.current() != ani.dantotsu.connections.MediaServiceType.MAL

    private fun loadFavState() {
        scope.launch(Dispatchers.IO) {
            val studioId = studio?.id?.toIntOrNull() ?: return@launch
            val fav = Anilist.query.isUserFav(AnilistMutations.FavType.STUDIO, studioId)
            withContext(Dispatchers.Main) { isFav = fav }
        }
    }

    private fun toggleFav() {
        val studioId = studio?.id?.toIntOrNull() ?: return
        scope.launch(Dispatchers.IO) {
            val success = Anilist.mutation.toggleFav(AnilistMutations.FavType.STUDIO, studioId)
            withContext(Dispatchers.Main) {
                if (success) {
                    isFav = !isFav
                    snackString(if (isFav) "Added to favorites" else "Removed from favorites")
                }
            }
        }
    }
}
