package ani.dantotsu.media

import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.connections.comick.Comick
import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.connections.extensions.ExtensionLibraryStore
import ani.dantotsu.connections.extensions.LibraryEntry
import ani.dantotsu.media.manga.ExtensionMetaCache
import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.core.text.bold
import androidx.core.text.color
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updateMargins
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.adapter.FragmentStateAdapter
import ani.dantotsu.App
import ani.dantotsu.GesturesListener
import ani.dantotsu.MainActivity
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.ZoomOutPageTransformer
import ani.dantotsu.blurImage
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.copyToClipboard
import ani.dantotsu.getThemeColor
import ani.dantotsu.initActivity
import ani.dantotsu.loadImage
import ani.dantotsu.loadMediaCover
import ani.dantotsu.media.anime.AnimeWatchFragment
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.media.anime.MpvPlayerActivity
import ani.dantotsu.media.anime.getEpisode
import ani.dantotsu.media.anime.mpv.DantotsuPlayerView
import ani.dantotsu.media.anime.mpv.PlaybackState
import ani.dantotsu.media.anime.mpv.PlayerRemoteKeys
import ani.dantotsu.media.anime.player.DantotsuPlayerManager
import ani.dantotsu.media.anime.player.PlayerDiscordManager
import ani.dantotsu.media.anime.player.PlayerSubtitleManager
import ani.dantotsu.others.Xubtitle
import ani.dantotsu.settings.PlayerSettingsActivity
import ani.dantotsu.media.comments.CommentsFragment
import ani.dantotsu.snackString
import ani.dantotsu.parsers.StreamTypeDetector
import ani.dantotsu.parsers.Video
import ani.dantotsu.parsers.VideoExtractor
import ani.dantotsu.torrent.TorrentRelayLink
import ani.dantotsu.ui.tv.isFromRemote
import okhttp3.OkHttpClient
import ani.dantotsu.notifications.comment.MediaNameFetch
import ani.dantotsu.media.manga.MangaReadFragment
import ani.dantotsu.media.novel.NovelReadFragment
import ani.dantotsu.navBarHeight
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.toPx
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.lifecycle.LiveData
import androidx.lifecycle.LifecycleOwner
import ani.dantotsu.others.AndroidBug5497Workaround
import ani.dantotsu.others.ImageViewDialog
import ani.dantotsu.others.getSerialized
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.util.LauncherWrapper
import com.flaviofaria.kenburnsview.RandomTransitionGenerator
import com.google.android.material.appbar.AppBarLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import ani.dantotsu.ui.components.BottomNavBar
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds


class MediaDetailsActivity : AppCompatActivity(), AppBarLayout.OnOffsetChangedListener {
    private var isFavSyncRunning = false
    lateinit var launcher: LauncherWrapper
    lateinit var binding: MediaDetailsViews

