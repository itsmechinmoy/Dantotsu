package ani.dantotsu.media

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Column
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
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistMutations
import ani.dantotsu.others.getSerialized
import ani.dantotsu.initActivity
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.others.ImageViewDialog
import ani.dantotsu.others.SpoilerPlugin
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.theme.DantotsuTheme
import io.noties.markwon.Markwon
import io.noties.markwon.SoftBreakAddsNewLinePlugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AuthorActivity : AppCompatActivity() {
    private val model: OtherDetailsViewModel by viewModels()
    private var author by mutableStateOf<Author?>(null)
    private var isFav by mutableStateOf(false)
    private var loaded by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        if (PrefManager.getVal(PrefName.ImmersiveMode)) window.statusBarColor =
            ContextCompat.getColor(this, R.color.transparent)

        val initial: Author = intent.getSerialized("author") ?: return
        author = initial
        isFav = initial.isFav
        // Rescue mode or MAL active: the person / character came from MAL (Jikan), so its id is a
        // MAL id, and AniList favourites and links don't apply.
        val rescueMode: Boolean = PrefManager.getVal<Boolean>(PrefName.RescueMode) ||
            ani.dantotsu.connections.MediaServiceType.current() == ani.dantotsu.connections.MediaServiceType.MAL
        val link = if (rescueMode) "https://myanimelist.net/people/${initial.id}" else "https://anilist.co/staff/${initial.id}"

        setContent {
            DantotsuTheme {
                val a = author ?: return@DantotsuTheme
                val markwon = remember {
                    Markwon.builder(this@AuthorActivity).usePlugin(SoftBreakAddsNewLinePlugin.create()).usePlugin(SpoilerPlugin()).build()
                }
                PersonScreen(
                    title = a.name, banner = null, cover = a.image, isFav = isFav, showFav = !rescueMode, loading = !loaded,
                    onClose = { onBackPressedDispatcher.onBackPressed() },
                    onFav = { toggleFav(a) },
                    onShare = {
                        startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), a.name
                            )
                        )
                    },
                    onShareLong = { openLinkInBrowser(link) },
                    onCoverLong = { ImageViewDialog.newInstance(this@AuthorActivity, a.name, a.image) },
                ) {
                    if (loaded) {
                        val desc = createDesc(a)
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column(Modifier.bleed(16.dp)) {
                                if (desc.isNotBlank()) {
                                    MarkdownText(
                                        markwon, desc, Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, bottom = 32.dp), alpha = 0.58f
                                    )
                                }
                                val characters = a.character ?: arrayListOf()
                                if (characters.isNotEmpty()) {
                                    SectionTitle(getString(R.string.characters), Modifier.padding(start = 8.dp))
                                    HorizontalRow(characters) { c ->
                                        PersonCard(c.image, c.name, if (c.role.lowercase() == "null") "" else c.role, CharacterDetailsActivity::class.java, "character", c)
                                    }
                                }
                            }
                        }
                        a.yearMedia?.forEach { (year, medias) ->
                            item(span = { GridItemSpan(maxLineSpan) }) { YearTitle("$year (${medias.size})") }
                            mediaCards(medias, this@AuthorActivity)
                        }
                    }
                }
            }
        }

        if (!rescueMode) {
            lifecycleScope.launch {
                val fav = withContext(Dispatchers.IO) { Anilist.query.isUserFav(AnilistMutations.FavType.STAFF, initial.id) }
                initial.isFav = fav
                isFav = fav
            }
        }
        model.getAuthor().observe(this) {
            if (it != null) {
                it.isFav = isFav
                author = it
                loaded = true
            }
        }
        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(true) }
        live.observe(this) {
            if (it) {
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { model.loadAuthor(initial) }
                    live.postValue(false)
                }
            }
        }
    }

    private fun toggleFav(a: Author) {
        lifecycleScope.launch {
            if (Anilist.mutation.toggleFav(AnilistMutations.FavType.STAFF, a.id)) {
                a.isFav = !a.isFav
                isFav = a.isFav
            } else {
                snackString("Failed to toggle favorite")
            }
        }
    }

    private fun createDesc(author: Author): String {
        val infoLine = listOf(
            R.string.age to author.age?.toString(),
            R.string.character_height to author.height,
            R.string.years_active to author.yearsActive?.toString(),
            R.string.birthday to author.dateOfBirth,
            R.string.hometown to author.homeTown,
            R.string.date_of_death to author.dateOfDeath,
        ).mapNotNull { (labelRes, value) ->
            value?.takeIf { it.isNotBlank() }?.let { "**${getString(labelRes)}** $it" }
        }.joinToString("  \n")

        val about = author.about.orEmpty()
        return listOf(infoLine, about).filter { it.isNotBlank() }.joinToString("\n\n")
    }

    override fun onDestroy() {
        Refresh.activity.remove(this.hashCode())
        super.onDestroy()
    }
}
