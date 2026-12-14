package ani.dantotsu.media

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import ani.dantotsu.ui.components.fadingEdges
import androidx.compose.foundation.border
import ani.dantotsu.ui.theme.padding
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.GenresViewModel
import ani.dantotsu.currActivity
import ani.dantotsu.initActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

class GenreActivity : AppCompatActivity() {
    val model: GenresViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()
        initActivity(this)

        val type = intent.getStringExtra("type")
        val genres = mutableStateListOf<Pair<String, String>>()
        val loading = mutableStateOf(type != null)
        if (type != null) {
            model.doneListener = { MainScope().launch { loading.value = false } }
            model.genres?.let { known ->
                genres.addAll(known.map { it.key to it.value })
                if (model.done) model.doneListener?.invoke()
            }
            lifecycleScope.launch(Dispatchers.IO) {
                model.loadGenres(
                    Anilist.genres ?: loadLocalGenres() ?: arrayListOf()
                ) {
                    MainScope().launch { genres.add(it) }
                }
            }
        }
        setContent {
            DantotsuTheme {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
                    Text(
                        stringResource(R.string.genres),
                        color = MaterialTheme.colorScheme.onBackground,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                        modifier = Modifier.fillMaxWidth().padding(start = 32.dp, top = 16.dp, end = 32.dp),
                    )
                    val grid = rememberLazyGridState()
                    LazyVerticalGrid(
                        state = grid,
                        columns = GridCells.Fixed((androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / 156).coerceAtLeast(1)),
                        modifier = Modifier.weight(1f).padding(horizontal = 16.dp).fadingEdges(grid),
                    ) {
                        items(genres, key = { it.first }) { (name, image) ->
                            GenreCard(name, image, 72.dp) { type?.let { openGenre(it, name) } }
                        }
                    }
                    if (loading.value) {
                        Box(Modifier.fillMaxWidth().padding(MaterialTheme.padding.extraLarge), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }
                }
            }
        }
    }

    private fun openGenre(type: String, genre: String) {
        startActivity(
            Intent(this, SearchActivity::class.java)
                .putExtra("type", type)
                .putExtra("genre", genre)
                .putExtra("sortBy", Anilist.sortBy[2])
                .putExtra("search", true)
                .also {
                    if (genre.lowercase() == "hentai") {
                        if (!Anilist.adult) Toast.makeText(
                            this,
                            currActivity()?.getString(R.string.content_18),
                            Toast.LENGTH_SHORT
                        ).show()
                        it.putExtra("hentai", true)
                    }
                }
        )
    }

    private fun loadLocalGenres(): ArrayList<String>? {
        val genres = PrefManager.getVal<Set<String>>(PrefName.GenresList)
            .toMutableList()
        return if (genres.isEmpty()) {
            null
        } else {
            //sort alphabetically
            genres.sort().let { genres as ArrayList<String> }
        }
    }
}

/** A genre tile: cover image dimmed under the upper-cased name. */
@Composable
fun GenreCard(name: String, image: String?, height: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Box(
        Modifier.padding(MaterialTheme.padding.small).fillMaxWidth().height(height).clip(RoundedCornerShape(16.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        NetworkImage(image ?: "", Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(colorBlack60))
        Text(
            name.uppercase(),
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
            modifier = Modifier.fillMaxWidth().padding(12.dp),
        )
    }
}

private val colorBlack60 = Color.Black.copy(alpha = 0.6f)