    /** False while the activity is bailing out of [onCreate] without any media. */
    val bindingReady get() = ::binding.isInitialized
    val safeBinding get() = if (::binding.isInitialized) binding else null
    private val scope = lifecycleScope
    private val model: MediaDetailsViewModel by viewModels()
    var selected = 0
    lateinit var navBar: BottomNavBar
    var anime = true
    private var adult = false
    lateinit var media: Media
    private var compactPlayerActive = false
    val isCompactPlayerActive: Boolean get() = compactPlayerActive
    private var compactPlayerManager: DantotsuPlayerManager? = null
    private var compactSubtitleManager: PlayerSubtitleManager? = null
    private var compactDiscordManager: PlayerDiscordManager? = null
    private val compactOkHttpClient by lazy { OkHttpClient() }
    private var compactCurrentEpisodeKey: String? = null
    private var compactCurrentEpisode: Episode? = null
    private var compactSubtitlesVisible = true
    private var compactEpisodeObserverRegistered = false
    private var compactObserverJob: Job? = null
    private var compactLastPlayingState = false
    private val compactRpcSyncHandler = Handler(Looper.getMainLooper())
    private var hasPendingCompactRpcSync = false
    private var compactPendingRpcPlaying = false
    private var lastCompactRpcSentWallMs = 0L
    private var lastCompactRpcPosMs = 0L
    private val compactRpcSyncRunnable = Runnable {
        hasPendingCompactRpcSync = false
        syncCompactDiscordPresenceNow(compactPendingRpcPlaying)
    }
    private val compactSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (!compactPlayerActive || !::binding.isInitialized) return@registerForActivityResult
        val playerView = binding.compactPlayerView ?: return@registerForActivityResult
        playerView.useController = true
        val subsEnabled = PrefManager.getVal<Boolean>(PrefName.Subtitles)
        compactSubtitlesVisible = subsEnabled
        compactPlayerManager?.mpvView?.applyRuntimePreferences()
        compactSubtitleManager?.setupSubFormatting()
        playerView.customSubtitleView.let { customSub ->
            compactSubtitleManager?.applySubtitleStyles(customSub)
        }
        if (compactPlayerManager?.isInitialized == true) {
            compactPlayerManager?.play()
        }
        playerView.showController()
    }
    private var trailerBannerHelper: TrailerBannerHelper? = null
    private val interfaceHandler = Handler(Looper.getMainLooper())
    private val interfaceRunnable = Runnable { fadeTrailerOverlayInterface() }
    private var isUserLeaveHint = false
    private var isTrailerInterfaceHidden = false
    private val compactBackCallback = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            stopCompactPlayback()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::media.isInitialized && media.name != "No media found") {
            outState.putInt("saved_media_id", media.id)
            mediaCache.put(media.id, media)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialMedia = resolveInitialMedia(savedInstanceState)
        if (initialMedia == null) {
            snackString("No media found")
            finish()
            return
        }
        this.media = initialMedia
        intent.putExtra("media", media as java.io.Serializable)
        intent.putExtra("mediaId", media.id)
        launcher = LauncherWrapper(this, ActivityResultContracts.OpenDocumentTree())

        mediaSingleton = null
        ThemeManager(this).applyTheme(MediaSingleton.bitmap)
        initActivity(this)
        MediaSingleton.bitmap = null

        setupWindowAndViews()

        val bannerAnimations: Boolean = PrefManager.getVal(PrefName.BannerAnimations)
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        val isDownload = intent.getBooleanExtra("download", false)
        media.selected = model.loadSelected(media, isDownload)

        setupMediaHeader(bannerAnimations)
        setupAddToListButton(rescueMode)
        setupMediaObservers(rescueMode, bannerAnimations, isDownload)
        setupViewPagerAndTabs(rescueMode, isDownload)
        setupRefreshObserver()
    }

    private fun resolveInitialMedia(savedInstanceState: Bundle?): Media? {
        val savedId = savedInstanceState?.getInt("saved_media_id", -1)?.takeIf { it != -1 }
        var resolvedMedia: Media = intent.getSerialized("media")
            ?: savedId?.let { mediaCache.get(it) }
            ?: savedInstanceState?.getSerialized("saved_media")
            ?: mediaSingleton
            ?: emptyMedia()
        val id = intent.getIntExtra("mediaId", -1).takeIf { it != -1 }
            ?: savedId
            ?: -1
        if (id != -1 && resolvedMedia.name == "No media found") {
            resolvedMedia = fetchRescueMedia(id)
        }
        return if (resolvedMedia.name == "No media found") null else resolvedMedia
    }

    private fun fetchRescueMedia(id: Int): Media {
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        return runBlocking(Dispatchers.IO) {
            if (rescueMode) {
                val animeNode = MAL.query.getAnimeDetails(id)
                if (animeNode != null) {
                    Media(animeNode, true)
                } else {
                    val mangaNode = MAL.query.getMangaDetails(id)
                    if (mangaNode != null) Media(mangaNode, false) else emptyMedia()
                }
            } else {
                Anilist.query.getMedia(id, false) ?: emptyMedia()
            }
        }
    }

    private fun setupWindowAndViews() {
        binding = MediaDetailsViews(this)
        setContentView(binding.root)
        screenWidth = resources.displayMetrics.widthPixels.toFloat()
        navBar = binding.mediaBottomBar
        onBackPressedDispatcher.addCallback(this, compactBackCallback)

        supportFragmentManager.addOnBackStackChangedListener {
            syncExtensionPrefsUi()
        }

        if (binding.bigScreen) {
            binding.mediaViewPagerContainer.setPadding(0, 0, 0, navBarHeight)
        } else {
            binding.mediaBottomBarContainer?.setPadding(0, 0, 0, navBarHeight)
        }

        AndroidBug5497Workaround.assistActivity(this) { keyboardVisible ->
            navBar.visibility = if (keyboardVisible) View.GONE else View.VISIBLE
        }
        binding.mediaBanner.updateLayoutParams { height += statusBarHeight }
        binding.mediaBannerNoKen.updateLayoutParams { height += statusBarHeight }
        binding.mediaTrailerWebView.updateLayoutParams { height += statusBarHeight }
        binding.mediaClose.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin += statusBarHeight }
        binding.mediaHome.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin += statusBarHeight }
        binding.incognito.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin += statusBarHeight }
        binding.compactPlayerClose?.setOnClickListener {
            stopCompactPlayback()
        }
        binding.mediaCollapsing.minimumHeight = statusBarHeight

        binding.mediaTitle.isSelected = true
        mMaxScrollSize = binding.mediaAppBar.totalScrollRange
        binding.mediaAppBar.addOnOffsetChangedListener(this)

        binding.mediaHome.setOnClickListener {
            val homeIntent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("goToHome", true)
            }
            startActivity(homeIntent)
            finish()
        }

        binding.mediaClose.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }
    }

    private fun setupMediaHeader(bannerAnimations: Boolean) {
        if (bannerAnimations) {
            val adi = AccelerateDecelerateInterpolator()
            val animSpeed: Float = PrefManager.getVal(PrefName.AnimationSpeed)
            val generator = RandomTransitionGenerator(
                (10000 + 15000 * animSpeed).toLong(),
                adi
            )
            binding.mediaBanner.setTransitionGenerator(generator)
        }
        val banner = if (bannerAnimations) binding.mediaBanner else binding.mediaBannerNoKen

        binding.mediaCoverImage.loadMediaCover(media)
        binding.mediaCoverImage.setOnLongClickListener {
            val coverTitle = getString(R.string.cover, media.userPreferredName)
            ImageViewDialog.newInstance(this, coverTitle, media.cover)
        }

        blurImage(banner, media.banner ?: media.cover)
        maybeStartTrailerBanner(bannerAnimations)
        val gestureDetector = GestureDetector(this, object : GesturesListener() {
            override fun onDoubleClick(event: MotionEvent) {
                if (!(PrefManager.getVal(PrefName.BannerAnimations) as Boolean)) {
                    snackString(getString(R.string.enable_banner_animations))
                } else {
                    binding.mediaBanner.restart()
                    binding.mediaBanner.performClick()
                }
            }

            override fun onLongClick(event: MotionEvent) {
                val bannerTitle = getString(R.string.banner, media.userPreferredName)
                ImageViewDialog.newInstance(
                    this@MediaDetailsActivity,
                    bannerTitle,
                    media.banner ?: media.cover
                )
                banner.performClick()
            }
        })
        banner.setOnTouchListener { _, motionEvent -> gestureDetector.onTouchEvent(motionEvent); true }

        if (PrefManager.getVal(PrefName.Incognito)) {
            val mediaTitle = "    ${media.userPreferredName}"
            binding.mediaTitle.text = mediaTitle
            binding.incognito.visibility = View.VISIBLE
        } else {
            binding.mediaTitle.text = media.userPreferredName
        }
        binding.mediaTitle.setOnLongClickListener {
            copyToClipboard(media.userPreferredName)
            true
        }
        binding.mediaTitleCollapse.text = media.userPreferredName
        binding.mediaTitleCollapse.setOnLongClickListener {
            copyToClipboard(media.userPreferredName)
            true
        }
        MediaNameFetch.cacheMedia(
            media.id,
            media.userPreferredName,
            media.cover ?: "",
            "#222222"
        )
        updateExtensionHeaderStatus()
    }

    private fun updateNotifyButtonShape(hasFav: Boolean) {
        if (!ani.dantotsu.ui.theme.Expressive.enabled) return
        val d = resources.displayMetrics.density
        val fill = getThemeColor(com.google.android.material.R.attr.colorSurfaceContainerHigh)
        val outer = 20f * d
        val inner = if (hasFav) 6f * d else outer
        binding.mediaNotify.background = ani.dantotsu.ui.components.GroupSegmentDrawable(
            base = fill,
            outer = outer,
            inner = inner,
            first = !hasFav,
            last = true,
        )
        binding.mediaNotify.layoutParams = binding.mediaNotify.layoutParams?.apply {
            width = ((if (hasFav) 56 else 72) * d).toInt()
        }
        binding.mediaNotify.requestLayout()
    }

    private fun createFavButton(targetMedia: Media, rescueMode: Boolean): PopImageButton? {
        return if (Anilist.userid != null && !rescueMode && MediaServiceType.anilistFeatures()) {
            binding.mediaFav.visibility = View.VISIBLE
            updateNotifyButtonShape(hasFav = true)
            if (targetMedia.isFav) {
                binding.mediaFav.setImageDrawable(
                    AppCompatResources.getDrawable(this, R.drawable.ic_round_favorite_24)
                )
                // Expressive: a favourite already on lights its segment of the button group.
                (binding.mediaFav.background as? ani.dantotsu.ui.components.GroupSegmentDrawable)?.setOn(
                    true, androidx.core.graphics.ColorUtils.setAlphaComponent(ContextCompat.getColor(this, R.color.violet_400), 0x55)
                )
            }
            PopImageButton(
                scope,
                binding.mediaFav,
                R.drawable.ic_round_favorite_24,
                R.drawable.ic_round_favorite_border_24,
                R.color.bg_opp,
                R.color.violet_400,
                targetMedia.isFav
            ) {
                targetMedia.isFav = it
                Anilist.mutation.toggleFav(targetMedia.anime != null, targetMedia.id)
                Refresh.all()
            }
        } else {
            binding.mediaFav.visibility = View.GONE
            updateNotifyButtonShape(hasFav = false)
            null
        }
    }

    private fun syncMediaFavStateIfNeeded(favButton: PopImageButton?, rescueMode: Boolean) {
        if (rescueMode || !MediaServiceType.anilistFeatures() || Anilist.userid == null || favButton == null || media.isFav || isFavSyncRunning) return
        isFavSyncRunning = true
        scope.launch {
            try {
                val isUserFav = model.isUserFavourite(media)
                if (isUserFav) {
                    media.isFav = true
                    if (!favButton.clicked) favButton.clicked()
                }
            } finally {
                isFavSyncRunning = false
            }
        }
    }

    @SuppressLint("ResourceType")
    private fun updateMediaTotalText() {
        val extEntry = if (media.origin == MediaServiceType.EXTENSIONS.id) {
            ExtensionLibraryStore.findByMediaId(media.id)
        } else null
        if (extEntry != null) {
            updateExtensionMediaTotalText(extEntry)
            return
        }
        val text = SpannableStringBuilder().apply {
            val white = this@MediaDetailsActivity.getThemeColor(com.google.android.material.R.attr.colorOnBackground)
            if (media.userStatus != null) {
                append(if (media.anime != null) getString(R.string.watched_num) else getString(R.string.read_num))
                val colorSecondary = getThemeColor(com.google.android.material.R.attr.colorSecondary)
                bold { color(colorSecondary) { append("${media.userProgress}") } }
                append(
                    if (media.anime != null) getString(R.string.episodes_out_of) else getString(
                        R.string.chapters_out_of
                    )
                )
            } else {
                append(
                    if (media.anime != null) getString(R.string.episodes_total_of) else getString(
                        R.string.chapters_total_of
                    )
                )
            }
            if (media.anime != null) {
                appendAnimeTotalText(white)
            } else {
                bold { color(white) { append("${cardTotalChapters(media) ?: "??"}") } }
            }
        }
        binding.mediaTotal.text = text
    }

    private fun SpannableStringBuilder.appendAnimeTotalText(white: Int) {
        if (media.anime?.nextAiringEpisode != null) {
            bold { color(white) { append("${media.anime!!.nextAiringEpisode}") } }
            append(" / ")
        }
        bold { color(white) { append("${media.anime?.totalEpisodes ?: "??"}") } }
    }

    @SuppressLint("ResourceType")
    private fun updateExtensionMediaTotalText(extEntry: LibraryEntry) {
        val readCount = extEntry.chapters.count { it.read }
        val totalCount = extEntry.chapters.size.takeIf { it > 0 }
            ?: if (media.anime != null) media.anime?.totalEpisodes else media.manga?.totalChapters
        val text = SpannableStringBuilder().apply {
            val white = this@MediaDetailsActivity.getThemeColor(com.google.android.material.R.attr.colorOnBackground)
            val colorSecondary = getThemeColor(com.google.android.material.R.attr.colorSecondary)
            append(if (media.anime != null) getString(R.string.watched_num) else getString(R.string.read_num))
            bold { color(colorSecondary) { append("$readCount") } }
            append(if (media.anime != null) getString(R.string.episodes_out_of) else getString(R.string.chapters_out_of))
            bold { color(white) { append("${totalCount ?: "??"}") } }
        }
        binding.mediaTotal.text = text
    }

    private fun updateExtensionHeaderStatus() {
        if (media.origin != MediaServiceType.EXTENSIONS.id) {
            binding.mediaStatus.text = media.status ?: ""
            return
        }
        val entry = ExtensionLibraryStore.findByMediaId(media.id)
        val extMeta = ExtensionMetaCache.getForMedia(media.id)
        val animeMeta = ExtensionMetaCache.getAnimeForMedia(media.id)
        val statusText = when {
            extMeta != null -> ani.dantotsu.media.manga.formatMangaStatus(this, extMeta.sManga.status)
            animeMeta != null -> ani.dantotsu.media.manga.formatAnimeStatus(this, animeMeta.sAnime.status)
            entry != null && !entry.isAnime -> ani.dantotsu.media.manga.formatMangaStatus(this, entry.status)
            entry != null && entry.isAnime -> ani.dantotsu.media.manga.formatAnimeStatus(this, entry.status)
            else -> media.status ?: ""
        }
        binding.mediaStatus.text = statusText
    }

    private fun updateMediaProgressUi(rescueMode: Boolean) {
        if (media.origin == MediaServiceType.EXTENSIONS.id) {
            val inLibrary = ExtensionLibraryStore.findByMediaId(media.id)?.favorite == true
            binding.mediaTotal.visibility = View.VISIBLE
            binding.mediaAddToList.setText(if (inLibrary) R.string.ext_in_library else R.string.ext_add_to_library)
            updateExtensionHeaderStatus()
            updateMediaTotalText()
            updateBigScreenHeader()
            return
        }
        val statuses: Array<String> = resources.getStringArray(R.array.status)
        val statusStrings = if (media.manga == null) {
            resources.getStringArray(R.array.status_anime)
        } else {
            resources.getStringArray(R.array.status_manga)
        }
        val userStatus = if (media.userStatus != null) {
            statusStrings[statuses.indexOf(media.userStatus).coerceAtLeast(0)]
        } else {
            statusStrings[0]
        }

        if (media.userStatus != null) {
            binding.mediaTotal.visibility = View.VISIBLE
            binding.mediaAddToList.text = userStatus
        } else {
            binding.mediaAddToList.setText(R.string.add_list)
        }
        updateMediaTotalText()
        updateBigScreenHeader()
    }

    /** What to sign in to before the list editor opens (the service whose list it edits), or null. */
    private fun listSignInMessage(rescueMode: Boolean): String? = when {
        rescueMode || MediaServiceType.current() == MediaServiceType.MAL -> "Please login to MAL".takeIf { MAL.token == null }
        // MangaBaka has no anime; those are edited the AniList way.
        MediaServiceType.current() == MediaServiceType.MANGABAKA && media.anime == null ->
            "Please login to MangaBaka".takeIf { MangaBaka.token == null }
        MediaServiceType.current() == MediaServiceType.COMICK -> "Please login to Comick".takeIf { Comick.token == null }
        else -> getString(R.string.please_login_anilist).takeIf { Anilist.userid == null }
    }

    private fun setupAddToListButton(rescueMode: Boolean) {
        updateMediaProgressUi(rescueMode)
        if (media.origin == MediaServiceType.EXTENSIONS.id) {
            scope.launch {
                ExtensionLibraryStore.state.collectLatest {
                    if (::media.isInitialized && ::binding.isInitialized) {
                        updateMediaProgressUi(rescueMode)
                    }
                }
            }
            binding.mediaAddToList.setOnClickListener {
                ani.dantotsu.extensions.ui.ExtensionLibraryEditorSheet.show(supportFragmentManager, media)
            }
            binding.mediaAddToList.setOnLongClickListener {
                scope.launch { toggleExtensionLibraryEntry(rescueMode) }
                true
            }
            return
        }
        binding.mediaAddToList.setOnClickListener {
            val signIn = listSignInMessage(rescueMode)
            if (signIn != null) snackString(signIn)
            else if (supportFragmentManager.findFragmentByTag("dialog") == null) {
                MediaListDialogFragment().show(supportFragmentManager, "dialog")
            }
        }
        binding.mediaAddToList.setOnLongClickListener {
            PrefManager.setCustomVal("${media.id}_progressDialog", true)
            snackString(getString(R.string.auto_update_reset))
            true
        }
    }

    private suspend fun toggleExtensionLibraryEntry(rescueMode: Boolean) {
        val existing = ExtensionLibraryStore.findByMediaId(media.id)
        if (existing?.favorite == true) {
            ExtensionLibraryStore.removeFromLibrary(setOf(existing.id))
            snackString(getString(R.string.ext_removed_from_library, media.userPreferredName))
        } else {
            val extMeta = ExtensionMetaCache.getForMedia(media.id)
            val animeMeta = ExtensionMetaCache.getAnimeForMedia(media.id)
            val toAdd = existing ?: extMeta?.let {
                ExtensionLibraryStore.fromSManga(it.sourceId, it.sourceName, "", it.sManga)
            } ?: animeMeta?.let {
                ExtensionLibraryStore.fromSAnime(it.sourceId, it.sourceName, "", it.sAnime)
            }
            if (toAdd != null) {
                ExtensionLibraryStore.addOrUpdateEntry(toAdd, markFavorite = true)
                snackString(getString(R.string.ext_added_to_library, media.userPreferredName))
            } else {
                snackString(getString(R.string.ext_library_open_after_load))
            }
        }
        updateMediaProgressUi(rescueMode)
    }

    private fun setupMediaObservers(rescueMode: Boolean, bannerAnimations: Boolean, isDownload: Boolean) {
        model.getMedia().observe(this) { updatedMedia ->
            if (updatedMedia != null) {
                val oldId = media.id
                media = updatedMedia

                if (media.format?.startsWith("LOCAL") == true) {
                    binding.mediaMapping?.visibility = View.VISIBLE
                    binding.mediaMapping?.setOnClickListener {
                        val isAnime = media.anime != null
                        val isNovel = media.format == "LOCAL_NOVEL"
                        val folderName = media.folderName ?: media.name ?: media.nameRomaji
                        val dialog = LocalMappingSearchDialog.newInstance(
                            folderName = folderName,
                            isAnime = isAnime,
                            isNovel = isNovel
                        ) { _ ->
                            val updated = media.copy(id = 0)
                            model.loading = false
                            model.loadMedia(updated)
                        }
                        dialog.show(supportFragmentManager, "localMapping")
                    }
                }

                scope.launch {
                    val favIcon = createFavButton(updatedMedia, rescueMode)
                    syncMediaFavStateIfNeeded(favIcon, rescueMode)
                    if (media.isFav != favIcon?.clicked) favIcon?.clicked()
                }

                val resolvedShareLink = if (media.origin == MediaServiceType.EXTENSIONS.id) {
                    ExtensionLibraryStore.findByMediaId(media.id)?.url?.takeIf { it.startsWith("http") }
                        ?: media.shareLink
                } else {
                    media.shareLink
                }
                binding.mediaNotify.setOnClickListener {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, resolvedShareLink)
                    }
                    startActivity(Intent.createChooser(shareIntent, media.userPreferredName))
                }
                binding.mediaNotify.setOnLongClickListener {
                    openLinkInBrowser(resolvedShareLink)
                    true
                }
                binding.mediaCover.setOnClickListener {
                    openLinkInBrowser(resolvedShareLink)
                }

                if (oldId == 0 && media.id != 0) {
                    if (media.format?.startsWith("LOCAL") == true) {
                        binding.mediaCoverImage.loadMediaCover(media)
                        val bannerView = if (bannerAnimations) binding.mediaBanner else binding.mediaBannerNoKen
                        blurImage(bannerView, media.banner ?: media.cover)
                    }
                }
                updateMediaProgressUi(rescueMode)
                maybeStartTrailerBanner(bannerAnimations)
                if (!compactPlayerActive && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                    (application as? ani.dantotsu.App)?.updateDiscordPresence(this)
                }
            }
        }
        model.getMangaChapters().observe(this) { chapters ->
            if (chapters != null && ::media.isInitialized) {
                updateMediaTotalText()
            }
        }
    }

    private fun maybeStartTrailerBanner(bannerAnimations: Boolean) {
        if (!::binding.isInitialized || compactPlayerActive) return
        if (selected != 0) {
            trailerBannerHelper?.hideAndFallback()
            return
        }
        val enabled = PrefManager.getVal<Boolean>(PrefName.TrailerBanner) &&
            !PrefManager.getVal<Boolean>(PrefName.OfflineMode) &&
            ani.dantotsu.isOnline(this)
        val trailerId = media.trailer
        if (!enabled || trailerId.isNullOrBlank()) {
            trailerBannerHelper?.hideAndFallback()
            return
        }
        val helper = trailerBannerHelper ?: TrailerBannerHelper(
            webView = binding.mediaTrailerWebView,
            controlsContainer = binding.mediaTrailerControls,
            playPauseButton = binding.mediaTrailerPlayPause,
            muteButton = binding.mediaTrailerMute,
            onFallbackToImageBanner = {
                if (!compactPlayerActive && ::binding.isInitialized) {
                    binding.mediaBanner.isVisible = bannerAnimations
                    binding.mediaBannerNoKen.isVisible = !bannerAnimations
                    if (bannerAnimations) binding.mediaBanner.resume()
                    showTrailerOverlayInterface()
                }
            },
            onTrailerReadyUi = {
                if (::binding.isInitialized && !compactPlayerActive) {
                    if (bannerAnimations) binding.mediaBanner.pause()
                    binding.mediaBanner.isVisible = false
                    binding.mediaBannerNoKen.isVisible = false
                    setInterfaceTimeout()
                }
            }
        ).also { trailerBannerHelper = it }
        helper.loadTrailer(trailerId)
    }

    private fun setupViewPagerAndTabs(rescueMode: Boolean, isDownload: Boolean) {
        val viewPager = binding.mediaViewPager
        viewPager.offscreenPageLimit = 2
        viewPager.isUserInputEnabled = false
        viewPager.setPageTransformer(ZoomOutPageTransformer())

        adult = media.isAdult
        setupViewPagerAdapter(viewPager)

        val commentsEnabled = commentsAvailable()
        val hasDeeplinkChapter = !intent.getStringExtra("deeplinkChapterUrl").isNullOrBlank()
        selected = when {
            hasDeeplinkChapter -> 1
            !commentsEnabled && media.selected!!.window == 2 -> 1
            else -> media.selected!!.window
        }
        binding.mediaTitle.translationX = -screenWidth

        setupBottomNavTabs(commentsEnabled, rescueMode, isDownload)
        setupBigScreenFocus()
    }

    /** The big-screen header's facts line and its Watch/Read button. */
    private fun updateBigScreenHeader() {
        val big = binding.big ?: return
        big.facts.text = listOfNotNull(
            media.format?.replace('_', ' '),
            media.startDate?.year?.toString(),
            media.meanScore?.let { "★ ${it / 10.0}" },
            media.genres.take(3).joinToString(", ").ifEmpty { null }
        ).joinToString("  ·  ")
        val progress = media.userProgress ?: 0
        big.watchButton.text = when {
            media.anime != null && progress > 0 -> getString(R.string.spotlight_resume, progress + 1)
            media.anime != null -> getString(R.string.watch)
            else -> getString(R.string.read)
        }
        big.watchButton.setOnClickListener {
            navBar.selectTabAt(1)
            binding.mediaViewPager.post { binding.mediaViewPager.requestFocus() }
        }
    }

    /**
     * With a remote the header slides away while focus is on the tabs or a page, and comes back when
     * focus returns to its buttons, so the page in use always has the screen.
     */
    private fun setupBigScreenFocus() {
        val big = binding.big ?: return
        binding.root.viewTreeObserver.addOnGlobalFocusChangeListener { _, focused ->
            if (focused == null || compactPlayerActive) return@addOnGlobalFocusChangeListener
            when {
                focused.isInside(binding.mediaCollapsing) -> binding.mediaAppBar.setExpanded(true, true)
                focused.isInside(binding.mediaBottomBarContainer) ||
                    focused.isInside(binding.mediaViewPagerContainer) -> binding.mediaAppBar.setExpanded(false, true)
            }
        }
        big.watchButton.post { big.watchButton.requestFocus() }
    }

    private fun View.isInside(parent: View): Boolean {
        var view: View? = this
        while (view != null) {
            if (view === parent) return true
            view = view.parent as? View
        }
        return false
    }

    private fun setupViewPagerAdapter(viewPager: androidx.viewpager2.widget.ViewPager2) {
        if (media.anime != null) {
            viewPager.adapter = ViewPagerAdapter(
                supportFragmentManager,
                lifecycle,
                SupportedMedia.ANIME,
                media,
                intent.getIntExtra("commentId", -1)
            )
        } else if (media.manga != null) {
            val supportedMedia = if (media.format == "NOVEL" || media.format == "LOCAL_NOVEL" || media.format == "LIGHT_NOVEL") {
                SupportedMedia.NOVEL
            } else {
                SupportedMedia.MANGA
            }
            viewPager.adapter = ViewPagerAdapter(
                supportFragmentManager,
                lifecycle,
                supportedMedia,
                media,
                intent.getIntExtra("commentId", -1)
            )
            anime = false
        }
    }

    private fun setupBottomNavTabs(commentsEnabled: Boolean, rescueMode: Boolean, isDownload: Boolean) {
        val viewPager = binding.mediaViewPager
        val infoTab = navBar.createTab(R.drawable.ic_round_info_24, R.string.info, R.id.info)
        val watchTab = if (anime) {
            navBar.createTab(R.drawable.ic_round_movie_filter_24, R.string.watch, R.id.watch)
        } else if (media.format == "NOVEL" || media.format == "LOCAL_NOVEL" || media.format == "LIGHT_NOVEL") {
            navBar.createTab(R.drawable.ic_round_book_24, R.string.read, R.id.read)
        } else {
            navBar.createTab(R.drawable.ic_round_import_contacts_24, R.string.read, R.id.read)
        }
        val commentTab = navBar.createTab(R.drawable.ic_round_comment_24, R.string.comments, R.id.comment)
        navBar.addTab(infoTab)
        navBar.addTab(watchTab)
        if (commentsEnabled) {
            navBar.addTab(commentTab)
        }
        if (model.continueMedia == null && media.cameFromContinue) {
            model.continueMedia = PrefManager.getVal(PrefName.ContinueMedia)
            selected = 1
        }
        if (intent.getStringExtra("FRAGMENT_TO_LOAD") != null && commentsEnabled) {
            selected = 2
        }
        if (viewPager.currentItem != selected) {
            viewPager.post { viewPager.setCurrentItem(selected, false) }
        }
        binding.commentInputLayout.isVisible = selected == 2

        if (selected == 2 && !commentsEnabled) {
            selected = 1
        }
        navBar.selectTabAt(selected)
        navBar.setOnTabSelectListener(object : BottomNavBar.OnTabSelectListener {
            override fun onTabSelected(
                lastIndex: Int,
                lastTab: BottomNavBar.Tab?,
                newIndex: Int,
                newTab: BottomNavBar.Tab
            ) {
                selected = newIndex
                binding.commentInputLayout.isVisible = selected == 2
                viewPager.setCurrentItem(selected, true)
                val sel = model.loadSelected(media, isDownload)
                sel.window = selected
                model.saveSelected(media.id, sel)
                if (selected == 0) {
                    maybeStartTrailerBanner(PrefManager.getVal(PrefName.BannerAnimations))
                } else {
                    trailerBannerHelper?.hideAndFallback()
                    showTrailerOverlayInterface()
                }
            }
        })
    }

    private fun setupRefreshObserver() {
        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(true) }
        live.observe(this) {
            if (it) {
                scope.launch(Dispatchers.IO) {
                    model.loadMedia(media)
                    live.postValue(false)
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!::navBar.isInitialized || binding.bigScreen) return
        val rightMargin = if (resources.configuration.orientation ==
            Configuration.ORIENTATION_LANDSCAPE
        ) navBarHeight else 0
        val bottomMargin = if (resources.configuration.orientation ==
            Configuration.ORIENTATION_LANDSCAPE
        ) 0 else navBarHeight
        val params: ViewGroup.MarginLayoutParams =
            navBar.layoutParams as ViewGroup.MarginLayoutParams
        params.updateMargins(right = rightMargin, bottom = bottomMargin)
    }

    override fun onResume() {
        super.onResume()
        isUserLeaveHint = false
        if (!::binding.isInitialized) return
        syncExtensionPrefsUi()
        if (this::media.isInitialized) updateMediaTotalText()
        if (compactPlayerActive) {
            val mpv = compactPlayerManager?.mpvView
            val isPlaying = mpv?.let {
                it.isPlaying.value || it.playbackState.value == PlaybackState.PLAYING
            } ?: false
            scheduleCompactDiscordPresenceSync(isPlaying, delayMs = 0L)
        } else {
            showTrailerOverlayInterface()
            setInterfaceTimeout()
        }
        binding.root.requestLayout()
    }

    override fun onPause() {
        super.onPause()
        trailerBannerHelper?.pause()
        if (compactPlayerActive) {
            saveCompactPosition()
            scheduleCompactDiscordPresenceSync(false, delayMs = 0L)
            compactPlayerManager?.pause()
        } else {
            showTrailerOverlayInterface()
        }
    }

    /** A remote's playback buttons drive the compact player wherever focus is on the page. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (compactPlayerActive && PlayerRemoteKeys.isTransportKey(event.keyCode) && event.isFromRemote(this) &&
            binding.compactPlayerView?.dispatchKeyEvent(event) == true
        ) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        isUserLeaveHint = true
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        if (!isUserLeaveHint && ::binding.isInitialized && isTrailerAutoHideEligible()) {
            showTrailerOverlayInterface()
            setInterfaceTimeout()
        }
    }

    private fun isTrailerAutoHideEligible(): Boolean {
        return ::binding.isInitialized &&
            !compactPlayerActive &&
            selected == 0 &&
            !isCollapsed &&
            binding.mediaTrailerWebView.isVisible
    }

    private fun showTrailerOverlayInterface() {
        if (!::binding.isInitialized) return
        interfaceHandler.removeCallbacks(interfaceRunnable)
        isTrailerInterfaceHidden = false
        if (compactPlayerActive) return
        listOf(binding.mediaCover, binding.mediaTitleCollapse, binding.mediaStatus).forEach { view ->
            view.animate().cancel()
            view.alpha = 1f
            if (view !== binding.mediaCover || view.scaleX != 0f) {
                view.isInvisible = false
            }
        }
    }

    private fun fadeTrailerOverlayInterface() {
        if (!isTrailerAutoHideEligible()) {
            showTrailerOverlayInterface()
            return
        }
        isTrailerInterfaceHidden = true
        listOf(binding.mediaCover, binding.mediaTitleCollapse, binding.mediaStatus).forEach { view ->
            view.animate().cancel()
            if (!view.isVisible) return@forEach
            view.animate()
                .alpha(0f)
                .setDuration(500L)
                .withEndAction {
                    if (isTrailerAutoHideEligible()) {
                        view.isInvisible = true
                    } else {
                        isTrailerInterfaceHidden = false
                        if (view !== binding.mediaCover || view.scaleX != 0f) {
                            view.isInvisible = false
                        }
                    }
                    view.alpha = 1f
                }
                .start()
        }
    }

    private fun setInterfaceTimeout() {
        interfaceHandler.removeCallbacks(interfaceRunnable)
        if (!isTrailerAutoHideEligible()) {
            if (!isCollapsed) showTrailerOverlayInterface()
            return
        }
        interfaceHandler.postDelayed(interfaceRunnable, 5000L)
    }

    private data class CompactPlaybackSource(
        val epKey: String,
        val episode: Episode,
        val extractor: VideoExtractor,
        val video: Video,
    )

    private fun isUnsupportedCompactStream(extractor: VideoExtractor, video: Video): Boolean {
        val rawUrl = video.file.url
        if (video.drm != null || extractor.server.offline) return true
        return TorrentRelayLink.parse(rawUrl) != null ||
            StreamTypeDetector.isTorrentStreamUrl(rawUrl) ||
            rawUrl.startsWith("magnet:", ignoreCase = true) ||
            rawUrl.endsWith(".torrent", ignoreCase = true)
    }

    private fun resolveCompactPlaybackSource(targetMedia: Media): CompactPlaybackSource? {
        if (!::binding.isInitialized || targetMedia.anime == null) return null
        if (!PrefManager.getVal<Boolean>(PrefName.CompactPlayerViewEnabled)) return null
        if (resources.configuration.orientation != Configuration.ORIENTATION_PORTRAIT) return null
        val epKey = targetMedia.anime.selectedEpisode ?: return null
        val ep = targetMedia.anime.episodes?.getEpisode(epKey) ?: model.getEpisode().value ?: return null
        val ext = selectEpisodeExtractor(ep) ?: return null
        val video = ext.videos.getOrNull(ep.selectedVideo) ?: ext.videos.firstOrNull() ?: return null
        if (isUnsupportedCompactStream(ext, video)) return null
        return CompactPlaybackSource(epKey, ep, ext, video)
    }

    private fun selectEpisodeExtractor(ep: Episode): VideoExtractor? {
        return ep.extractors?.find { it.server.name == ep.selectedExtractor }
            ?: ep.extractors?.firstOrNull { it.isPreferred }
            ?: ep.extractors?.firstOrNull()
    }

    private fun applyCompactPlayerLayout(playerView: DantotsuPlayerView, container: View) {
        trailerBannerHelper?.hideAndFallback()
        interfaceHandler.removeCallbacks(interfaceRunnable)
        isTrailerInterfaceHidden = false
        listOf(binding.mediaCover, binding.mediaTitleCollapse, binding.mediaStatus).forEach { view ->
            view.animate().cancel()
            view.alpha = 1f
            if (view !== binding.mediaCover) view.isInvisible = false
        }
        val screenW = resources.displayMetrics.widthPixels
        // a full-width 16:9 player is taller than a TV or landscape tablet screen
        val maxHeight = if (binding.bigScreen) resources.displayMetrics.heightPixels * 3 / 4 else Int.MAX_VALUE
        playerView.updateLayoutParams { height = minOf(screenW * 9 / 16, maxHeight) }
        container.setPadding(0, statusBarHeight, 0, 0)
        listOf(
            binding.mediaBanner, binding.mediaBannerNoKen, binding.mediaCollapseContainer,
            binding.mediaCover, binding.mediaClose, binding.mediaHome, binding.incognito
        ).forEach { it.isVisible = false }
        container.isVisible = true
        binding.compactPlayerClose?.isVisible = playerView.isControllerFullyVisible
        (binding.mediaCollapsing.layoutParams as? AppBarLayout.LayoutParams)?.let { lp ->
            lp.scrollFlags = 0
            binding.mediaCollapsing.layoutParams = lp
        }
        binding.mediaAppBar.setExpanded(true, false)
    }

    private fun ensureCompactEpisodeObserver() {
        if (compactEpisodeObserverRegistered) return
        compactEpisodeObserverRegistered = true
        model.getEpisode().observe(this) { updatedEp ->
            handleCompactEpisodeUpdate(updatedEp)
        }
    }

    private fun handleCompactEpisodeUpdate(updatedEp: Episode?) {
        if (!compactPlayerActive || updatedEp == null) return
        val uExt = selectEpisodeExtractor(updatedEp) ?: return
        val uVideo = uExt.videos.getOrNull(updatedEp.selectedVideo) ?: uExt.videos.firstOrNull() ?: return
        val updatedKey = updatedEp.number
        if (updatedKey != compactCurrentEpisodeKey || uVideo.file.url != compactPlayerManager?.currentVideo?.file?.url) {
            compactCurrentEpisodeKey = updatedKey
            playVideoInCompact(uExt, uVideo, updatedEp)
        }
    }

    fun startCompactPlayback(targetMedia: Media): Boolean {
        val source = resolveCompactPlaybackSource(targetMedia) ?: return false
        val container = binding.compactPlayerContainer ?: return false
        val playerView = binding.compactPlayerView ?: return false

        this.media = targetMedia
        compactCurrentEpisodeKey = source.epKey
        compactCurrentEpisode = source.episode
        applyCompactPlayerLayout(playerView, container)

        if (!compactPlayerActive) {
            compactPlayerActive = true
            compactSubtitlesVisible = PrefManager.getVal(PrefName.Subtitles)
            compactBackCallback.isEnabled = true
            initCompactPlayerControls(playerView)
            ensureCompactEpisodeObserver()
        }

        playVideoInCompact(source.extractor, source.video, source.episode)
        playerView.showController()
        return true
    }

    private fun initCompactPlayerControls(playerView: DantotsuPlayerView) {
        playerView.setCompactMode(true)
        playerView.controllerShowTimeoutMs = 4000
        playerView.setControllerVisibilityListener { visibility ->
            binding.compactPlayerClose?.isVisible = visibility == View.VISIBLE
        }
        val customSub = playerView.customSubtitleView
        val subMgr = PlayerSubtitleManager(this, playerView, customSub, model) {
            compactPlayerManager?.mpvView
        }
        compactSubtitleManager = subMgr
        compactPlayerManager = DantotsuPlayerManager(this, playerView, subMgr, compactOkHttpClient) { msg ->
            snackString("Player Error: $msg")
        }
        compactDiscordManager = PlayerDiscordManager(this)
        observeCompactMpv(playerView)

        playerView.controls.back.setOnClickListener {
            stopCompactPlayback()
        }
        playerView.controls.screen.setOnClickListener {
            expandCompactToFullscreen()
        }
        playerView.controls.settings.setOnClickListener {
            saveCompactPosition()
            compactPlayerManager?.pause()
            compactSettingsLauncher.launch(Intent(this, PlayerSettingsActivity::class.java))
        }
        playerView.controls.source.setOnClickListener {
            val epKey = compactCurrentEpisodeKey ?: media.anime?.selectedEpisode ?: return@setOnClickListener
            media.selected?.server = null
            media.selected?.let { model.saveSelected(media.id, it) }
            model.onEpisodeClick(media, epKey, supportFragmentManager, launch = false)
        }
        val compactSpeeds = floatArrayOf(1f, 1.25f, 1.5f, 1.75f, 2f)
        var speedIdx = 0
        playerView.controls.playbackSpeed.setOnClickListener {
            speedIdx = (speedIdx + 1) % compactSpeeds.size
            val nextSpeed = compactSpeeds[speedIdx]
            compactPlayerManager?.setPlaybackSpeed(nextSpeed)
            snackString("${nextSpeed}x")
        }
        playerView.controls.sub.setOnClickListener {
            compactSubtitlesVisible = !compactSubtitlesVisible
            val mpv = compactPlayerManager?.mpvView
            if (compactSubtitlesVisible && mpv != null && mpv.currentSubtitleTrack.value == null) {
                val track = mpv.subtitleTracks.value.firstOrNull { !it.isForced }
                    ?: mpv.subtitleTracks.value.firstOrNull()
                if (track != null) {
                    compactSubtitleManager?.selectSubtitleTrack(track.id)
                }
            }
            mpv?.setSubVisibility(compactSubtitlesVisible)
            snackString(if (compactSubtitlesVisible) "Subtitles ON" else "Subtitles OFF")
        }
        val seekStepMs = 10_000L
        playerView.controls.fastRewindButton.setOnClickListener {
            val mpv = compactPlayerManager?.mpvView ?: return@setOnClickListener
            mpv.seekTo((mpv.currentPosition.value - seekStepMs).coerceAtLeast(0L))
        }
        playerView.controls.fastForwardButton.setOnClickListener {
            val mpv = compactPlayerManager?.mpvView ?: return@setOnClickListener
            mpv.seekTo(mpv.currentPosition.value + seekStepMs)
        }
        playerView.controls.skip.setOnClickListener {
            val skipSec = PrefManager.getVal<Int>(PrefName.SkipTime).coerceAtLeast(30)
            val mpv = compactPlayerManager?.mpvView ?: return@setOnClickListener
            mpv.seekTo(mpv.currentPosition.value + skipSec * 1000L)
        }
    }

    private fun observeCompactMpv(playerView: DantotsuPlayerView) {
        compactObserverJob?.cancel()
        compactLastPlayingState = false
        val mpv = playerView.mpvView
        mpv.onSeekCompleted = {
            val isPlaying = mpv.isPlaying.value || mpv.playbackState.value == PlaybackState.PLAYING
            scheduleCompactDiscordPresenceSync(isPlaying, delayMs = 0L)
        }
        compactObserverJob = scope.launch {
            launch {
                mpv.playbackState.collectLatest { state ->
                    when (state) {
                        PlaybackState.PLAYING -> {
                            playerView.keepScreenOn = true
                            compactLastPlayingState = true
                            scheduleCompactDiscordPresenceSync(true)
                        }
                        PlaybackState.PAUSED -> {
                            playerView.keepScreenOn = false
                            compactLastPlayingState = false
                            scheduleCompactDiscordPresenceSync(false)
                        }
                        PlaybackState.ENDED, PlaybackState.IDLE -> {
                            playerView.keepScreenOn = false
                            compactLastPlayingState = false
                        }
                        PlaybackState.BUFFERING -> Unit
                    }
                }
            }
            launch {
                mpv.currentPosition.collect { posMs ->
                    if (!compactPlayerActive || !compactLastPlayingState || mpv.duration.value <= 0L) {
                        return@collect
                    }
                    val now = SystemClock.elapsedRealtime()
                    if (lastCompactRpcSentWallMs == 0L) {
                        scheduleCompactDiscordPresenceSync(true)
                        return@collect
                    }
                    val elapsed = now - lastCompactRpcSentWallMs
                    val expectedPosMs = lastCompactRpcPosMs + (elapsed * mpv.playbackSpeed.value).toLong()
                    val driftMs = abs(posMs - expectedPosMs)
                    if (driftMs > 2500L && elapsed >= 1500L && !hasPendingCompactRpcSync) {
                        scheduleCompactDiscordPresenceSync(true, delayMs = 300L)
                    }
                }
            }
        }
    }

    private fun scheduleCompactDiscordPresenceSync(isPlaying: Boolean, delayMs: Long = 0L) {
        compactPendingRpcPlaying = isPlaying
        compactRpcSyncHandler.removeCallbacks(compactRpcSyncRunnable)
        if (delayMs <= 0L) {
            hasPendingCompactRpcSync = false
            syncCompactDiscordPresenceNow(isPlaying)
        } else {
            hasPendingCompactRpcSync = true
            compactRpcSyncHandler.postDelayed(compactRpcSyncRunnable, delayMs)
        }
    }

    private fun syncCompactDiscordPresenceNow(isPlaying: Boolean) {
        if (!compactPlayerActive || !::media.isInitialized || isDestroyed) return
        val episode = compactCurrentEpisode ?: return
        val mpv = compactPlayerManager?.mpvView ?: return
        if (mpv.duration.value <= 0L && isPlaying) return
        lastCompactRpcSentWallMs = SystemClock.elapsedRealtime()
        lastCompactRpcPosMs = mpv.currentPosition.value
        compactDiscordManager?.updatePresence(media, episode, mpv, isPlaying)
    }

    private fun playVideoInCompact(
        ext: ani.dantotsu.parsers.VideoExtractor,
        video: ani.dantotsu.parsers.Video,
        ep: ani.dantotsu.media.anime.Episode
    ) {
        val subMgr = compactSubtitleManager ?: return
        val playerMgr = compactPlayerManager ?: return
        compactCurrentEpisode = ep
        media.anime?.selectedEpisode = ep.number
        lastCompactRpcSentWallMs = 0L
        lastCompactRpcPosMs = 0L
        hasPendingCompactRpcSync = false
        compactRpcSyncHandler.removeCallbacks(compactRpcSyncRunnable)
        val savedSubLang: String? = PrefManager.getNullableCustomVal("subLang_${media.id}", null, String::class.java)
        val allowSubs = compactSubtitlesVisible && savedSubLang != "None"
        val defaultLang = if (allowSubs) {
            savedSubLang?.takeUnless {
                it.startsWith("Online:") || it.startsWith("[Local]") || it.startsWith("Embedded:")
            } ?: MpvPlayerActivity.resolveDefaultSubtitleLanguage()
        } else {
            null
        }
        val extSubs = subMgr.buildExternalSubtitles(
            subtitles = ext.subtitles,
            embedUrl = ext.server.embed.url,
            currentVideoUrl = video.file.url,
            hasExtSubtitles = ext.subtitles.isNotEmpty(),
            defaultSubLanguage = defaultLang
        )
        val epKey = compactCurrentEpisodeKey ?: ep.number
        val savedPos = PrefManager.getCustomVal("${media.id}_$epKey", 0L)
        binding.compactPlayerView?.controls?.animeTitle?.text =
            "${media.userPreferredName} - Ep ${ep.number}"

        binding.compactPlayerView?.setSeekPreviewSource(ext.server)
        playerMgr.mpvView.audioPreferenceKey = "${media.id}_audio"
        playerMgr.loadVideo(
            video = video,
            startPositionMs = savedPos,
            externalSubtitles = extSubs,
            audioTracks = ext.audioTracks,
            speed = 1.0f,
            subtitlesEnabled = allowSubs
        )
        subMgr.setupSubFormatting()
        binding.compactPlayerView?.customSubtitleView?.let { customSub ->
            subMgr.applySubtitleStyles(customSub)
        }
    }

    private fun saveCompactPosition() {
        val epKey = compactCurrentEpisodeKey ?: media.anime?.selectedEpisode ?: return
        val pos = compactPlayerManager?.mpvView?.currentPosition?.value ?: 0L
        if (pos > 0L) {
            PrefManager.setCustomVal("${media.id}_$epKey", pos)
        }
    }

    private fun expandCompactToFullscreen() {
        saveCompactPosition()
        val resumePos = compactPlayerManager?.mpvView?.currentPosition?.value ?: 0L
        stopCompactPlayback(restoreAppRpc = false)
        MpvPlayerActivity.media = media
        MpvPlayerActivity.initialized = true
        MpvPlayerActivity.targetStartPosition = resumePos
        startActivity(Intent(this, MpvPlayerActivity::class.java))
    }

    fun stopCompactPlayback(restoreAppRpc: Boolean = true) {
        if (!::binding.isInitialized) return
        if (compactPlayerActive) {
            saveCompactPosition()
        }
        compactPlayerActive = false
        compactBackCallback.isEnabled = false
        compactLastPlayingState = false
        compactObserverJob?.cancel()
        compactObserverJob = null
        compactRpcSyncHandler.removeCallbacks(compactRpcSyncRunnable)
        hasPendingCompactRpcSync = false
        compactDiscordManager?.clear()
        compactDiscordManager = null
        compactCurrentEpisode = null
        compactPlayerManager?.mpvView?.let { mpv ->
            mpv.onSeekCompleted = null
        }
        binding.compactPlayerView?.keepScreenOn = false
        binding.compactPlayerView?.setSeekPreviewSource(null)
        compactPlayerManager?.release()
        compactSubtitleManager?.release()
        compactPlayerManager = null
        compactSubtitleManager = null

        binding.compactPlayerContainer?.isVisible = false
        val bannerAnimations: Boolean = PrefManager.getVal(PrefName.BannerAnimations)
        binding.mediaBanner.isVisible = bannerAnimations
        binding.mediaBannerNoKen.isVisible = !bannerAnimations
        binding.mediaCollapseContainer.isVisible = true
        binding.mediaCover.isVisible = true
        binding.mediaCover.alpha = 1f
        binding.mediaTitleCollapse.isInvisible = false
        binding.mediaTitleCollapse.alpha = 1f
        binding.mediaStatus.isInvisible = false
        binding.mediaStatus.alpha = 1f
        binding.mediaClose.isVisible = true
        binding.mediaHome.isVisible = true
        binding.incognito.isVisible = PrefManager.getVal(PrefName.Incognito)
        maybeStartTrailerBanner(bannerAnimations)

        (binding.mediaCollapsing.layoutParams as? AppBarLayout.LayoutParams)?.let { lp ->
            lp.scrollFlags = AppBarLayout.LayoutParams.SCROLL_FLAG_SCROLL or
                AppBarLayout.LayoutParams.SCROLL_FLAG_EXIT_UNTIL_COLLAPSED or
                AppBarLayout.LayoutParams.SCROLL_FLAG_SNAP
            binding.mediaCollapsing.layoutParams = lp
        }
        if (restoreAppRpc && !isFinishing && !isDestroyed) {
            App.instance?.updateDiscordPresence(this)
        }
    }

    private fun syncExtensionPrefsUi() {
        if (!::binding.isInitialized) return
        val hasExtFragment =
            supportFragmentManager.findFragmentById(R.id.fragmentExtensionsContainer) != null

        binding.fragmentExtensionsContainer.isVisible = hasExtFragment
        binding.mediaAppBar.isVisible = !hasExtFragment
        binding.mediaViewPager.isVisible = !hasExtFragment
        binding.mediaCover.isVisible = !hasExtFragment && !compactPlayerActive
        binding.mediaClose.isVisible = !hasExtFragment && !compactPlayerActive
        binding.mediaHome.isVisible = !hasExtFragment && !compactPlayerActive
        binding.incognito.isVisible =
            !hasExtFragment && !compactPlayerActive && PrefManager.getVal<Boolean>(PrefName.Incognito)
        binding.commentInputLayout.isVisible = !hasExtFragment && selected == 2
        if (::navBar.isInitialized) {
            navBar.isVisible = !hasExtFragment
            if (!hasExtFragment) navBar.selectTabAt(selected)
        }
    }

    private enum class SupportedMedia {
        ANIME, MANGA, NOVEL
    }

    // ViewPager
    private class ViewPagerAdapter(
        fragmentManager: FragmentManager,
        lifecycle: Lifecycle,
        private val mediaType: SupportedMedia,
        private val media: Media,
        private val commentId: Int
    ) :
        FragmentStateAdapter(fragmentManager, lifecycle) {

        override fun getItemCount(): Int = if (commentsAvailable()) 3 else 2

        override fun createFragment(position: Int): Fragment = when (position) {
            0 -> MediaInfoFragment()
            1 -> when (mediaType) {
                SupportedMedia.ANIME -> AnimeWatchFragment()
                SupportedMedia.MANGA -> MangaReadFragment()
                SupportedMedia.NOVEL -> NovelReadFragment()
            }

            2 -> { // Index 2
                if (commentsAvailable()) {
                    val fragment = CommentsFragment()
                    val bundle = Bundle()
                    bundle.putInt("mediaId", media.id)
                    bundle.putString("mediaName", media.mainName())
                    bundle.putString("mediaFormat", media.format)
                    if (commentId != -1) bundle.putInt("commentId", commentId)
                    fragment.arguments = bundle
                    fragment
                } else {
                    MediaInfoFragment() // Fallback to Info tab if comments are disabled
                }
            }

            else -> MediaInfoFragment()
        }
    }

    //Collapsing UI Stuff
    private var isCollapsed = false
    private val percent = 45
    private var mMaxScrollSize = 0
    private var screenWidth: Float = 0f

    /**
     * Whether the header is fully open. On big screens the source list's pull-to-refresh waits for
     * this, so dragging down first opens the header instead of reloading the episodes.
     */
    var headerOpen by androidx.compose.runtime.mutableStateOf(true)
        private set

    /** Tablet and TV layout, where a pull first opens the header (see [openHeader]). */
    val bigScreen get() = ::binding.isInitialized && binding.bigScreen

    fun openHeader() = binding.mediaAppBar.setExpanded(true, true)

    override fun onOffsetChanged(appBar: AppBarLayout, i: Int) {
        if (!::binding.isInitialized) return
        headerOpen = i == 0
        if (compactPlayerActive) {
            hideHeaderForCompactPlayer()
            return
        }
        if (mMaxScrollSize == 0) mMaxScrollSize = appBar.totalScrollRange
        val percentage = abs(i) * 100 / mMaxScrollSize

        if (!isTrailerInterfaceHidden) {
            binding.mediaCover.visibility =
                if (binding.mediaCover.scaleX == 0f) View.GONE else View.VISIBLE
        }
        val animSpeed: Float = PrefManager.getVal(PrefName.AnimationSpeed)
        val duration = (200 * animSpeed).toLong()
        if (percentage >= percent && !isCollapsed) collapseHeader(duration)
        if (percentage <= percent && isCollapsed) expandHeader(duration)
        updateScrolledToTop(percentage)
    }

    private fun hideHeaderForCompactPlayer() {
        binding.mediaCover.isVisible = false
        binding.mediaBanner.isVisible = false
        binding.mediaBannerNoKen.isVisible = false
        binding.mediaTrailerControls.isVisible = false
    }

    private fun collapseHeader(duration: Long) {
        isCollapsed = true
        showTrailerOverlayInterface()
        slideHeader(titleX = 0f, contentX = screenWidth, duration = duration)
        binding.mediaBanner.pause()
    }

    private fun expandHeader(duration: Long) {
        isCollapsed = false
        setInterfaceTimeout()
        slideHeader(titleX = -screenWidth, contentX = 0f, duration = duration)
        if (PrefManager.getVal(PrefName.BannerAnimations)) binding.mediaBanner.resume()
    }

    /** Slides the collapsed title to [titleX] and the cover, access and collapse rows to [contentX]. */
    private fun slideHeader(titleX: Float, contentX: Float, duration: Long) {
        ObjectAnimator.ofFloat(binding.mediaTitle, "translationX", titleX).setDuration(duration).start()
        listOf(binding.mediaAccessContainer, binding.mediaCover, binding.mediaCollapseContainer).forEach {
            ObjectAnimator.ofFloat(it, "translationX", contentX).setDuration(duration).start()
        }
    }

    private fun updateScrolledToTop(percentage: Int) {
        if (percentage == 1 && model.scrolledToTop.value != false) model.scrolledToTop.postValue(false)
        if (percentage == 0 && model.scrolledToTop.value != true) model.scrolledToTop.postValue(true)
    }

    class PopImageButton(
        private val scope: CoroutineScope,
        private val image: ImageView,
        private val d1: Int,
        private val d2: Int,
        private val c1: Int,
        private val c2: Int,
        var clicked: Boolean,
        needsInitialClick: Boolean = false,
        callback: suspend (Boolean) -> (Unit)
    ) {
        private var disabled = false
        private val context = image.context
        private var pressable = true

        fun setState(state: Boolean) {
            if (clicked != state) {
                clicked = state
                scope.launch {
                    clicked()
                }
            }
        }

        init {
            enabled(true)
            if (needsInitialClick) {
                scope.launch {
                    clicked()
                }
            }
            image.setOnClickListener {
                if (pressable && !disabled) {
                    pressable = false
                    clicked = !clicked
                    scope.launch {
                        launch(Dispatchers.IO) {
                            callback.invoke(clicked)
                        }
                        clicked()
                        pressable = true
                    }
                }
            }
        }

        suspend fun clicked() {
            ObjectAnimator.ofFloat(image, "scaleX", 1f, 0f).setDuration(69).start()
            ObjectAnimator.ofFloat(image, "scaleY", 1f, 0f).setDuration(100).start()
            delay(100.milliseconds)

            if (clicked) {
                ObjectAnimator.ofArgb(
                    image,
                    "ColorFilter",
                    ContextCompat.getColor(context, c1),
                    ContextCompat.getColor(context, c2)
                ).setDuration(120).start()
                image.setImageDrawable(AppCompatResources.getDrawable(context, d1))
            } else image.setImageDrawable(AppCompatResources.getDrawable(context, d2))
            // M3 Expressive: a toggled-on icon sits on a tinted cookie shape, popping in with it.
            val segment = image.background as? ani.dantotsu.ui.components.GroupSegmentDrawable
            if (segment != null) {
                // In a connected group the segment itself lights up instead of a cookie behind it.
                segment.setOn(clicked, androidx.core.graphics.ColorUtils.setAlphaComponent(ContextCompat.getColor(context, c2), 0x55))
            } else if (ani.dantotsu.ui.theme.Expressive.enabled) {
                image.background = if (clicked) {
                    ani.dantotsu.ui.components.PolygonDrawable(
                        ani.dantotsu.ui.components.AppShapes.toggled,
                        androidx.core.graphics.ColorUtils.setAlphaComponent(ContextCompat.getColor(context, c2), 0x40),
                    )
                } else null
            }
            ObjectAnimator.ofFloat(image, "scaleX", 0f, 1.5f).setDuration(120).start()
            ObjectAnimator.ofFloat(image, "scaleY", 0f, 1.5f).setDuration(100).start()
            delay(120.milliseconds)
            ObjectAnimator.ofFloat(image, "scaleX", 1.5f, 1f).setDuration(100).start()
            ObjectAnimator.ofFloat(image, "scaleY", 1.5f, 1f).setDuration(100).start()
            delay(200.milliseconds)
            if (clicked) {
                ObjectAnimator.ofArgb(
                    image,
                    "ColorFilter",
                    ContextCompat.getColor(context, c2),
                    ContextCompat.getColor(context, c1)
                ).setDuration(200).start()
            }
        }

        fun enabled(enabled: Boolean) {
            disabled = !enabled
            image.alpha = if (disabled) 0.33f else 1f
        }
    }

    override fun onProvideAssistContent(outContent: android.app.assist.AssistContent?) {
        super.onProvideAssistContent(outContent)
        outContent?.intent = null
    }

    override fun onDestroy() {
        interfaceHandler.removeCallbacks(interfaceRunnable)
        compactRpcSyncHandler.removeCallbacks(compactRpcSyncRunnable)
        trailerBannerHelper?.release()
        trailerBannerHelper = null
        stopCompactPlayback(restoreAppRpc = false)
        super.onDestroy()
        Refresh.activity.remove(this.hashCode())
        mediaSingleton = null
        MediaSingleton.bitmap = null
        MediaSingleton.media = null
        if (::binding.isInitialized) {
            binding.mediaViewPager.adapter = null
        }
    }

    companion object {
        var mediaSingleton: Media? = null
        private val mediaCache = android.util.LruCache<Int, Media>(10)
    }
}


/**
 * Comments live on Dantotsu's comment server, which signs in with AniList and keys threads by
 * AniList id, so the Comments page shows only while AniList is the active service.
 */
fun commentsAvailable(): Boolean =
    PrefManager.getVal<Int>(PrefName.CommentsEnabled) == 1 && MediaServiceType.anilistFeatures()
