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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.lazy.LazyListState
import ani.dantotsu.ui.components.ActivityHeatmap
import java.time.LocalDate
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
    // State, so a fresh profile replacing the saved copy (see ProfileCache) redraws the tab.
    private val userState = mutableStateOf<Query.UserProfile?>(null)
    private val user: Query.UserProfile get() = userState.value!!
    private var favStaff by mutableStateOf<List<Author>>(emptyList())
    private var favCharacter by mutableStateOf<List<Character>>(emptyList())
    private var favAnime by mutableStateOf<List<Media>?>(null)
    private var favManga by mutableStateOf<List<Media>?>(null)
    private var peopleLoaded by mutableStateOf(false)
    private var activityDays by mutableStateOf<Map<LocalDate, Int>?>(null)

    /** Resumed and the shown tab: the only time the bio may animate. */
    private var active by mutableStateOf(false)

    /** One bio WebView for the view's life, so scrolling back to it does not reload the page. */
    private var bioWebView: WebView? = null
    private var bioLoaded: String? = null

    val model: ProfileViewModel by activityViewModels()
    private val profileModel: UserProfileViewModel by activityViewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        if (userState.value == null) {
            userState.value = arguments?.getSerializableCompat<Query.UserProfile>("user") as Query.UserProfile
        }
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { DantotsuTheme { ProfileContent() } }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) { model.setData(user.id) }
        model.getAnimeFav().observe(viewLifecycleOwner) { if (it != null) favAnime = it }
        model.getMangaFav().observe(viewLifecycleOwner) { if (it != null) favManga = it }
        model.getActivity().observe(viewLifecycleOwner) { activityDays = it }
        viewLifecycleOwner.lifecycleScope.launch {
            profileModel.state.collect { state ->
                val fresh = state.user ?: return@collect
                if (fresh.id == user.id && fresh != user) {
                    userState.value = fresh
                    loadPeople()
                }
            }
        }
        loadPeople()
    }

    private fun loadPeople() {
        favCharacter = user.favourites?.characters?.nodes?.map { i ->
            Character(i.id, i.name.full, i.image.large, i.image.large, "", i.isFavourite)
        } ?: emptyList()
        favStaff = user.favourites?.staff?.nodes?.map { i ->
            Author(i.id, i.name.full, i.image.large, "", isFav = i.isFavourite)
        } ?: emptyList()
        peopleLoaded = true
    }

    override fun onResume() {
        super.onResume()
        active = !isHidden
    }

    override fun onPause() {
        active = false
        super.onPause()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        active = !hidden && isResumed
    }

    override fun onDestroyView() {
        bioWebView?.apply {
            (parent as? ViewGroup)?.removeView(this)
            stopLoading()
            loadUrl("about:blank")
            clearHistory()
            removeAllViews()
            destroy()
        }
        bioWebView = null
        bioLoaded = null
        super.onDestroyView()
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
        val list = rememberLazyListState()
        BioAnimationGate(list)
        LazyColumn(
            Modifier.fillMaxSize().nestedScrollToViews(),
            state = list,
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
                    val stats = listOf(
                        ani.dantotsu.ui.components.StatTile(stringResource(R.string.episodes_watched), (anime?.episodesWatched ?: 0).toString()),
                        ani.dantotsu.ui.components.StatTile(stringResource(R.string.days_watched), ((anime?.minutesWatched ?: 0) / (24 * 60)).toString()),
                        ani.dantotsu.ui.components.StatTile(stringResource(R.string.anime_mean_score), (anime?.meanScore ?: 0f).toString(), accent = true),
                        ani.dantotsu.ui.components.StatTile(stringResource(R.string.chapters_read), (manga?.chaptersRead ?: 0).toString()),
                        ani.dantotsu.ui.components.StatTile(stringResource(R.string.volume_read), (manga?.volumesRead ?: 0).toString()),
                        ani.dantotsu.ui.components.StatTile(stringResource(R.string.manga_mean_score), (manga?.meanScore ?: 0f).toString(), accent = true),
                    )
                    val look = ani.dantotsu.ui.components.rememberInfoLayout()
                    if (look.classic) {
                        Column(Modifier.padding(horizontal = 32.dp, vertical = 16.dp)) {
                            stats.forEach { StatRow(it.label, it.value) }
                        }
                    } else {
                        ani.dantotsu.ui.components.StatTileGrid(
                            stats, look.containers,
                            Modifier.padding(horizontal = if (look.containers) 16.dp else 24.dp, vertical = 8.dp),
                        )
                    }
                }
                activityDays?.takeIf { it.isNotEmpty() }?.let { days ->
                    item(key = "activity") { ActivityHeatmap(days, onOpen = { activity.openFeedTab() }) }
                }
                if (user.about != null) {
                    item(key = BIO_KEY) {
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

    /*
     * An animated SVG in the bio (SMIL or CSS) is redrawn every frame on the app's render thread,
     * which made scrolling lag. As in AniSequel (NovaDynamicSvg), it animates only while it can be
     * seen: the WebView is paused off screen, on another tab and in the background. While the list
     * scrolls only the bio's SVGs are hidden (dtSetSvgPaused in AniMarkdown): pausing the whole
     * WebView then left the rest of the bio, its text and pictures, undrawn.
     * AniSequel, https://github.com/orintarotsumugi/AniSequel, Copyright (c) 2026
     * Rintarotsumugi, MIT License (full notice in ui/components/ActivityHeatmap.kt).
     */
    @Composable
    private fun BioAnimationGate(list: LazyListState) {
        val bioVisible by remember { derivedStateOf { list.layoutInfo.visibleItemsInfo.any { it.key == BIO_KEY } } }
        val shown = bioVisible && active
        val scrolling = list.isScrollInProgress
        LaunchedEffect(shown) {
            bioWebView?.let { if (shown) it.onResume() else it.onPause() }
        }
        LaunchedEffect(scrolling) {
            bioWebView?.evaluateJavascript("window.dtSetSvgPaused && window.dtSetSvgPaused($scrolling)", null)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    private fun BioWebView() {
        val about = user.about ?: ""
        AndroidView(
            factory = { ctx ->
                // reuse the loaded page when the item comes back into view
                bioWebView?.also { (it.parent as? ViewGroup)?.removeView(it) } ?: createBioWebView(ctx).also { bioWebView = it }
            },
            update = { webView ->
                if (bioLoaded != about) {
                    bioLoaded = about
                    webView.loadDataWithBaseURL(
                        null,
                        getFullAniHTML(
                            about,
                            ContextCompat.getColor(webView.context, R.color.bg_opp),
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

    @SuppressLint("SetJavaScriptEnabled")
    private fun createBioWebView(ctx: android.content.Context) = WebView(ctx).apply {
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
    }

    companion object {
        private const val BIO_KEY = "bio"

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
