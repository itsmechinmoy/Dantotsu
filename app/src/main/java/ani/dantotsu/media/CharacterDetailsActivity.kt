package ani.dantotsu.media

import androidx.compose.ui.unit.sp
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.buildMarkwon
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistMutations
import ani.dantotsu.others.getSerialized
import ani.dantotsu.initActivity
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.others.ImageViewDialog
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.theme.DantotsuTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CharacterDetailsActivity : AppCompatActivity() {
    private val model: OtherDetailsViewModel by viewModels()
    private var character by mutableStateOf<Character?>(null)
    private var isFav by mutableStateOf(false)
    private var loaded by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        if (PrefManager.getVal(PrefName.ImmersiveMode)) window.statusBarColor =
            ContextCompat.getColor(this, R.color.transparent)

        val initial: Character = intent.getSerialized("character") ?: return
        character = initial
        isFav = initial.isFav
        // Rescue mode or MAL active: the person / character came from MAL (Jikan), so its id is a
        // MAL id, and AniList favourites and links don't apply.
        val rescueMode: Boolean = PrefManager.getVal<Boolean>(PrefName.RescueMode) ||
            ani.dantotsu.connections.MediaServiceType.current() == ani.dantotsu.connections.MediaServiceType.MAL
        val link = if (rescueMode) "https://myanimelist.net/character/${initial.id}" else "https://anilist.co/character/${initial.id}"

        setContent {
            DantotsuTheme {
                val c = character ?: return@DantotsuTheme
                val markwon = remember { buildMarkwon(this@CharacterDetailsActivity) }
                PersonScreen(
                    title = c.name, banner = c.banner, cover = c.image, isFav = isFav, showFav = !rescueMode, loading = !loaded,
                    onClose = { onBackPressedDispatcher.onBackPressed() },
                    onFav = { toggleFav(c) },
                    onShare = {
                        startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), c.name
                            )
                        )
                    },
                    onShareLong = { openLinkInBrowser(link) },
                    onCoverLong = { ImageViewDialog.newInstance(this@CharacterDetailsActivity, c.name, c.image) },
                ) {
                    if (loaded) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth()) {
                                androidx.compose.material3.Text(
                                    getString(R.string.details),
                                    color = androidx.compose.material3.MaterialTheme.colorScheme.onBackground,
                                    style = androidx.compose.ui.text.TextStyle(
                                        fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                    ),
                                    fontSize = 16.sp,
                                    modifier = Modifier.padding(start = 32.dp, top = 32.dp, end = 32.dp, bottom = 16.dp),
                                )
                                MarkdownText(
                                    markwon, describe(c).replace("~!", "||").replace("!~", "||"),
                                    Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, bottom = 32.dp), alpha = 0.58f,
                                )
                                val actors = c.voiceActor ?: arrayListOf()
                                if (actors.isNotEmpty()) {
                                    SectionTitle(getString(R.string.voice_actors), Modifier.padding(start = 8.dp, top = 8.dp))
                                    HorizontalRow(actors, 20.dp) { a ->
                                        PersonCard(a.image, a.name, a.role, AuthorActivity::class.java, "author", a, copyName = false)
                                    }
                                }
                                SectionTitle(getString(R.string.roles), Modifier.padding(start = 8.dp, top = 8.dp))
                            }
                        }
                        mediaCards(c.roles ?: arrayListOf(), this@CharacterDetailsActivity)
                    }
                }
            }
        }

        if (!rescueMode) {
            lifecycleScope.launch {
                val fav = withContext(Dispatchers.IO) { Anilist.query.isUserFav(AnilistMutations.FavType.CHARACTER, initial.id) }
                initial.isFav = fav
                isFav = fav
            }
        }
        model.getCharacter().observe(this) {
            if (it != null && !loaded) {
                it.isFav = isFav
                character = it
                loaded = true
            }
        }
        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(true) }
        live.observe(this) {
            lifecycleScope.launch(Dispatchers.IO) { model.loadCharacter(initial) }
        }
    }

    private fun toggleFav(c: Character) {
        lifecycleScope.launch {
            if (Anilist.mutation.toggleFav(AnilistMutations.FavType.CHARACTER, c.id)) {
                c.isFav = !c.isFav
                isFav = c.isFav
            } else {
                snackString("Failed to toggle favorite")
            }
        }
    }

    private fun describe(c: Character): String {
        val ctx = this
        return (if (c.id == 4004) "![za wardo](https://media1.tenor.com/m/_z1tmCJnL2wAAAAd/za-warudo.gif) \n" else "") +
                (if (c.age != null && c.age != "null") "**${getString(R.string.age)}** ${c.age}  \n" else "") +
                (if (c.dateOfBirth != null && c.dateOfBirth.toString() != "??" && c.dateOfBirth.toString().isNotEmpty())
                    "**${getString(R.string.birthday)}** ${c.dateOfBirth}  \n" else "") +
                (if (!c.height.isNullOrBlank()) "**${getString(R.string.character_height)}** ${c.height}  \n" else "") +
                (if (c.gender != null && c.gender != "null") "**${ctx.getString(R.string.gender)}** ${c.gender}  \n" else "") +
                "\n" + (c.description ?: "")
    }

    override fun onDestroy() {
        super.onDestroy()
        Refresh.activity.remove(this.hashCode())
    }
}
