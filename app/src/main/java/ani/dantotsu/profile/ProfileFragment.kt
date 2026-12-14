package ani.dantotsu.profile

import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import ani.dantotsu.ui.components.fadingEdges
import ani.dantotsu.ui.components.nestedScrollToViews
import ani.dantotsu.slideEntrance
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.alpha
import ani.dantotsu.ui.components.uniqueKeys
import ani.dantotsu.ui.theme.padding
import android.annotation.SuppressLint
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.ProfileViewModel
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.media.Author
import ani.dantotsu.media.AuthorActivity
import ani.dantotsu.media.Character
import ani.dantotsu.media.CharacterDetailsActivity
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaCompactCard
import ani.dantotsu.media.PersonCard
import ani.dantotsu.media.SectionTitle
import ani.dantotsu.openOrCopyAnilistLink
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.util.AniMarkdown.Companion.getFullAniHTML
import eu.kanade.tachiyomi.util.system.getSerializableCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ProfileFragment : Fragment() {
    private val activity: ProfileActivity get() = requireActivity() as ProfileActivity
    private lateinit var user: Query.UserProfile
    private val favStaff = arrayListOf<Author>()
    private val favCharacter = arrayListOf<Character>()
    private var favAnime by mutableStateOf<List<Media>?>(null)
    private var favManga by mutableStateOf<List<Media>?>(null)
    private var peopleLoaded by mutableStateOf(false)

    val model: ProfileViewModel by activityViewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        user = arguments?.getSerializableCompat<Query.UserProfile>("user") as Query.UserProfile
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { DantotsuTheme { ProfileContent() } }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) { model.setData(user.id) }
        if (isPrivateLocked()) return
        model.getAnimeFav().observe(viewLifecycleOwner) { if (it != null) favAnime = it }
        model.getMangaFav().observe(viewLifecycleOwner) { if (it != null) favManga = it }
        favCharacter.clear()
        favStaff.clear()
        user.favourites?.characters?.nodes?.forEach { i ->
            favCharacter.add(Character(i.id, i.name.full, i.image.large, i.image.large, "", i.isFavourite))
        }
        user.favourites?.staff?.nodes?.forEach { i ->
            favStaff.add(Author(i.id, i.name.full, i.image.large, "", isFav = i.isFavourite))
        }
        peopleLoaded = true
    }

    private fun isPrivateLocked() = user.id != Anilist.userid &&
        (user.isLocked || user.privacy == "PRIVATE" || (user.privacy == "FOLLOWER_REQUESTS" && !user.isFollowing))

    @Composable
    private fun StatRow(label: String, value: String) {
        Row(Modifier.fillMaxWidth().height(24.dp)) {
            Text(label, color = MaterialTheme.colorScheme.onBackground, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.alpha(0.58f))
            Text(
                value, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.End, modifier = Modifier.weight(1f),
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
            )
        }
    }

    @Composable
    private fun ProfileContent() {
        val locked = isPrivateLocked()
        val isOther = user.id != Anilist.userid
        LazyColumn(
            Modifier.fillMaxSize().nestedScrollToViews(),
            contentPadding = PaddingValues(bottom = 8.dp),
        ) {
            if (locked) {
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            painterResource(R.drawable.ic_round_lock_24), null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp).alpha(0.7f),
                        )
                        Text(
                            stringResource(R.string.private_profile_title), color = MaterialTheme.colorScheme.onBackground,
                            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        Text(
                            stringResource(R.string.private_profile_desc), color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center, style = TextStyle(fontFamily = PoppinsFamily, fontSize = 13.sp),
                            modifier = Modifier.padding(top = 4.dp).alpha(0.7f),
                        )
                    }
                }
            } else {
                item {
                    SectionTitle(stringResource(R.string.stats), Modifier.padding(start = 8.dp, top = 8.dp))
                    val anime = user.statistics?.anime
                    val manga = user.statistics?.manga
                    Column(Modifier.padding(horizontal = 32.dp, vertical = 16.dp)) {
                        StatRow(stringResource(R.string.episodes_watched), (anime?.episodesWatched ?: 0).toString())
                        StatRow(stringResource(R.string.days_watched), ((anime?.minutesWatched ?: 0) / (24 * 60)).toString())
                        StatRow(stringResource(R.string.anime_mean_score), (anime?.meanScore ?: 0f).toString())
                        StatRow(stringResource(R.string.chapters_read), (manga?.chaptersRead ?: 0).toString())
                        StatRow(stringResource(R.string.volume_read), (manga?.volumesRead ?: 0).toString())
                        StatRow(stringResource(R.string.manga_mean_score), (manga?.meanScore ?: 0f).toString())
                    }
                }
                if (user.about != null) {
                    item {
                        SectionTitle(stringResource(R.string.about_me), Modifier.padding(start = 8.dp, top = 8.dp))
                        Box(Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp)) { BioWebView() }
                    }
                }
                favSection(R.string.fav_anime, favAnime, isOther)
                favSection(R.string.fav_manga, favManga, isOther)
                if (peopleLoaded && favCharacter.isNotEmpty()) {
                    item {
                        SectionTitle(stringResource(R.string.fav_character), Modifier.slideEntrance().padding(start = 8.dp, top = 8.dp))
                        val row = rememberLazyListState()
                        LazyRow(Modifier.fadingEdges(row, horizontal = true), row, PaddingValues(horizontal = 20.dp)) {
                            items(favCharacter) { c ->
                                PersonCard(c.image, c.name, "", CharacterDetailsActivity::class.java, "character", c)
                            }
                        }
                    }
                }
                if (peopleLoaded && favStaff.isNotEmpty()) {
                    item {
                        SectionTitle(stringResource(R.string.fav_staff), Modifier.slideEntrance().padding(start = 8.dp, top = 8.dp))
                        val row = rememberLazyListState()
                        LazyRow(Modifier.fadingEdges(row, horizontal = true), row, PaddingValues(horizontal = 20.dp)) {
                            items(favStaff) { a ->
                                PersonCard(a.image, a.name, "", AuthorActivity::class.java, "author", a, copyName = false)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun LazyListScope.favSection(title: Int, list: List<Media>?, isOther: Boolean) {
        item {
            if (list == null) {
                // the heading held its place, unseen, while the favourites loaded
                SectionTitle(stringResource(title), Modifier.padding(start = 8.dp).alpha(0f))
                Box(Modifier.fillMaxWidth().padding(90.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else if (list.isNotEmpty()) {
                SectionTitle(stringResource(title), Modifier.slideEntrance().padding(start = 8.dp))
                val row = rememberLazyListState()
                LazyRow(Modifier.fadingEdges(row, horizontal = true), row, PaddingValues(horizontal = 20.dp)) {
                    val keys = list.uniqueKeys { it.id }
                    itemsIndexed(list, key = { i, _ -> keys[i] }) { _, media ->
                        MediaCompactCard(media, activity, fav = true, isOtherUser = isOther)
                    }
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    private fun BioWebView() {
        val holder = remember { arrayOfNulls<WebView>(1) }
        DisposableEffect(Unit) {
            onDispose {
                holder[0]?.apply {
                    stopLoading()
                    loadUrl("about:blank")
                    clearHistory()
                    removeAllViews()
                    destroy()
                }
            }
        }
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    holder[0] = this
                    settings.javaScriptEnabled = true
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    setInitialScale(1)
                    setBackgroundColor(ContextCompat.getColor(ctx, android.R.color.transparent))
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            setBackgroundColor(ContextCompat.getColor(ctx, android.R.color.transparent))
                        }

                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            openOrCopyAnilistLink(request?.url.toString())
                            return true
                        }
                    }
                    loadDataWithBaseURL(
                        null,
                        getFullAniHTML(
                            user.about ?: "",
                            ContextCompat.getColor(ctx, R.color.bg_opp),
                            isProfileBio = true,
                            profileColor = user.options?.profileColor
                        ),
                        "text/html; charset=utf-8", "UTF-8", null
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }

    companion object {
        fun newInstance(query: Query.UserProfile): ProfileFragment {
            val args = Bundle().apply {
                putSerializable("user", query)
            }
            return ProfileFragment().apply {
                arguments = args
            }
        }
    }

}
