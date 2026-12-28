package ani.dantotsu.media

import ani.dantotsu.connections.MediaServiceType
import androidx.compose.runtime.key
import androidx.compose.runtime.neverEqualPolicy
import ani.dantotsu.ui.theme.PoppinsFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import ani.dantotsu.ui.theme.padding
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import ani.dantotsu.openLinkInBrowser
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import ani.dantotsu.ui.components.ProgressSpinner
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import ani.dantotsu.ui.components.nestedScrollToViews
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.CountdownBadge
import ani.dantotsu.ui.theme.DantotsuTheme
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.text.HtmlCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.GenresViewModel
import ani.dantotsu.copyToClipboard
import ani.dantotsu.currActivity
import ani.dantotsu.getThemeColor
import ani.dantotsu.media.anime.MpvPlayerActivity
import ani.dantotsu.others.AnimeThemeTrack
import ani.dantotsu.others.AnimeThemeVideo
import ani.dantotsu.others.AnimeThemesRepository
import ani.dantotsu.openLinkInCustomTab
import ani.dantotsu.displayTimer
import ani.dantotsu.isOnline
import ani.dantotsu.loadImage
import ani.dantotsu.navBarHeight
import ani.dantotsu.setBaseline
import ani.dantotsu.profile.User
import ani.dantotsu.px
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import ani.dantotsu.media.mangaupdates.MangaAnimeUtil
import ani.dantotsu.util.Logger
import com.xwray.groupie.GroupieAdapter
import io.noties.markwon.Markwon
import io.noties.markwon.SoftBreakAddsNewLinePlugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Serializable
import java.net.URLEncoder


class MediaInfoFragment : Fragment() {
    private var themeMediaPlayer: android.media.MediaPlayer? = null
    private val genreModel: GenresViewModel by activityViewModels()
    private val model: MediaDetailsViewModel by activityViewModels()
    private var type = "ANIME"

    // the view model posts the same Media again after filling it in, so every post must redraw
    private val media = mutableStateOf<Media?>(null, neverEqualPolicy())
    private val mediaRevision = mutableIntStateOf(0)
    private val subDub = mutableStateOf<Pair<Int, Int>?>(null)
    private val adaptation = mutableStateOf<String?>(null)
    private val prediction = mutableStateOf<String?>(null)
    private val bottomPad = mutableIntStateOf(0)
    private val scrollTop = mutableIntStateOf(0)
    private val nowPlaying = mutableStateOf<NowPlaying?>(null)
    private val genres = mutableStateListOf<Pair<String, String>>()
    private val genresDone = mutableStateOf(false)
    private var loadedGenresFor: Int? = null
    private var anchorView: View? = null
    private var anchorListener: View.OnLayoutChangeListener? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { DantotsuTheme { InfoScreen() } }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val offline = PrefManager.getVal<Boolean>(PrefName.OfflineMode) || !isOnline(requireContext())
        offlineMode = offline
        val activity = requireActivity() as MediaDetailsActivity
        if (activity.bindingReady) setupBaselineAnchor(activity)

        model.scrolledToTop.observe(viewLifecycleOwner) { if (it) scrollTop.intValue++ }
        model.getMedia().observe(viewLifecycleOwner) { m ->
            if (m != null) {
                if (m.manga != null) type = "MANGA"
                media.value = m
                mediaRevision.intValue++
                if (m.manga != null && !offline) {
                    model.loadMangaExtras(m)
                    model.adaptation.observe(viewLifecycleOwner) { it?.let(::displayAnimeAdaptation) }
                    model.nextRelease.observe(viewLifecycleOwner) { it?.let(::displayNextChapterPrediction) }
                }
                loadGenres(m, offline)
            }
        }
        model.getSubDubCounts().observe(viewLifecycleOwner) { subDub.value = it }
    }

    private var offlineMode = false

    override fun onDestroyView() {
        stopThemeAudio()
        anchorListener?.let { anchorView?.removeOnLayoutChangeListener(it) }
        anchorView = null
        anchorListener = null
        super.onDestroyView()
    }

    override fun onPause() {
        stopThemeAudio()
        super.onPause()
    }

    override fun onDestroy() {
        stopThemeAudio()
        super.onDestroy()
    }

    private fun setupBaselineAnchor(activity: MediaDetailsActivity) {
        val anchor = activity.binding.mediaBottomBarContainer ?: activity.binding.commentMessageContainer
        val includeSystem = anchor != activity.binding.mediaBottomBarContainer
        fun update() {
            val landscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            val verticalSidebar = anchor.height > anchor.width && landscape
            val h = if (anchor.isVisible && !verticalSidebar) anchor.measuredHeight else 0
            bottomPad.intValue = (if (includeSystem) navBarHeight else 0) + h
        }
        val listener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> update() }
        anchor.addOnLayoutChangeListener(listener)
        anchorView = anchor
        anchorListener = listener
        anchor.post { update() }
    }

    private fun loadGenres(m: Media, offline: Boolean) {
        if (loadedGenresFor == m.id) return
        loadedGenresFor = m.id
        genres.clear()
        genresDone.value = false
        if (m.genres.isEmpty()) return
        if (offline) {
            m.genres.forEach { genres.add(it to "") }
            genresDone.value = true
            return
        }
        genreModel.doneListener = { genresDone.value = true }
        genreModel.genres?.let { loaded ->
            loaded.forEach { (k, v) -> genres.add(k to v) }
            if (genreModel.done) genresDone.value = true
        }
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            genreModel.loadGenres(m.genres) {
                MainScope().launch { genres.add(it) }
            }
        }
    }

    private fun displayAnimeAdaptation(a: MangaAnimeUtil.AnimeAdaptation) {
        adaptation.value = if (a.hasAdaptation) "Start: ${a.animeStart ?: "Unknown"}\nEnd: ${a.animeEnd ?: "Ongoing"}" else null
    }

    private fun displayNextChapterPrediction(p: MangaAnimeUtil.NextRelease) {
        if (p.error == null && p.nextReleaseDate != null) {
            val dateFormat = java.text.SimpleDateFormat("d MMMM", java.util.Locale.US)
            prediction.value = "Current: ${p.latestChapter ?: "Unknown"}\n" +
                "${p.nextChapter ?: "Next chapter"} releases on ${dateFormat.format(p.nextReleaseDate)}"
        } else {
            prediction.value = null
            if (p.error != null) Logger.log("Next chapter prediction error: ${p.error}")
        }
    }

    private inner class MediaWebChromeClient : WebChromeClient() {
        private var mCustomView: View? = null
        private var mCustomViewCallback: CustomViewCallback? = null
        private var mOriginalSystemUiVisibility = 0

        override fun onHideCustomView() {
            (requireActivity().window.decorView as FrameLayout).removeView(mCustomView)
            mCustomView = null
            requireActivity().window.decorView.systemUiVisibility = mOriginalSystemUiVisibility
            mCustomViewCallback?.onCustomViewHidden()
            mCustomViewCallback = null
        }

        override fun onShowCustomView(
            paramView: View,
            paramCustomViewCallback: CustomViewCallback
        ) {
            if (mCustomView != null) {
                onHideCustomView()
                return
            }
            mCustomView = paramView
            mOriginalSystemUiVisibility = requireActivity().window.decorView.systemUiVisibility
            mCustomViewCallback = paramCustomViewCallback
            (requireActivity().window.decorView as FrameLayout).addView(
                mCustomView,
                FrameLayout.LayoutParams(-1, -1)
            )
            @Suppress("DEPRECATION")
            requireActivity().window.decorView.systemUiVisibility =
                3846 or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }

    private fun formatEpisodeDuration(episodeDuration: Int?): String {
        if (episodeDuration == null) return "??"
        val hours = episodeDuration / 60
        val minutes = episodeDuration % 60
        return buildString {
            if (hours > 0) {
                append("$hours hour")
                if (hours > 1) append("s")
            }
            if (minutes > 0) {
                if (hours > 0) append(", ")
                append("$minutes min")
                if (minutes > 1) append("s")
            }
        }.ifEmpty { "??" }
    }

    private fun resolveRankingTimePeriod(rank: ani.dantotsu.connections.anilist.api.MediaRank, formattedContext: String): String {
        val isAllTime = rank.allTime == true || formattedContext.contains("All Time", ignoreCase = true)
        val seasonName = rank.season?.name?.lowercase()?.replaceFirstChar(Char::titlecase)

        return when {
            isAllTime -> if (formattedContext.contains("All Time", ignoreCase = true)) "" else "All Time"
            seasonName != null && rank.year != null -> "$seasonName ${rank.year}"
            rank.year != null -> "${rank.year}"
            seasonName != null -> seasonName
            else -> ""
        }
    }

    private fun resolveNewsImage(media: Media, watchOrderImage: String?): String? {
        return media.relations?.firstOrNull { it.cover != null && it.cover != media.cover }?.cover
            ?: media.characters?.firstOrNull()?.image
            ?: media.relations?.firstOrNull { it.banner != null && it.banner != media.banner }?.banner
            ?: media.cover?.takeIf { it != watchOrderImage }
            ?: media.banner
            ?: media.cover
    }

    private fun launchTagSearchIntent(context: Context, tagText: String, isAdult: Boolean) {
        val intent = Intent(context, SearchActivity::class.java)
            .putExtra("type", type)
            .putExtra("sortBy", Anilist.sortBy[2])
            .putExtra("tag", tagText.substringBefore(" :"))
            .putExtra("search", true)
            .also {
                if (isAdult) {
                    if (!Anilist.adult) {
                        Toast.makeText(
                            context,
                            currActivity()?.getString(R.string.content_18),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    it.putExtra("hentai", true)
                }
            }
        ContextCompat.startActivity(context, intent, null)
    }

    private fun launchThemeTrack(
        media: Media,
        track: AnimeThemeTrack,
        selectedVideo: AnimeThemeVideo?,
        audioOnly: Boolean = false,
        onPlayAudio: (AnimeThemeTrack, AnimeThemeVideo) -> Unit
    ) {
        val vid = selectedVideo ?: track.primaryVideo
        if (audioOnly && vid != null && !vid.audioUrl.isNullOrBlank()) {
            onPlayAudio(track, vid)
            return
        }
        val streamUrl = if (audioOnly) vid?.audioUrl ?: vid?.link else vid?.link ?: vid?.audioUrl
        if (streamUrl.isNullOrBlank()) {
            openLinkInCustomTab(AnimeThemesRepository.buildYoutubeSearchUrl(track, media.userPreferredName))
            return
        }
        val label = buildString {
            append("${track.slug}: ${track.songTitle}")
            if (!track.artist.isNullOrBlank()) append(" — ${track.artist}")
            if (audioOnly) append(" (Audio)")
        }
        MpvPlayerActivity.launchStandaloneStream(
            context = requireContext(),
            title = media.userPreferredName,
            subtitle = label,
            streamUrl = streamUrl,
            coverUrl = media.cover
        )
    }

    private fun launchThemeStandaloneVideo(media: Media, track: AnimeThemeTrack, streamUrl: String) {
        MpvPlayerActivity.launchStandaloneStream(
            context = requireContext(),
            title = media.userPreferredName,
            subtitle = "${track.slug}: ${track.songTitle}",
            streamUrl = streamUrl,
            coverUrl = media.cover
        )
    }


    // ---- theme audio -------------------------------------------------------------------------

    private var nowTrack: AnimeThemeTrack? = null
    private var nowVideo: AnimeThemeVideo? = null

    private fun playThemeAudio(media: Media, track: AnimeThemeTrack, video: AnimeThemeVideo) {
        val audioUrl = video.audioUrl
        if (audioUrl.isNullOrBlank()) {
            if (video.link.isNotBlank()) launchThemeStandaloneVideo(media, track, video.link)
            return
        }
        stopThemeAudio()
        nowTrack = track
        nowVideo = video
        nowPlaying.value = NowPlaying("${track.slug}: ${track.songTitle}", true, video.link.isNotBlank())
        val mp = android.media.MediaPlayer().apply {
            setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            setOnPreparedListener { player ->
                if (!isAdded) { player.release(); return@setOnPreparedListener }
                player.start()
                nowPlaying.value = nowPlaying.value?.let { NowPlaying(it.title, true, it.hasVideo) }
            }
            setOnCompletionListener {
                if (isAdded) nowPlaying.value = nowPlaying.value?.let { NowPlaying(it.title, false, it.hasVideo) }
            }
            setOnErrorListener { _, _, _ ->
                if (isAdded) {
                    toast(getString(R.string.error_message, "Failed to play ${track.songTitle}"))
                    stopThemeAudio()
                }
                true
            }
        }
        themeMediaPlayer = mp
        runCatching {
            mp.setDataSource(audioUrl)
            mp.prepareAsync()
        }.onFailure {
            stopThemeAudio()
            openLinkInCustomTab(AnimeThemesRepository.buildYoutubeSearchUrl(track, media.userPreferredName))
        }
    }

    private fun togglePause() {
        val player = themeMediaPlayer ?: return
        runCatching {
            if (player.isPlaying) player.pause() else player.start()
            nowPlaying.value = nowPlaying.value?.let { NowPlaying(it.title, player.isPlaying, it.hasVideo) }
        }
    }

    private fun stopThemeAudio() {
        runCatching { themeMediaPlayer?.stop() }
        runCatching { themeMediaPlayer?.release() }
        themeMediaPlayer = null
        nowPlaying.value = null
    }

    private fun themeActions(m: Media) = ThemeActions(
        launchTrack = { track, video, audioOnly ->
            launchThemeTrack(m, track, video, audioOnly) { t, v -> playThemeAudio(m, t, v) }
        },
        openUrl = { openLinkInCustomTab(it) },
        searchYoutube = { openLinkInCustomTab(AnimeThemesRepository.buildYoutubeSearchUrl(it, m.userPreferredName)) },
        toggleAudioOnly = {
            val next = !PrefManager.getVal<Boolean>(PrefName.AnimeThemesAudioOnly)
            PrefManager.setVal(PrefName.AnimeThemesAudioOnly, next)
            toast(getString(if (next) R.string.theme_audio_only_on else R.string.theme_audio_only_off))
            next
        },
        togglePause = ::togglePause,
        openNowPlayingVideo = {
            val t = nowTrack
            val v = nowVideo
            stopThemeAudio()
            if (t != null && v != null) launchThemeStandaloneVideo(m, t, v.link)
        },
        stop = ::stopThemeAudio,
    )

    // ---- UI ------------------------------------------------------------------------------------

    private fun openMedia(m: Media) {
        ContextCompat.startActivity(
            requireContext(),
            Intent(requireContext(), MediaDetailsActivity::class.java).putExtra("media", m as Serializable),
            null
        )
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun InfoScreen() {
        val m = media.value
        val scroll = rememberScrollState()
        LaunchedEffect(scrollTop.intValue) { if (scrollTop.intValue > 0) scroll.scrollTo(0) }
        val radius by animateDpAsState(if (scroll.value == 0) 32.dp else 0.dp, label = "corner")
        val density = LocalDensity.current
        val look = ani.dantotsu.ui.components.rememberInfoLayout()
        Box(
            Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = radius, topEnd = radius))
                .background(MaterialTheme.colorScheme.surface),
        ) {
            if (m == null) {
                ProgressSpinner(Modifier.align(Alignment.TopCenter).padding(MaterialTheme.padding.extraLarge))
                return@Box
            }
            Column(Modifier.fillMaxSize().nestedScrollToViews().verticalScroll(scroll).padding(bottom = with(density) { bottomPad.intValue.toDp() })) {
                ExtensionLibraryBar(m)
                // rebuilt on each post, as the old screen re-bound every view
                key(mediaRevision.intValue) {
                    if (m.origin == MediaServiceType.EXTENSIONS.id) {
                        ExtensionMainInfo(m)
                        GenresSection(m)
                    } else if (look.classic) {
                        MainInfo(m)
                        SectionsBelow(m)
                    } else {
                        CompactMainInfo(m, look.containers)
                        CompactSectionsBelow(m, look.containers)
                    }
                }
            }
        }
    }

    @Composable
    private fun ExtensionLibraryBar(m: Media) {
        val snap by ani.dantotsu.connections.extensions.ExtensionLibraryStore.state.collectAsState()
        val entry = snap.entries.firstOrNull { it.mediaId == m.id }
        val extMeta = ani.dantotsu.media.manga.ExtensionMetaCache.getForMedia(m.id)
        val animeMeta = ani.dantotsu.media.manga.ExtensionMetaCache.getAnimeForMedia(m.id)
        if (m.origin != MediaServiceType.EXTENSIONS.id && entry == null && extMeta == null && animeMeta == null) return

        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val context = LocalContext.current
        var showCats by remember { mutableStateOf(false) }
        var showMigrate by remember { mutableStateOf(false) }

        androidx.compose.foundation.layout.FlowRow(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 16.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        ) {
            if (m.origin != MediaServiceType.EXTENSIONS.id) {
                ExtensionLibraryToggleButton(entry, extMeta, animeMeta, scope)
            }
            if (m.origin == MediaServiceType.EXTENSIONS.id || entry != null) {
                ExtensionTrackButton(m, entry)
            }
            ExtensionLibrarySecondaryActions(
                entry = entry,
                extMeta = extMeta,
                context = context,
                onShowCats = { showCats = true },
                onShowMigrate = { showMigrate = true },
            )
        }

        ExtensionLibraryDialogs(
            entry = entry,
            categories = snap.categories,
            showCats = showCats,
            showMigrate = showMigrate,
            context = context,
            scope = scope,
            onDismissCats = { showCats = false },
            onDismissMigrate = { showMigrate = false },
        )
    }

    @Composable
    private fun ExtensionTrackButton(
        m: Media,
        entry: ani.dantotsu.connections.extensions.LibraryEntry?,
    ) {
        val trackCount = entry?.boundTrackers?.size ?: 0
        val trackLabel = if (trackCount > 0) {
            stringResource(R.string.ext_track_count, trackCount)
        } else {
            stringResource(R.string.ext_track)
        }
        androidx.compose.material3.OutlinedButton(
            onClick = { ani.dantotsu.extensions.ui.ExtensionTrackingSheet.show(parentFragmentManager, m) },
        ) {
            androidx.compose.material3.Icon(
                painterResource(R.drawable.ic_round_sync_24),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(trackLabel, fontFamily = PoppinsFamily, maxLines = 1)
        }
    }

    @Composable
    private fun androidx.compose.foundation.layout.FlowRowScope.ExtensionLibraryToggleButton(
        entry: ani.dantotsu.connections.extensions.LibraryEntry?,
        extMeta: ani.dantotsu.media.manga.MangaMetaSnapshot?,
        animeMeta: ani.dantotsu.media.manga.AnimeMetaSnapshot?,
        scope: kotlinx.coroutines.CoroutineScope,
    ) {
        if (entry != null) {
            androidx.compose.material3.Button(
                onClick = {
                    scope.launch {
                        ani.dantotsu.connections.extensions.ExtensionLibraryStore.removeFromLibrary(setOf(entry.id))
                        ani.dantotsu.snackString(getString(R.string.ext_removed_from_library, entry.title))
                    }
                },
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.ext_in_library), fontFamily = PoppinsFamily, maxLines = 1)
            }
        } else if (extMeta != null || animeMeta != null) {
            androidx.compose.material3.FilledTonalButton(
                onClick = {
                    scope.launch {
                        val newEntry = if (extMeta != null) {
                            ani.dantotsu.connections.extensions.ExtensionLibraryStore.fromSManga(
                                extMeta.sourceId,
                                extMeta.sourceName,
                                "",
                                extMeta.sManga,
                            )
                        } else {
                            val aMeta = animeMeta!!
                            ani.dantotsu.connections.extensions.ExtensionLibraryStore.fromSAnime(
                                aMeta.sourceId,
                                aMeta.sourceName,
                                "",
                                aMeta.sAnime,
                            )
                        }
                        ani.dantotsu.connections.extensions.ExtensionLibraryStore.addOrUpdateEntry(newEntry, markFavorite = true)
                        ani.dantotsu.snackString(getString(R.string.ext_added_to_library, newEntry.title))
                    }
                },
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.ext_add_to_library), fontFamily = PoppinsFamily, maxLines = 1)
            }
        }
    }

    @Composable
    private fun ExtensionLibrarySecondaryActions(
        entry: ani.dantotsu.connections.extensions.LibraryEntry?,
        extMeta: ani.dantotsu.media.manga.MangaMetaSnapshot?,
        context: android.content.Context,
        onShowCats: () -> Unit,
        onShowMigrate: () -> Unit,
    ) {
        if (entry != null) {
            androidx.compose.material3.OutlinedButton(onClick = onShowCats) {
                Text(stringResource(R.string.ext_categories), fontFamily = PoppinsFamily, maxLines = 1)
            }
            androidx.compose.material3.OutlinedButton(onClick = onShowMigrate) {
                Text(stringResource(R.string.ext_migrate_entry), fontFamily = PoppinsFamily, maxLines = 1)
            }
        }
        if (extMeta != null) {
            androidx.compose.material3.OutlinedButton(
                onClick = {
                    ani.dantotsu.media.manga.SMangaAboutSheet.show(parentFragmentManager, extMeta) { related ->
                        val relEntry = ani.dantotsu.connections.extensions.ExtensionLibraryStore.fromSManga(
                            extMeta.sourceId,
                            extMeta.sourceName,
                            "",
                            related,
                        )
                        ani.dantotsu.extensions.ui.openExtensionMediaDetails(context, relEntry)
                    }
                },
            ) {
                Text(stringResource(R.string.ext_more_source_info), fontFamily = PoppinsFamily, maxLines = 1)
            }
        }
    }

    @Composable
    private fun ExtensionLibraryDialogs(
        entry: ani.dantotsu.connections.extensions.LibraryEntry?,
        categories: List<ani.dantotsu.connections.extensions.LibraryCategory>,
        showCats: Boolean,
        showMigrate: Boolean,
        context: android.content.Context,
        scope: kotlinx.coroutines.CoroutineScope,
        onDismissCats: () -> Unit,
        onDismissMigrate: () -> Unit,
    ) {
        if (showCats && entry != null) {
            ani.dantotsu.extensions.ui.AssignCategoriesDialog(
                categories = categories,
                initialSelected = entry.categoryIds,
                onAddCategory = { name -> scope.launch { ani.dantotsu.connections.extensions.ExtensionLibraryStore.addCategory(name) } },
                onConfirm = { picked ->
                    onDismissCats()
                    scope.launch {
                        ani.dantotsu.connections.extensions.ExtensionLibraryStore.setEntryCategories(setOf(entry.id), picked)
                    }
                },
                onDismiss = onDismissCats,
            )
        }

        if (showMigrate && entry != null) {
            ani.dantotsu.extensions.ui.SingleEntryMigrationDialog(
                entry = entry,
                onMigrated = { migrated ->
                    ani.dantotsu.extensions.ui.openExtensionMediaDetails(context, migrated)
                    activity?.finish()
                },
                onDismiss = onDismissMigrate,
            )
        }
    }

    @Composable
    private fun MainInfo(m: Media) {
        Column(Modifier.padding(start = 32.dp, end = 32.dp, top = 16.dp, bottom = 16.dp)) {
            if (m.anime != null) CountdownIfAiring(m)
            InfoRow(
                stringResource(R.string.mean_score), m.meanScore?.let { (it / 10.0).toString() } ?: "??",
                accent = true, suffix = stringResource(R.string.score_suffix),
            )
            InfoRow(stringResource(R.string.status_title), m.status ?: "")
            InfoRow(stringResource(if (m.anime != null) R.string.total_eps else R.string.total_chaps), totalCount(m))
            SubDubRow()
            m.anime?.let { InfoRow(stringResource(R.string.ep_duration), formatEpisodeDuration(it.episodeDuration)) }
            InfoRow(stringResource(R.string.format), m.format ?: "")
            InfoRow(stringResource(R.string.source), m.source ?: "")
            PeopleRows(m)
            m.anime?.let { InfoRow(stringResource(R.string.season), "${it.season ?: "??"} ${it.seasonYear ?: "??"}") }
            InfoRow(stringResource(R.string.start_date), m.startDate?.toString() ?: "??")
            InfoRow(stringResource(R.string.end_date), m.endDate?.toString() ?: "??")
            // Services without these counts (MangaBaka, Comick) would show "null".
            m.popularity?.let { InfoRow(stringResource(R.string.popularity), it.toString()) }
            m.favourites?.let { InfoRow(stringResource(R.string.favourites), it.toString()) }
            NameRows(m)
        }
        LateDetail(stringResource(R.string.next_chapter_prediction), prediction.value)
        LateDetail(stringResource(R.string.anime_adaptation), adaptation.value)
        Description(m)
    }

    private fun totalCount(m: Media): String {
        val a = m.anime ?: return (m.manga?.totalChapters ?: "~").toString()
        return if (a.nextAiringEpisode != null) "${a.nextAiringEpisode} | ${a.totalEpisodes ?: "~"}" else (a.totalEpisodes ?: "~").toString()
    }

    @Composable
    private fun SubDubRow() {
        val (sub, dub) = subDub.value ?: return
        if (sub <= 0 && dub <= 0) return
        SubDubInfoRow(sub, dub)
    }

    @Composable
    private fun PeopleRows(m: Media) {
        m.anime?.mainStudio?.let { studio ->
            InfoRow(stringResource(R.string.main_studio), studio.name, accent = true, onClick = {
                ContextCompat.startActivity(requireActivity(), Intent(requireContext(), StudioActivity::class.java).putExtra("studio", studio as Serializable), null)
            })
        }
        val author = m.anime?.author ?: m.manga?.author ?: return
        // The author page reads AniList or MAL; Comick authors open their Comick page.
        // MangaBaka authors are only names.
        val slug = author.slug
        val hasAuthorPage = m.origin == null || m.origin == MediaServiceType.MAL.id
        val open = (hasAuthorPage || slug != null) && (m.anime != null || !offlineMode)
        val onClick: (() -> Unit)? = if (!open) null
        else if (slug != null) { { ani.dantotsu.media.comick.ComickPersonActivity.open(requireContext(), slug, author.name) } }
        else { { openAuthor(author) } }
        InfoRow(stringResource(R.string.author), author.name ?: "", onClick = onClick, accent = true)
    }

    private fun openAuthor(author: Author) {
        ContextCompat.startActivity(requireActivity(), Intent(requireContext(), AuthorActivity::class.java).putExtra("author", author as Serializable), null)
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun NameRows(m: Media) {
        Spacer(Modifier.height(16.dp))
        if (m.name != null) InfoRow(stringResource(R.string.name_romaji), m.nameRomaji, stacked = true, onLongClick = { copyToClipboard(m.nameRomaji) })
        InfoRow(stringResource(R.string.name), m.name ?: m.nameRomaji, stacked = true, onLongClick = { copyToClipboard(m.name ?: m.nameRomaji) })
    }

    /** These two arrive late and faded up into place. */
    @Composable
    private fun LateDetail(title: String, body: String?) {
        androidx.compose.animation.AnimatedVisibility(
            body != null,
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(250)) +
                androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(250)) { 20 },
        ) {
            body?.let { Column { Detail(title, it) } }
        }
    }

    @Composable
    private fun Description(m: Media) {
        val html = (m.description ?: "null").replace("\\n", "<br>").replace("\\\"", "\"")
        val text = if (html == "null") AnnotatedString(stringResource(R.string.no_description_available)) else AnnotatedString.fromHtml(html)
        var expanded by remember(m.id) { mutableStateOf(false) }
        DetailHeading(stringResource(R.string.description))
        Text(
            text, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp,
            maxLines = if (expanded) 100 else 5, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 16.dp).animateContentSize().clickable { expanded = !expanded },
        )
    }

    @Composable
    private fun CountdownIfAiring(m: Media) {
        val a = m.anime ?: return
        val next = a.nextAiringEpisode
        val time = a.nextAiringEpisodeTime
        if (next != null && time != null && time - System.currentTimeMillis() / 1000 <= 86400 * 28L) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CountdownBadge(next + 1, time * 1000) }
        }
    }

    @Composable
    private fun DetailHeading(title: String) {
        Text(
            title, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(horizontal = 32.dp),
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
        )
    }

    @Composable
    private fun Detail(title: String, body: String) {
        DetailHeading(title)
        Text(body, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 32.dp, vertical = 16.dp))
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun SectionsBelow(m: Media) {
        val offline = offlineMode
        val context = LocalContext.current
        Spacer(Modifier.height(8.dp))
        SynonymsSection(m)
        if (!offline) UsersSection(m)
        MediaAndThemes(m)
        GenresSection(m)
        if (m.tags.isNotEmpty() && !offline) TagsSection(m, context)
        RankingAndLinks(m)
        if (!offline) QuelSections(m)
        ReviewsSection(m)
        if (!offline) RecyclerSections(m)
        if (!offline) StacksSection(m)
    }

    /** MangaBaka only: the stacks that hold this title, and a way to add it to one of the user's. */
    @Composable
    private fun StacksSection(m: Media) {
        if (m.manga == null || ani.dantotsu.connections.MediaServiceType.current() != ani.dantotsu.connections.MediaServiceType.MANGABAKA) return
        androidx.compose.runtime.LaunchedEffect(m.id) { model.loadStacks(m) }
        val stacks by model.stacks.collectAsState()
        val context = LocalContext.current
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            val list = stacks.orEmpty()
            if (list.isNotEmpty()) {
                ani.dantotsu.media.stacks.StackRow(stringResource(R.string.in_stacks), list, onMore = {
                    scope.launch {
                        val id = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            ani.dantotsu.connections.mangabaka.MangaBaka.query.findMangaBakaId(m)
                        } ?: return@launch
                        ani.dantotsu.media.stacks.StacksActivity.open(context, seriesId = id, title = getString(R.string.in_stacks))
                    }
                }) { ani.dantotsu.media.stacks.openStack(context, it) }
            }
            // MangaBaka lists Anime News Network articles about the title; the newest three, then "more".
            val news by model.news.collectAsState()
            news?.takeIf { it.second.isNotEmpty() }?.let { (seriesId, items) ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 32.dp, end = 16.dp, top = 8.dp)) {
                    Text(
                        stringResource(R.string.news), color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f),
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                    )
                    if (items.size > 3) Text(
                        stringResource(R.string.more), color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable {
                            ani.dantotsu.media.mangabaka.MangaBakaNewsActivity.open(context, seriesId, getString(R.string.news))
                        }.padding(8.dp),
                    )
                }
                items.take(3).forEach { n ->
                    Text(
                        n.title, color = MaterialTheme.colorScheme.primary, fontSize = 14.sp,
                        modifier = Modifier.fillMaxWidth().clickable { openLinkInBrowser(n.url) }
                            .padding(horizontal = 32.dp, vertical = 6.dp),
                    )
                }
            }
            if (ani.dantotsu.connections.mangabaka.MangaBaka.token != null) {
                Text(
                    stringResource(R.string.add_to_stack), color = MaterialTheme.colorScheme.primary,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
                        .clickable { ani.dantotsu.media.stacks.showAddToStack(requireActivity(), lifecycleScope, m) }
                        .padding(8.dp),
                )
            }
        }
    }

    @Composable
    private fun SynonymsSection(m: Media) {
        val offline = offlineMode
        if (m.manga != null && !offline && m.synonyms.isNotEmpty()) {
            ChipSection(
                stringResource(R.string.synonyms),
                m.synonyms.map { s -> InfoChip(s, onLongClick = { copyToClipboard(s) }) },
            )
        } else if (m.manga != null && m.synonyms.isNotEmpty()) {
            ChipSection(stringResource(R.string.synonyms), m.synonyms.map { s -> InfoChip(s, onLongClick = { copyToClipboard(s) }) })
        }
    }

    @Composable
    private fun UsersSection(m: Media) {
        if (!m.users.isNullOrEmpty()) {
            val users = remember(m.id, m.userStatus, m.userScore, m.userProgress) {
                val list: ArrayList<User> = ArrayList(m.users ?: arrayListOf())
                val uid = Anilist.userid
                if (Anilist.token != null && uid != null && m.userStatus != null) {
                    list.add(0, User(
                        id = uid, name = getString(R.string.you), pfp = Anilist.avatar, banner = "", status = m.userStatus,
                        score = m.userScore.toFloat(), progress = m.userProgress,
                        totalEpisodes = m.anime?.totalEpisodes ?: m.manga?.totalChapters,
                        nextAiringEpisode = m.anime?.nextAiringEpisode,
                    ))
                }
                list
            }
            TitledRecycler(null, users) { MediaSocialAdapter(users, type, requireActivity()) }
        }
    }


    // ---- compact layout (UI settings: Classic layout off) ------------------------------------

    /**
     * The top of the Info tab: score, status and format on one line, then the facts as a grid of
     * small tiles, studio and author, the synopsis, the names and the late manga extras.
     * Rows hide where the old rows hid; empty values are left out instead of shown blank.
     */
    @Composable
    private fun CompactMainInfo(m: Media, containers: Boolean) {
        Spacer(Modifier.height(12.dp))
        if (m.anime != null) Box(Modifier.padding(bottom = 4.dp)) { CountdownIfAiring(m) }
        ani.dantotsu.ui.components.SmallCard(containers) {
            ScoreLine(m)
            ani.dantotsu.ui.components.StatTileGrid(factTiles(m), containers, Modifier.padding(top = 8.dp))
            val people = peopleTiles(m)
            if (people.isNotEmpty()) {
                ani.dantotsu.ui.components.StatTileGrid(people, containers, Modifier.padding(top = 6.dp), columns = 2)
            }
        }
    }

    /** Next chapter prediction and anime adaptation, as they load. */
    @Composable
    private fun UpcomingTiles() {
        val late = listOfNotNull(
            prediction.value?.let { ani.dantotsu.ui.components.StatTile(stringResource(R.string.next_chapter_prediction), it) },
            adaptation.value?.let { ani.dantotsu.ui.components.StatTile(stringResource(R.string.anime_adaptation), it) },
        )
        androidx.compose.animation.AnimatedVisibility(
            late.isNotEmpty(),
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(250)) +
                androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(250)) { 20 },
        ) {
            ani.dantotsu.ui.components.StatTileGrid(
                late, true, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), columns = 2,
            )
        }
    }

    @Composable
    private fun ScoreLine(m: Media) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                m.meanScore?.let { (it / 10.0).toString() } ?: "??", color = MaterialTheme.colorScheme.primary,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 28.sp),
            )
            Text(
                stringResource(R.string.score_suffix) + "  " + stringResource(R.string.mean_score), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp),
                modifier = Modifier.weight(1f).padding(start = 4.dp, bottom = 4.dp), maxLines = 1,
            )
            val right = listOfNotNull(m.status?.takeIf { it.isNotBlank() }, m.format?.takeIf { it.isNotBlank() }).joinToString(" · ")
            if (right.isNotEmpty()) Text(
                right, color = MaterialTheme.colorScheme.onSurface, maxLines = 1,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp),
                modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
            )
        }
    }

    @Composable
    private fun factTiles(m: Media): List<ani.dantotsu.ui.components.StatTile> = buildList {
        val tile = { label: String, value: String? -> value?.takeIf { it.isNotBlank() && it != "null" }?.let { add(ani.dantotsu.ui.components.StatTile(label, it)) } }
        tile(stringResource(if (m.anime != null) R.string.total_eps else R.string.total_chaps), totalCount(m))
        subDub.value?.takeIf { (sub, dub) -> sub > 0 || dub > 0 }?.let { (sub, dub) ->
            add(ani.dantotsu.ui.components.StatTile(stringResource(R.string.sub_dub_label), content = { SubDubValue(sub, dub) }))
        }
        m.anime?.let { tile(stringResource(R.string.ep_duration), formatEpisodeDuration(it.episodeDuration)) }
        tile(stringResource(R.string.source), m.source)
        m.anime?.let { tile(stringResource(R.string.season), "${it.season ?: "??"} ${it.seasonYear ?: "??"}") }
        tile(stringResource(R.string.start_date), m.startDate?.toShortString() ?: "??")
        tile(stringResource(R.string.end_date), m.endDate?.toShortString() ?: "??")
        m.popularity?.let { tile(stringResource(R.string.popularity), it.toString()) }
        m.favourites?.let { tile(stringResource(R.string.favourites), it.toString()) }
    }

    @Composable
    private fun SubDubValue(sub: Int, dub: Int) {
        val color = MaterialTheme.colorScheme.onSurface
        val style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 18.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (sub > 0) {
                androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_sub_cc_outline_24), null, tint = color, modifier = Modifier.size(15.dp))
                Text(sub.toString(), color = color, style = style, modifier = Modifier.padding(start = 3.dp, end = 6.dp))
            }
            if (dub > 0) {
                androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_dub_mic_outline_24), null, tint = color, modifier = Modifier.size(15.dp))
                Text(dub.toString(), color = color, style = style, modifier = Modifier.padding(start = 3.dp))
            }
        }
    }

    /** Main studio and author, tappable as the old rows were. */
    @Composable
    private fun peopleTiles(m: Media): List<ani.dantotsu.ui.components.StatTile> = buildList {
        m.anime?.mainStudio?.let { studio ->
            add(ani.dantotsu.ui.components.StatTile(stringResource(R.string.main_studio), studio.name, accent = true, onClick = {
                ContextCompat.startActivity(requireActivity(), Intent(requireContext(), StudioActivity::class.java).putExtra("studio", studio as Serializable), null)
            }))
        }
        val author = m.anime?.author ?: m.manga?.author
        if (author != null) {
            val slug = author.slug
            val hasAuthorPage = m.origin == null || m.origin == MediaServiceType.MAL.id
            val open = (hasAuthorPage || slug != null) && (m.anime != null || !offlineMode)
            val onClick: (() -> Unit)? = if (!open) null
            else if (slug != null) { { ani.dantotsu.media.comick.ComickPersonActivity.open(requireContext(), slug, author.name) } }
            else { { openAuthor(author) } }
            add(ani.dantotsu.ui.components.StatTile(stringResource(R.string.author), author.name ?: "", accent = onClick != null, onClick = onClick))
        }
    }

    @Composable
    private fun CompactDescription(m: Media, containers: Boolean) {
        val html = (m.description ?: "null").replace("\\n", "<br>").replace("\\\"", "\"")
        val text = if (html == "null") AnnotatedString(stringResource(R.string.no_description_available)) else AnnotatedString.fromHtml(html)
        var expanded by remember(m.id) { mutableStateOf(false) }
        ani.dantotsu.ui.components.SmallCard(containers, Modifier.clickable { expanded = !expanded }, title = stringResource(R.string.description)) {
            Text(
                text, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, lineHeight = 19.sp,
                maxLines = if (expanded) 100 else 5, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.animateContentSize(),
            )
        }
    }

    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
    @Composable
    private fun CompactNames(m: Media, containers: Boolean) {
        val label = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 10.sp)
        val value = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 17.sp)
        @Composable
        fun Name(title: String, name: String) {
            Column(Modifier.fillMaxWidth().combinedClickable(onClick = {}, onLongClick = { copyToClipboard(name) }).padding(vertical = 2.dp)) {
                Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant, style = label)
                Text(name, color = MaterialTheme.colorScheme.onSurface, style = value)
            }
        }
        ani.dantotsu.ui.components.SmallCard(containers, title = stringResource(R.string.names)) {
            if (m.name != null) Name(stringResource(R.string.name_romaji), m.nameRomaji)
            Name(stringResource(R.string.name), m.name ?: m.nameRomaji)
            if (m.manga != null && m.synonyms.isNotEmpty()) {
                Text(stringResource(R.string.synonyms), color = MaterialTheme.colorScheme.onSurfaceVariant, style = label, modifier = Modifier.padding(top = 4.dp))
                androidx.compose.foundation.layout.FlowRow(
                    Modifier.padding(top = 4.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                ) {
                    m.synonyms.forEach { syn ->
                        Text(
                            syn, color = MaterialTheme.colorScheme.onSurface, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp),
                            modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                .border(1.dp, MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(8.dp))
                                .combinedClickable(onClick = {}, onLongClick = { copyToClipboard(syn) })
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }

    /** The sections under the top, most needed first. Each hides exactly when it hid before. */
    @Composable
    private fun CompactSectionsBelow(m: Media, containers: Boolean) {
        val offline = offlineMode
        val context = LocalContext.current
        val sections = remember(mediaRevision.intValue) { InfoSectionPrefs.shown() }
        sections.forEach { section ->
            when (section) {
                InfoSection.SYNOPSIS -> CompactDescription(m, containers)
                InfoSection.NAMES -> CompactNames(m, containers)
                InfoSection.UPCOMING -> UpcomingTiles()
                InfoSection.GENRES -> { Spacer(Modifier.height(8.dp)); GenresSection(m) }
                InfoSection.TAGS -> if (m.tags.isNotEmpty() && !offline) TagsSection(m, context)
                InfoSection.PREQUEL_SEQUEL -> if (!offline) PrequelSequel(m)
                InfoSection.RELATIONS -> if (!offline) RelationsSection(m)
                InfoSection.CHARACTERS -> if (!offline) CharactersSection(m)
                InfoSection.STAFF -> if (!offline) StaffSection(m)
                InfoSection.FOLLOWING -> if (!offline) UsersSection(m)
                InfoSection.TRAILER -> TrailerOnly(m)
                InfoSection.THEMES -> ThemesOnly(m)
                InfoSection.RECOMMENDED -> if (!offline) Recommended(m)
                InfoSection.WATCH_ORDER_NEWS -> if (!offline) WatchOrderAndNews(m)
                InfoSection.REVIEWS -> ReviewsSection(m)
                InfoSection.RANKINGS -> RankingsSection(m)
                InfoSection.EXTERNAL_LINKS -> LinksSection(m)
                InfoSection.PRODUCERS -> ProducersSection(m)
                InfoSection.STACKS -> if (!offline) StacksSection(m)
            }
        }
        // the same list as in UI settings, from where users look at the sections
        Text(
            stringResource(R.string.edit_sections), color = MaterialTheme.colorScheme.primary,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp),
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp).wrapContentWidth(Alignment.CenterHorizontally)
                .clip(RoundedCornerShape(8.dp))
                .clickable {
                    (activity as? androidx.appcompat.app.AppCompatActivity)?.let { act ->
                        ani.dantotsu.settings.UserInterfaceScreen.showInfoSectionsDialog(act) { mediaRevision.intValue++ }
                    }
                }
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }

    @Composable
    private fun MediaAndThemes(m: Media) {
        TrailerOnly(m)
        ThemesOnly(m)
    }

    @Composable
    private fun TrailerOnly(m: Media) {
        val trailer = m.trailer
        if (trailer != null && !offlineMode) TrailerSection(trailer, remember { MediaWebChromeClient() })
    }

    @Composable
    private fun ThemesOnly(m: Media) {
        if (m.anime != null && !offlineMode) ThemesSection(m, nowPlaying.value, remember(m.id) { themeActions(m) })
    }

    @Composable
    private fun GenresSection(m: Media) {
        val context = LocalContext.current
        if (m.genres.isNotEmpty()) {
            val cols = (LocalConfiguration.current.screenWidthDp / 156f).toInt().coerceAtLeast(1)
            Column(Modifier.padding(horizontal = 24.dp)) {
                genres.chunked(cols).forEach { row ->
                    Row {
                        row.forEach { (name, image) ->
                            Box(Modifier.weight(1f)) { GenreCard(name, image, 46.dp) { openGenreSearch(context, type, name) } }
                        }
                        repeat(cols - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
                if (!genresDone.value) ProgressSpinner(Modifier.align(Alignment.CenterHorizontally).padding(MaterialTheme.padding.small).size(24.dp))
            }
        }
    }

    @Composable
    private fun RankingAndLinks(m: Media) {
        RankingsSection(m)
        LinksSection(m)
        ProducersSection(m)
    }

    @Composable
    private fun RankingsSection(m: Media) {
        val offline = offlineMode
        val rankings = m.rankings
        if (!rankings.isNullOrEmpty() && !offline) {
            ChipSection("Rankings", rankings.map { rank ->
                val rawContext = rank.context?.takeIf { it.isNotBlank() } ?: when (rank.type) {
                    "POPULAR" -> "most popular"
                    "RATED" -> "highest rated"
                    else -> ""
                }
                val formatted = rawContext.split(" ").filter { it.isNotBlank() }.joinToString(" ") { it.replaceFirstChar(Char::titlecase) }
                val period = resolveRankingTimePeriod(rank, formatted)
                InfoChip("#${rank.rank} " + if (period.isNotEmpty()) "$formatted $period" else formatted)
            })
        }
    }

    @Composable
    private fun LinksSection(m: Media) {
        val offline = offlineMode
        val links = m.externalLinks
        if (!links.isNullOrEmpty() && !offline) {
            ChipSection(stringResource(R.string.external_links), links.mapNotNull { link ->
                val url = link.url ?: return@mapNotNull null
                InfoChip(link.site, onClick = { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }, onLongClick = { copyToClipboard(url) })
            })
        }
    }

    @Composable
    private fun ProducersSection(m: Media) {
        val producers = m.anime?.producers?.filter { it.id != "null" }
        if (!producers.isNullOrEmpty()) {
            ChipSection(stringResource(R.string.producers), producers.map { p ->
                InfoChip(p.name, onClick = {
                    ContextCompat.startActivity(requireActivity(), Intent(activity, StudioActivity::class.java).putExtra("studio", p as Serializable), null)
                })
            })
        }
    }

    @Composable
    private fun QuelSections(m: Media) {
        PrequelSequel(m)
        WatchOrderAndNews(m)
    }

    @Composable
    private fun PrequelSequel(m: Media) {
        if (m.sequel != null || m.prequel != null) {
            QuelRow(
                m.prequel?.let { p -> Triple(getString(R.string.prequel), p.banner ?: p.cover, { openMedia(p) }) },
                m.sequel?.let { s -> Triple(getString(R.string.sequel), s.banner ?: s.cover, { openMedia(s) }) },
            )
        }
    }

    @Composable
    private fun WatchOrderAndNews(m: Media) {
        run {
            if (m.anime != null) {
                val watchImage = m.banner ?: m.cover
                QuelRow(
                    Triple(getString(R.string.watch_order), watchImage, { showContentSheet("watch_order") { MediaContentBottomSheet.newWatchOrderInstance(m) } }),
                    Triple(getString(R.string.news), resolveNewsImage(m, watchImage), { showContentSheet("news") { MediaContentBottomSheet.newNewsInstance(m) } }),
                )
            } else {
                QuelRow(
                    Triple(getString(R.string.news), m.banner ?: m.cover, { showContentSheet("news") { MediaContentBottomSheet.newNewsInstance(m) } }),
                    null,
                )
            }
        }
    }

    @Composable
    private fun ReviewsSection(m: Media) {
        if (!m.review.isNullOrEmpty()) {
            val backdrop = m.banner ?: m.cover
            VerticalCards(stringResource(R.string.reviews), onMore = {
                startActivity(Intent(requireContext(), ReviewActivity::class.java).putExtra("mediaId", m.id))
            }) {
                m.review!!.take(5).forEach { ReviewCard(it, backdrop) }
            }
        }
    }

    @Composable
    private fun RecyclerSections(m: Media) {
        PeopleAndRelations(m)
        Recommended(m)
    }

    @Composable
    private fun PeopleAndRelations(m: Media) {
        RelationsSection(m)
        CharactersSection(m)
        StaffSection(m)
    }

    @Composable
    private fun RelationsSection(m: Media) {
        if (!m.relations.isNullOrEmpty()) TitledRecycler(stringResource(R.string.relations), m.relations) { MediaAdaptor(0, m.relations!!, requireActivity()) }
    }

    @Composable
    private fun CharactersSection(m: Media) {
        if (!m.characters.isNullOrEmpty()) TitledRecycler(stringResource(R.string.characters), m.characters) { CharacterAdapter(m.characters!!) }
    }

    @Composable
    private fun StaffSection(m: Media) {
        if (!m.staff.isNullOrEmpty()) TitledRecycler(stringResource(R.string.staff), m.staff) {
            // Comick and MangaBaka staff have no AniList page to open.
            AuthorAdapter(m.staff!!, clickEnabled = m.origin == null || m.origin == "mal")
        }
    }

    @Composable
    private fun Recommended(m: Media) {
        if (!m.recommendations.isNullOrEmpty()) TitledRecycler(stringResource(R.string.recommended), m.recommendations) { MediaAdaptor(0, m.recommendations!!, requireActivity()) }
    }

    private fun showContentSheet(tag: String, create: () -> androidx.fragment.app.DialogFragment) {
        if (!isAdded || context == null) return
        if (childFragmentManager.findFragmentByTag(tag) == null) create().show(childFragmentManager, tag)
    }

    @Composable
    private fun TagsSection(m: Media, context: Context) {
        val hide = remember { PrefManager.getVal<Boolean>(PrefName.HideSpoilerTags) }
        val spoilerState = remember(m.id) { SpoilerTagState() }
        val canHide = hide && m.tagsIsSpoiler.any { it }
        ChipSection(
            stringResource(R.string.tags), m.tags.indices.map { tagChip(m, it, hide, spoilerState, context) },
            titleIcon = if (canHide) R.drawable.format_spoiler_24 else null,
            onTitleClick = if (canHide) { { spoilerState.toggleAll(context) } } else null,
        )
    }

    private class SpoilerTagState {
        val revealed = mutableStateMapOf<Int, Boolean>()
        var all by mutableStateOf(false)

        fun toggleAll(context: Context) {
            all = !all
            revealed.clear()
            Toast.makeText(context, if (all) R.string.show_spoilers else R.string.hide_spoilers, Toast.LENGTH_SHORT).show()
        }
    }

    private fun tagChip(m: Media, i: Int, hide: Boolean, state: SpoilerTagState, context: Context): InfoChip {
        val spoiler = m.tagsIsSpoiler.getOrNull(i) == true
        val shown = !hide || !spoiler || state.revealed[i] == true || state.all
        return InfoChip(
            text = if (shown) m.tags[i] else getString(R.string.spoiler_tag_placeholder),
            icon = if (shown) null else R.drawable.format_spoiler_24,
            alpha = if (shown) 1f else 0.75f,
            onClick = { if (!shown) state.revealed[i] = true else launchTagSearchIntent(context, m.tags[i], m.isAdult) },
            onLongClick = {
                if (spoiler && shown && hide) { state.revealed[i] = false; state.all = false } else copyToClipboard(m.tags[i])
            },
        )
    }
}
