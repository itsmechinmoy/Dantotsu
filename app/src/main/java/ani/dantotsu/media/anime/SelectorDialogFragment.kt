package ani.dantotsu.media.anime

import ani.dantotsu.ui.components.fadeEdges
import android.annotation.SuppressLint
import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.DialogInterface
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
//import androidx.compose.ui.test.performClick
//import androidx.compose.ui.geometry.isEmpty
//import androidx.compose.ui.semantics.text
import androidx.core.content.ContextCompat
import android.graphics.drawable.GradientDrawable
import android.widget.LinearLayout
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.activityViewModels
//import androidx.glance.visibility
//import androidx.glance.visibility
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withCreated
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.R
import ani.dantotsu.addons.download.DownloadAddonManager
import ani.dantotsu.torrent.TorrentLinks
import ani.dantotsu.torrent.TorrentServerManager
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.copyToClipboard
import ani.dantotsu.currActivity
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import ani.dantotsu.ui.components.ComposeItemHolder
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.currContext
import ani.dantotsu.download.DownloadedType
import ani.dantotsu.download.video.Helper
import ani.dantotsu.getThemeColor
import ani.dantotsu.hideSystemBarsExtendView
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.media.MediaType
import ani.dantotsu.media.SubtitleDownloader
import ani.dantotsu.media.anime.selector.ReleaseEpisode
import ani.dantotsu.media.anime.selector.ReleaseFamily
import ani.dantotsu.media.anime.selector.SourceMetaIcon
import ani.dantotsu.media.anime.selector.SourcePresentationKind
import ani.dantotsu.media.anime.selector.SourceRowSummarizer
import ani.dantotsu.media.anime.selector.SourceRowViewModel
import ani.dantotsu.media.anime.selector.SourceRowViewModelCache
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.Download.download
import ani.dantotsu.parsers.Subtitle
import ani.dantotsu.parsers.Video
import ani.dantotsu.parsers.VideoExtractor
import ani.dantotsu.parsers.VideoType
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.settings.SettingsAddonActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.toast
import ani.dantotsu.tryWith
import ani.dantotsu.util.Logger
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.core.util.lang.launchIO
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.text.DecimalFormat


class SelectorDialogFragment : BottomSheetDialogFragment() {
    private val ui = SelectorUi()
    val model: MediaDetailsViewModel by activityViewModels()
    private var scope: CoroutineScope = lifecycleScope
    private var media: Media? = null
    private var episode: Episode? = null
    private var prevEpisode: String? = null
    private var selected: String? = null
    private var launch: Boolean? = null
    private var isDownloadMenu: Boolean? = null
    private var episodes: ArrayList<String>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {
            selected = it.getString("server")
            launch = it.getBoolean("launch", true)
            prevEpisode = it.getString("prev")
            isDownloadMenu = it.getBoolean("isDownload")
            episodes = it.getStringArrayList("episodes")
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val ctx = requireContext()
        val density = ctx.resources.displayMetrics.density
        val surfaceColor = ctx.getThemeColor(com.google.android.material.R.attr.colorSurface)
        // The loading code reads the recycler before the sheet is first composed, so it is created up front.
        // Keeping the RecyclerView as a direct child of the sheet's LinearLayout lets BottomSheetBehavior
        // expand the sheet to the top of the screen on scroll, matching bottom_sheet_selector.xml.
        val recycler = ui.recycler ?: RecyclerView(ctx).apply {
            layoutManager = LinearLayoutManager(ctx)
            fadeEdges()
        }.also { ui.recycler = it }
        (recycler.parent as? ViewGroup)?.removeView(recycler)

        val headerView = ComposeView(ctx).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { DantotsuTheme { SelectorHeader(ui) } }
        }
        val progressView = ComposeView(ctx).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { DantotsuTheme { SelectorProgress(ui) } }
        }
        val radius = 16f * density
        val root = object : LinearLayout(ctx) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val maxHeight = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
                    resources.displayMetrics.heightPixels
                } else {
                    MeasureSpec.getSize(heightMeasureSpec)
                }
                val contentWidthSpec = MeasureSpec.makeMeasureSpec(
                    (MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight).coerceAtLeast(0),
                    MeasureSpec.getMode(widthMeasureSpec),
                )
                val headerSpec = MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST)
                headerView.measure(contentWidthSpec, headerSpec)
                val used = paddingTop + paddingBottom + headerView.measuredHeight
                if (progressView.visibility != GONE) {
                    progressView.measure(contentWidthSpec, MeasureSpec.makeMeasureSpec((maxHeight - used).coerceAtLeast(0), MeasureSpec.AT_MOST))
                }
                val progressHeight = if (progressView.visibility != GONE) progressView.measuredHeight else 0
                if (recycler.visibility != GONE) {
                    val available = (maxHeight - used - progressHeight).coerceAtLeast(0)
                    recycler.measure(contentWidthSpec, MeasureSpec.makeMeasureSpec(available, MeasureSpec.AT_MOST))
                }
                val recyclerHeight = if (recycler.visibility != GONE) recycler.measuredHeight else 0
                val totalHeight = (used + recyclerHeight + progressHeight).coerceAtMost(maxHeight)
                setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), totalHeight)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(surfaceColor)
                cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
            }
            clipToOutline = true
            ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
                val navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
                v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, navBottom)
                insets
            }
            addView(headerView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(recycler, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(progressView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val window = dialog?.window
        window?.statusBarColor = Color.TRANSPARENT
        window?.navigationBarColor = surfaceColor
        return root
    }

    interface EpisodeDownloadListener {
        fun onFinishingUserSelection(selectedServerName: String,
                                     selectedSubtitles: MutableList<String>,
                                     selectedAudioTracks: MutableList<String>)
    }
    class EpisodeDownloadHandler(private val _onFinishingUserSelection: (String, MutableList<String>, MutableList<String>) -> Unit)
        : EpisodeDownloadListener{
        override fun onFinishingUserSelection(selectedServerName: String,
                                              selectedSubtitles: MutableList<String>,
                                              selectedAudioTracks: MutableList<String>) {
            _onFinishingUserSelection(selectedServerName, selectedSubtitles, selectedAudioTracks)
        }
    }

    // Opens over the player, where the hidden system bars would make it slide in from the top.
    override fun onStart() {
        super.onStart()
        dialog?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            // the behaviour installs the callback during the first layout, so remove it after that
            ?.doOnLayout {
                ViewCompat.setWindowInsetsAnimationCallback(it, null)
                // The sheet draws its own surface. Once expanded, the container's status bar padding
                // showed Material's grey sheet colour as a band above the header.
                it.background = null
            }
    }

    @SuppressLint("SetTextI18n")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        var loaded = false
        model.getMedia().observe(viewLifecycleOwner) { m ->
            media = m
            if (media != null && !loaded) {
                loaded = true
                onMediaLoaded()
            }
        }
        super.onViewCreated(view, savedInstanceState)
    }

    private fun onMediaLoaded() {
        val currentEpisodes = episodes
        if (currentEpisodes.isNullOrEmpty()) {
            fail(R.string.empty_episodes_list)
            return
        }

        if (isDownloadMenu == false) {
            handleWatchMenu(currentEpisodes[0])
        } else {
            handleDownloadMenu(currentEpisodes)
        }
    }

    private fun fail(resId: Int) {
        val ctx = context ?: currContext() ?: return
        ContextCompat.getMainExecutor(ctx).execute {
            val msg = tryWith { getString(resId) } ?: tryWith { ctx.getString(resId) }
            if (msg != null) snackString(msg)
            tryWith {
                if (isAdded) dismissAllowingStateLoss()
            }
        }
    }

    private fun initializeVideoServerSelector(
        ep: Episode,
        onEpisodeDownloadHandler: EpisodeDownloadHandler? = null
    ) {
        ui.recycler!!.adapter = null
        ui.progress = true
        ui.makeDefaultChecked = PrefManager.getVal(PrefName.MakeDefault)
        ui.recycler!!.layoutManager =
            LinearLayoutManager(
                requireActivity(),
                LinearLayoutManager.VERTICAL,
                false
            )
        val adapter = ExtractorAdapter(onEpisodeDownloadHandler)
        ui.recycler!!.adapter = adapter
        if (!ep.allStreams) {
            loadEpisodeStreamsDynamically(ep, adapter)
        } else {
            loadEpisodeStreamsStatically(ep, adapter)
        }
    }

    private fun loadEpisodeStreamsDynamically(ep: Episode, adapter: ExtractorAdapter) {
        ep.extractorCallback = { extractor ->
            scope.launch(Dispatchers.Main) {
                if (view == null || !isAdded) return@launch
                adapter.add(extractor)
                ui.progress = false
            }
        }
        scope.launch(Dispatchers.IO) {
            val sourceIndex = media?.selected?.sourceIndex ?: 0
            model.loadEpisodeVideos(ep, sourceIndex)
            withContext(Dispatchers.Main) {
                if (view == null || !isAdded) return@withContext
                ui.progress = false
                if (adapter.itemCount == 0) {
                    fail(R.string.stream_selection_empty)
                }
                if (model.watchSources?.isDownloadedSource(sourceIndex) == true) {
                    adapter.performClick(0)
                }
            }
        }
    }

    private fun loadEpisodeStreamsStatically(ep: Episode, adapter: ExtractorAdapter) {
        val epKey = media?.anime?.episodes?.getEpisodeKey(ep.number) ?: media?.anime?.selectedEpisode
        if (epKey != null) {
            media?.anime?.episodes?.set(epKey, ep)
        }
        adapter.addAll(ep.extractors)
        if (ep.extractors?.isEmpty() == true) {
            fail(R.string.stream_selection_empty)
        }
        val sourceIndex = media?.selected?.sourceIndex ?: 0
        if (model.watchSources?.isDownloadedSource(sourceIndex) == true) {
            adapter.performClick(0)
        }
        ui.progress = false
    }

    private fun autoSelectServerAndPlay(ep: Episode) {
        ui.listVisible = false
        ui.autoVisible = true
        ui.autoText = getString(R.string.auto_select_server)
        var isCancelled = false
        ui.onCancel = {
            isCancelled = true
            ui.autoVisible = false
            ui.listVisible = true
            initializeVideoServerSelector(ep)
        }

        val sourceName = model.watchSources?.get(media?.selected?.sourceIndex ?: 0)?.name
        val preferredResolutions = PrefManager.getPreferredDownloadResolutions(sourceName)

        if (ep.allStreams) {
            handleAutoSelectStatic(ep, preferredResolutions)
        } else {
            handleAutoSelectDynamic(ep, preferredResolutions) { isCancelled }
        }
    }

    private fun selectAndStart(
        ep: Episode,
        chosenExtractor: VideoExtractor,
        preferredResolutions: List<String>
    ): Boolean {
        val bestVideo = Helper.findBestVideoForDownload(chosenExtractor.videos, preferredResolutions) ?: return false
        ep.selectedExtractor = chosenExtractor.server.name
        ep.selectedVideo = chosenExtractor.videos.indexOf(bestVideo).takeIf { it >= 0 } ?: 0
        val currentKey = media?.anime?.selectedEpisode ?: ep.number
        media?.anime?.episodes?.let { map ->
            val existing = map.getEpisode(currentKey)
            if (existing != null && existing !== ep) {
                existing.extractors = ep.extractors
                existing.allStreams = ep.allStreams
                existing.selectedExtractor = ep.selectedExtractor
                existing.selectedVideo = ep.selectedVideo
            } else {
                map[currentKey] = ep
            }
        }
        media?.let { startExoplayer(it) }
        return true
    }

    private fun handleAutoSelectStatic(ep: Episode, preferredResolutions: List<String>) {
        val extractors = ep.extractors ?: emptyList()
        val validExtractor = extractors.firstOrNull { it.isPreferred && it.videos.isNotEmpty() }
            ?: extractors.firstOrNull { it.videos.isNotEmpty() }
        if (validExtractor != null && selectAndStart(ep, validExtractor, preferredResolutions)) {
            return
        }
        ui.autoVisible = false
        ui.listVisible = true
        initializeVideoServerSelector(ep)
    }

    private fun handleAutoSelectDynamic(
        ep: Episode,
        preferredResolutions: List<String>,
        isCancelled: () -> Boolean
    ) {
        var hasStarted = false
        ep.extractorCallback = { extractor ->
            scope.launch(Dispatchers.Main) {
                if (view == null || !isAdded || isCancelled() || hasStarted) return@launch
                if (extractor.videos.isNotEmpty() && extractor.isPreferred) {
                    hasStarted = true
                    selectAndStart(ep, extractor, preferredResolutions)
                }
            }
        }
        scope.launch(Dispatchers.IO) {
            val sourceIndex = media?.selected?.sourceIndex ?: 0
            model.loadEpisodeVideos(ep, sourceIndex)
            withContext(Dispatchers.Main) {
                if (view == null || !isAdded || isCancelled()) return@withContext
                if (!hasStarted) {
                    val valid = ep.extractors?.firstOrNull { it.isPreferred && it.videos.isNotEmpty() }
                        ?: ep.extractors?.firstOrNull { it.videos.isNotEmpty() }
                    if (valid != null) {
                        hasStarted = true
                        selectAndStart(ep, valid, preferredResolutions)
                    } else {
                        ui.autoVisible = false
                        ui.listVisible = true
                        initializeVideoServerSelector(ep)
                    }
                }
            }
        }
    }

    private suspend fun loadEpisodeSingleServer(episodeName: String, selectedServerName: String): Boolean {
        val ep = media?.anime?.episodes?.getEpisode(episodeName)
            ?: media?.anime?.episodes?.getEpisode(media?.anime?.selectedEpisode)
            ?: return false
        episode = ep

        val selectedMedia = media?.selected ?: return false
        var success = false
        scope.launch(Dispatchers.IO) {
            success = model.loadEpisodeSingleVideo(
                ep,
                selectedMedia,
                selectedServerName = selectedServerName
            )
        }.join()
        Log.d("AnimeDownloader", "Loading Episode Server State: $success")
        return success
    }

    private suspend fun startEpisodeDownload(
        episodeName: String,
        selectedServerName: String,
        selectedSubtitles: MutableList<String>,
        selectedAudioTracks: MutableList<String>
    ) {
        val ep = media?.anime?.episodes?.getEpisode(episodeName)
            ?: media?.anime?.episodes?.get(episodeName)
        if (ep == null) {
            fail(R.string.auto_select_server_error)
            return
        }
        val epKey = media?.anime?.episodes?.getEpisodeKey(episodeName) ?: episodeName
        media?.anime?.selectedEpisode = epKey
        episode = ep

        Log.d("AnimeDownloader", "Downloading Episode: ${ep.number}, server: $selectedServerName")

        val selectedExtractor = ep.extractors?.find { it.server.name == selectedServerName }
        if (selectedExtractor == null) {
            fail(R.string.auto_select_server_error)
        } else {
            media?.anime?.episodes?.set(epKey, ep)
            if (!downloadUsingSingleServer(selectedExtractor, ep, selectedSubtitles, selectedAudioTracks)) {
                fail(R.string.auto_select_server_error)
            }
        }
    }

    private suspend fun downloadUsingSingleServer(
        extractor: VideoExtractor,
        currentEp: Episode,
        selectedSubtitles: MutableList<String>,
        selectedAudioTracks: MutableList<String>
    ): Boolean {
        updateSelectedVideoForExtractor(extractor, currentEp)

        if (PrefManager.getVal<Int>(PrefName.DownloadManager) != 0) {
            val act = activity ?: currActivity()
            if (act != null) {
                val subtitles = selectedSubtitlesFor(extractor, currentEp, selectedSubtitles)
                val audioTracks = extractor.audioTracks.filter { it.lang in selectedAudioTracks }
                withContext(Dispatchers.Main) {
                    download(
                        act,
                        currentEp,
                        media!!.userPreferredName,
                        subtitles,
                        audioTracks
                    )
                }
            }
            return true
        }

        return executeAddonDownload(extractor, currentEp, selectedSubtitles, selectedAudioTracks)
    }

    private fun updateSelectedVideoForExtractor(extractor: VideoExtractor, currentEp: Episode) {
        val sourceName = model.watchSources?.get(media?.selected?.sourceIndex ?: 0)?.name
        val preferredResolutions = PrefManager.getPreferredDownloadResolutions(sourceName)
        val autoPriority = PrefManager.getVal<Boolean>(PrefName.AutoSelectResolutionPriority)

        currentEp.selectedExtractor = extractor.server.name
        val bestVideo = if (autoPriority && extractor.videos.isNotEmpty()) {
            Helper.findBestVideoForDownload(extractor.videos, preferredResolutions)
        } else null

        val chosenVideoIndex = if (bestVideo != null) {
            extractor.videos.indexOf(bestVideo).takeIf { it >= 0 } ?: 0
        } else {
            if (currentEp.selectedVideo >= extractor.videos.size) 0 else currentEp.selectedVideo
        }
        currentEp.selectedVideo = chosenVideoIndex

        val epKey = media?.anime?.episodes?.getEpisodeKey(currentEp.number) ?: currentEp.number
        media?.anime?.episodes?.get(epKey)?.let { mapEp ->
            mapEp.selectedExtractor = extractor.server.name
            mapEp.selectedVideo = currentEp.selectedVideo
        }
    }

    private suspend fun executeAddonDownload(
        extractor: VideoExtractor,
        currentEp: Episode,
        selectedSubtitles: MutableList<String>,
        selectedAudioTracks: MutableList<String>
    ): Boolean {
        val downloadAddonManager: DownloadAddonManager = Injekt.get()
        if (!downloadAddonManager.isAvailable()) {
            withContext(Dispatchers.Main) { showDownloadAddonNotInstalledDialog() }
            return false
        }
        val subtitlesToDownload = collectSubtitlesToDownload(extractor, currentEp, selectedSubtitles)
        val audioTracksToDownload = collectAudioTracksToDownload(extractor, selectedAudioTracks)

        val selectedVideo = if (extractor.videos.isNotEmpty()) {
            if (currentEp.selectedVideo in extractor.videos.indices) extractor.videos[currentEp.selectedVideo] else extractor.videos[0]
        } else null

        val videoToDownload = selectedVideo?.let { video ->
            val url = video.file.url
            if (url.startsWith("magnet:", ignoreCase = true) || url.endsWith(".torrent", ignoreCase = true)) {
                prepareTorrentForDownload(url, video) ?: return false
            } else {
                video
            }
        }

        withContext(Dispatchers.Main) {
            val act = activity ?: currActivity()
            if (videoToDownload != null && act != null) {
                Helper.startAnimeDownloadService(
                    act,
                    media!!.mainName(),
                    currentEp.number,
                    videoToDownload,
                    subtitlesToDownload,
                    audioTracksToDownload,
                    media,
                    currentEp.thumb?.url ?: media!!.banner ?: media!!.cover
                )
                val intent = Intent(AnimeWatchFragment.ACTION_DOWNLOAD_STARTED).apply {
                    putExtra(AnimeWatchFragment.EXTRA_EPISODE_NUMBER, currentEp.number)
                    putExtra("mediaId", media?.id)
                }
                act.sendBroadcast(intent)
            } else if (videoToDownload == null) {
                snackString(R.string.no_video_selected)
            }
        }
        return true
    }

    private fun showDownloadAddonNotInstalledDialog() {
        val ctx = context ?: currContext()
        ctx?.customAlertDialog()?.apply {
            setTitle(R.string.download_addon_not_installed)
            setMessage(R.string.would_you_like_to_install)
            setPosButton(R.string.yes) {
                ctx.startActivity(Intent(ctx, SettingsAddonActivity::class.java))
            }
            setNegButton(R.string.no) { }
            show()
        }
    }

    private fun collectSubtitlesToDownload(
        extractor: VideoExtractor,
        currentEp: Episode,
        selectedSubtitles: List<String>
    ): MutableList<Pair<String, String>> =
        selectedSubtitlesFor(extractor, currentEp, selectedSubtitles)
            .mapTo(mutableListOf()) { Pair(it.file.url, it.language) }

    /** The subtitles picked in the prompt, with relative links resolved against the episode. */
    private fun selectedSubtitlesFor(
        extractor: VideoExtractor,
        currentEp: Episode,
        selectedSubtitles: List<String>
    ): List<Subtitle> {
        val embedUrl = extractor.server.embed.url
        val selectedVideoUrl = if (extractor.videos.isNotEmpty()) {
            if (currentEp.selectedVideo in extractor.videos.indices) extractor.videos[currentEp.selectedVideo].file.url else extractor.videos[0].file.url
        } else ""
        return extractor.subtitles.filter { it.language in selectedSubtitles }.map {
            val resolvedUrl = ani.dantotsu.media.anime.player.PlayerSubtitleManager.resolveSubtitleUrl(
                it.file.url, embedUrl, selectedVideoUrl
            )
            it.copy(file = it.file.copy(url = resolvedUrl))
        }
    }

    private fun collectAudioTracksToDownload(
        extractor: VideoExtractor,
        selectedAudioTracks: List<String>
    ): MutableList<Pair<String, String>> {
        val audioTracksToDownload: MutableList<Pair<String, String>> = mutableListOf()
        extractor.audioTracks.forEach {
            if (it.lang in selectedAudioTracks) {
                audioTracksToDownload.add(Pair(it.url, it.lang))
            }
        }
        return audioTracksToDownload
    }

    private suspend fun prepareTorrentForDownload(url: String, selectedVideo: Video): Video? {
        val torrentManager = Injekt.get<TorrentServerManager>()
        if (!torrentManager.isAvailable()) {
            withContext(Dispatchers.Main) { toast(R.string.torrent_addon_not_available) }
            return null
        }
        return try {
            withContext(Dispatchers.IO) {
                ani.dantotsu.addons.torrent.TorrentServerService.start()
                // keep the active torrent: it may still be playing
                val index = TorrentLinks.fileIndex(url)
                Logger.log("Sending: $url, ${selectedVideo.quality}, $index")
                val currentTorrent = torrentManager.addTorrent(
                    url,
                    selectedVideo.quality.toString(),
                    "",
                    "",
                    false
                )
                torrentManager.activeTorrentHash = currentTorrent.hash
                torrentManager.prebuffer(currentTorrent.hash!!, index)
                val link = torrentManager.getLink(currentTorrent, index)
                Logger.log("Received: $link")
                selectedVideo.copy(file = selectedVideo.file.copy(url = link))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Injekt.get<CrashlyticsInterface>().logException(e)
            Logger.log(e)
            withContext(Dispatchers.Main) { toast("Error starting video: ${e.message}") }
            null
        }
    }

    private fun handleWatchMenu(rawKey: String) {
        val ep = media?.anime?.episodes?.getEpisode(rawKey)
        val actualKey = media?.anime?.episodes?.getEpisodeKey(rawKey) ?: rawKey
        media?.anime?.selectedEpisode = actualKey
        episode = ep
        if (ep == null) return

        if (selected != null && media?.format != "LOCAL") {
            handleSingleServerWatch(ep, actualKey)
        } else if (PrefManager.getVal<Boolean>(PrefName.AutoSelectServer) && media?.format != "LOCAL") {
            autoSelectServerAndPlay(ep)
        } else {
            initializeVideoServerSelector(ep)
        }
    }

    private fun handleSingleServerWatch(ep: Episode, actualKey: String) {
        val serverName = selected ?: return
        ui.listVisible = false
        ui.autoVisible = true
        ui.autoText = ReleaseFamily.label(serverName) ?: serverName
        ui.onCancel = {
            media?.selected?.server = null
            media?.let { m -> m.selected?.let { sel -> model.saveSelected(m.id, sel) } }
            tryWith {
                dismissAllowingStateLoss()
            }
        }

        // The remembered name is last episode's release ("... S03E02 ..."): loading it by name could
        // hand back that episode. Load the whole list instead and match by release group.
        if (!ReleaseEpisode.fits(serverName, ep.number)) {
            scope.launch {
                withContext(Dispatchers.IO) {
                    if (!ep.allStreams) model.loadEpisodeVideos(ep, media?.selected?.sourceIndex ?: return@withContext)
                }
                withContext(Dispatchers.Main) {
                    if (view == null || !isAdded) return@withContext
                    loadMatchedExtractorAndPlay(ep, actualKey, serverName)
                }
            }
            return
        }

        val hasMatchingExtractor = ep.extractors?.any {
            (it.server.name == serverName || it.isPreferred) && it.videos.isNotEmpty()
        } == true

        if (!hasMatchingExtractor) {
            scope.launch {
                val success = withContext(Dispatchers.IO) {
                    loadEpisodeSingleServer(ep.number, serverName)
                }
                withContext(Dispatchers.Main) {
                    if (view == null || !isAdded) return@withContext
                    if (!success) {
                        failToSelectorList(ep)
                    } else {
                        loadMatchedExtractorAndPlay(ep, actualKey, serverName)
                    }
                }
            }
        } else {
            loadMatchedExtractorAndPlay(ep, actualKey, serverName)
        }
    }

    private fun failToSelectorList(ep: Episode) {
        val msg = tryWith { getString(R.string.auto_select_server_error) } ?: (context ?: currContext())?.getString(R.string.auto_select_server_error)
        if (msg != null) snackString(msg)
        media?.selected?.server = null
        media?.let { m -> m.selected?.let { sel -> model.saveSelected(m.id, sel) } }
        ui.autoVisible = false
        ui.listVisible = true
        initializeVideoServerSelector(ep)
    }

    private fun findMatchedExtractor(ep: Episode, sourceIndex: Int, serverName: String): VideoExtractor? {
        // one snapshot: a preload on IO may still be adding servers to ep.extractors
        // rows named for another episode (torrent lists carry neighbours) are never picked
        val list = ep.extractors?.toList()?.filter { ReleaseEpisode.fits(it.server.name, ep.number) } ?: return null
        return if (model.watchSources?.isDownloadedSource(sourceIndex) == true) {
            list.firstOrNull()
        } else {
            list.find { it.server.name == serverName }
                ?: ReleaseFamily.pick(serverName, list) { it.server.name }
                ?: list.find { it.isPreferred }
                ?: list.firstOrNull()
        }
    }

    private fun loadMatchedExtractorAndPlay(ep: Episode, actualKey: String, serverName: String) {
        val m = media ?: return
        val sel = m.selected ?: return
        val matchedExtractor = findMatchedExtractor(ep, sel.sourceIndex, serverName)

        val size = matchedExtractor?.videos?.size
        if (matchedExtractor != null && size != null && size > 0) {
            val currentKey = m.anime?.selectedEpisode ?: actualKey
            val chosenVideo = if (sel.video in 0 until size) sel.video else 0
            ep.selectedExtractor = matchedExtractor.server.name
            ep.selectedVideo = chosenVideo
            m.anime?.episodes?.let { map ->
                val existing = map.getEpisode(currentKey)
                if (existing != null && existing !== ep) {
                    existing.extractors = ep.extractors
                    existing.allStreams = ep.allStreams
                    existing.selectedExtractor = ep.selectedExtractor
                    existing.selectedVideo = ep.selectedVideo
                } else {
                    map[currentKey] = ep
                }
            }
            sel.server = matchedExtractor.server.name
            model.saveSelected(m.id, sel)
            startExoplayer(m)
        } else {
            failToSelectorList(ep)
        }
    }

    private fun handleDownloadMenu(currentEpisodes: ArrayList<String>) {
        ui.makeDefaultVisible = false
        val rawKey = currentEpisodes[0]
        val ep = media?.anime?.episodes?.getEpisode(rawKey)
        val actualKey = media?.anime?.episodes?.getEpisodeKey(rawKey) ?: rawKey
        media?.anime?.selectedEpisode = actualKey
        episode = ep

        if (ep != null) {
            val downloadHandler =
                EpisodeDownloadHandler { selectedServerName, selectedSubtitles, selectedAudioTracks ->
                    startMultiEpisodeDownload(currentEpisodes, selectedServerName, selectedSubtitles, selectedAudioTracks)
                }
            initializeVideoServerSelector(ep, downloadHandler)
        }
    }

    private fun startMultiEpisodeDownload(
        currentEpisodes: ArrayList<String>,
        selectedServerName: String,
        selectedSubtitles: MutableList<String>,
        selectedAudioTracks: MutableList<String>
    ) {
        ui.listVisible = false
        ui.autoVisible = true
        ui.title = "Starting Download"
        ui.autoText =
            "Starting download using server:\n$selectedServerName"
        ui.cancelVisible = false

        scope.launch(Dispatchers.IO) {
            val serverSelectionScope = CoroutineScope(Dispatchers.IO)
            val serverSelectionTasks = mutableListOf<Deferred<Unit>>()
            for (episodeName in currentEpisodes.drop(1)) {
                serverSelectionTasks.add(serverSelectionScope.async {
                    if (!loadEpisodeSingleServer(episodeName, selectedServerName)) {
                        Log.d("AnimeDownloader", "Error loading server $selectedServerName for episode $episodeName")
                        fail(R.string.auto_select_server_error)
                    }
                })
            }
            serverSelectionTasks.awaitAll()

            for (episodeName in currentEpisodes) {
                startEpisodeDownload(episodeName, selectedServerName, selectedSubtitles, selectedAudioTracks)
            }
            withContext(Dispatchers.Main) {
                tryWith {
                    dismissAllowingStateLoss()
                }
            }
        }
    }

    private val externalPlayerResult = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result: ActivityResult ->
        Logger.log(result.data.toString())
    }

private fun Intent.putVideoHeaders(video: Video) {
    if (video.file.headers.isEmpty()) return
    val headersList = mutableListOf<String>()
    video.file.headers.forEach { (k, v) ->
        headersList.add(k)
        headersList.add(v)
    }
    putExtra("headers", headersList.toTypedArray())
}

    private fun exportMagnetIntent(episode: Episode, video: Video): Intent {
        val amnis = "com.amnis"
        return Intent(Intent.ACTION_VIEW).apply {
            component = ComponentName(amnis, "$amnis.gui.player.PlayerActivity")
            data = Uri.parse(video.file.url)
            putExtra("title", "${media?.name} - ${episode.title}")
            putExtra("position", 0)
            putExtra(Intent.EXTRA_RETURN_RESULT, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra("secure_uri", true)
            putVideoHeaders(video)
        }
    }

    private fun isTorrentUrl(url: String, ep: Episode): Boolean =
        url.startsWith("magnet:", ignoreCase = true) ||
                url.endsWith(".torrent", ignoreCase = true) ||
                url.contains("/stream?hash=") ||
                url.contains("127.0.0.1") ||
                ep.extra?.containsKey("torrentHash") == true

    @OptIn(DelicateCoroutinesApi::class)
    @SuppressLint("UnsafeOptInUsageError")
    fun startExoplayer(media: Media) {
        if (!isAdded || view == null) return
        prevEpisode = null

        val ep = episode
        val video = ep?.extractors?.find {
            it.server.name == ep.selectedExtractor
        }?.videos?.getOrNull(ep.selectedVideo)
        val url = video?.file?.url

        if (ep != null && video != null && url != null && isTorrentUrl(url, ep)) {
            if (handleTorrentPlayback(ep, video, url, media)) {
                return
            }
            if (url.startsWith("magnet:", ignoreCase = true)) {
                launchExternalMagnetPlayer(ep, video)
                return
            }
        }

        launchDefaultExoplayer(media)
    }

    @OptIn(DelicateCoroutinesApi::class)
    private fun handleTorrentPlayback(ep: Episode, video: Video, url: String, media: Media): Boolean {
        val torrentManager = Injekt.get<TorrentServerManager>()
        if (!torrentManager.isAvailable()) return false

        val index = ep.extra?.get("fileId")?.toIntOrNull()
            ?: TorrentLinks.fileIndex(url)

        ani.dantotsu.addons.torrent.TorrentServerService.start()
        if (url.startsWith("magnet:", ignoreCase = true)) {
            launchIO {
                try {
                    torrentManager.startMagnetForStream(url, index)
                } catch (e: Exception) {
                    Injekt.get<CrashlyticsInterface>().logException(e)
                    Logger.log(e)
                }
            }
        }

        launchDefaultExoplayer(media)
        return true
    }

    private fun launchExternalMagnetPlayer(ep: Episode, video: Video) {
        try {
            externalPlayerResult.launch(exportMagnetIntent(ep, video))
        } catch (e: ActivityNotFoundException) {
            val amnis = "com.amnis"
            try {
                startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("market://details?id=$amnis")
                    )
                )
                dismissAllowingStateLoss()
            } catch (e: ActivityNotFoundException) {
                startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://play.google.com/store/apps/details?id=$amnis")
                    )
                )
            }
        }
    }

    private fun launchDefaultExoplayer(media: Media) {
        dismissAllowingStateLoss()
        if (launch == true) {
            stopAddingToList()
            val detailsAct = activity as? ani.dantotsu.media.MediaDetailsActivity
            if (detailsAct?.startCompactPlayback(media) == true) {
                return
            }
            val intent = Intent(activity, MpvPlayerActivity::class.java)
            MpvPlayerActivity.media = media
            MpvPlayerActivity.initialized = true
            startActivity(intent)
        } else {
            val epKey = media.anime?.selectedEpisode
            val targetEp = media.anime?.episodes?.getEpisode(epKey) ?: episode
            if (targetEp != null) {
                model.setEpisode(targetEp, "startExo no launch")
            }
        }
    }

    private fun stopAddingToList() {
        episode?.extractorCallback = null
        episode?.also {
            it.extractors = it.extractors?.toMutableList()
        }
    }

    private inner class ExtractorAdapter(private val onEpisodeDownloadHandler: EpisodeDownloadHandler? = null) :
        RecyclerView.Adapter<ExtractorAdapter.StreamViewHolder>() {
        val links = mutableListOf<VideoExtractor>()
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StreamViewHolder =
            parent.context.let { context ->
                // item_stream: each extractor's rows sat in one 16dp-rounded card with 8dp around it
                val density = context.resources.displayMetrics.density
                val recycler = RecyclerView(context).apply {
                    layoutManager = LinearLayoutManager(context)
                    isNestedScrollingEnabled = false
                }
                val card = androidx.cardview.widget.CardView(context).apply {
                    radius = 16 * density
                    addView(recycler)
                }
                val root = android.widget.FrameLayout(context).apply {
                    val pad = (8 * density).toInt()
                    setPadding(pad, pad, pad, pad)
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    addView(card)
                }
                StreamViewHolder(root, recycler)
            }

        override fun onBindViewHolder(holder: StreamViewHolder, position: Int) {
            val extractor = links.getOrNull(position) ?: return
            holder.recycler.adapter = VideoAdapter(extractor, onEpisodeDownloadHandler)
        }

        override fun getItemCount(): Int = links.size

        fun add(videoExtractor: VideoExtractor) {
            if (videoExtractor.videos.isNotEmpty()) {
                val existingIndex = links.indexOfFirst {
                    it.server.name == videoExtractor.server.name
                }
                if (existingIndex >= 0) {
                    links[existingIndex] = videoExtractor
                    notifyItemChanged(existingIndex)
                } else {
                    if (videoExtractor.isPreferred) {
                        // a list still at its top stays there, so the new first server is in view
                        // instead of hidden above under the fading edge
                        val atTop = ui.recycler?.canScrollVertically(-1) != true
                        links.add(0, videoExtractor)
                        notifyItemInserted(0)
                        if (atTop) ui.recycler?.scrollToPosition(0)
                    } else {
                        links.add(videoExtractor)
                        notifyItemInserted(links.size - 1)
                    }
                }
            }
        }

        fun addAll(extractors: List<VideoExtractor>?) {
            if (extractors == null) return
            val sorted = extractors.sortedByDescending { it.isPreferred }
            links.addAll(sorted)
            notifyItemRangeInserted(0, sorted.size)
        }

        fun performClick(position: Int) {
            try {
                val extractor = links[position]
                val currentEp = media?.anime?.episodes?.getEpisode(media?.anime?.selectedEpisode) ?: episode
                val epKey = media?.anime?.episodes?.getEpisodeKey(media?.anime?.selectedEpisode) ?: media?.anime?.selectedEpisode
                if (currentEp != null) {
                    currentEp.selectedExtractor = extractor.server.name
                    currentEp.selectedVideo = 0
                }
                if (epKey != null) {
                    media?.anime?.episodes?.get(epKey)?.selectedExtractor = extractor.server.name
                    media?.anime?.episodes?.get(epKey)?.selectedVideo = 0
                }
                startExoplayer(media!!)
            } catch (e: Exception) {
                Injekt.get<CrashlyticsInterface>().logException(e)
            }
        }

        private inner class StreamViewHolder(root: View, val recycler: RecyclerView) :
            RecyclerView.ViewHolder(root)
    }

    private inner class VideoAdapter(private val extractor: VideoExtractor,private val onEpisodeDownloadHandler: EpisodeDownloadHandler?) :
        RecyclerView.Adapter<ComposeItemHolder>() {
        private val rowCache = SourceRowViewModelCache()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ComposeItemHolder =
            ComposeItemHolder.create(parent, matchWidth = true)

        override fun onBindViewHolder(holder: ComposeItemHolder, position: Int) {
            val video = extractor.videos[position]
            val row = UrlRowData()
            bindVideoDetails(row, video)
            val showDownload = isDownloadMenu == true
            val showSub = extractor.subtitles.isNotEmpty()
            holder.show {
                UrlCard(
                    quality = row.quality, details = row.details, note = row.note, size = row.size,
                    showSub = showSub, showDownload = showDownload,
                    onClick = { onRowClick(holder.bindingAdapterPosition) },
                    onLongClick = { onRowLongClick(holder.bindingAdapterPosition) },
                    onSub = { onSubClick() },
                    onDownload = { onDownloadClick(holder.bindingAdapterPosition) },
                )
            }
        }

        private fun onSubClick() {
            val subtitles = extractor.subtitles
            if (subtitles.isNotEmpty()) showSubtitleDownloadDialog(subtitles) else snackString(R.string.no_subtitles_available)
        }

        private fun showSubtitleDownloadDialog(subtitles: List<Subtitle>) {
            val subtitleNames = subtitles.map { it.language }
            var subtitleToDownload: Subtitle? = null
            val currentEp = media?.anime?.episodes?.getEpisode(media?.anime?.selectedEpisode) ?: episode
            val epNumber = currentEp?.number ?: media?.anime?.selectedEpisode ?: "1"
            (activity ?: currActivity())?.customAlertDialog()?.apply {
                setTitle(R.string.download_subtitle)
                singleChoiceItems(subtitleNames.toTypedArray(), dismissOnSelect = false) { which ->
                    subtitleToDownload = subtitles[which]
                }
                setPosButton(R.string.download) {
                    scope.launch(Dispatchers.IO) {
                        val sub = subtitleToDownload ?: return@launch
                        val ctx = context ?: currContext() ?: return@launch
                        val m = media ?: return@launch
                        SubtitleDownloader.downloadSubtitle(
                            ctx,
                            sub.file.url,
                            DownloadedType(
                                m.mainName(),
                                epNumber,
                                MediaType.ANIME
                            )
                        )
                    }
                }
                setNegButton(R.string.cancel) {}
            }?.show()
        }

        private fun selectVideoForEpisode(position: Int): Episode? {
            val currentEp = media?.anime?.episodes?.getEpisode(media?.anime?.selectedEpisode) ?: episode
            val epKey = media?.anime?.episodes?.getEpisodeKey(media?.anime?.selectedEpisode) ?: media?.anime?.selectedEpisode
            if (currentEp != null) {
                currentEp.selectedExtractor = extractor.server.name
                currentEp.selectedVideo = position
            }
            if (epKey != null) {
                media?.anime?.episodes?.get(epKey)?.selectedExtractor = extractor.server.name
                media?.anime?.episodes?.get(epKey)?.selectedVideo = position
            }
            return currentEp
        }

        private fun onDownloadClick(position: Int) {
            run {
                val currentEp = selectVideoForEpisode(position)
                val manager = PrefManager.getVal<Int>(PrefName.DownloadManager)
                if (manager != 0 && onEpisodeDownloadHandler != null && currentEp != null) {
                    // Through the handler so every episode picked in the download menu is sent.
                    // Only 1DM takes subtitles and audio, so ADM skips the prompt.
                    if (manager == 2) {
                        onEpisodeDownloadHandler.onFinishingUserSelection(
                            extractor.server.name, mutableListOf(), mutableListOf()
                        )
                    } else {
                        promptSubtitlesAndAudioTracks()
                    }
                } else if (PrefManager.getVal<Int>(PrefName.DownloadManager) != 0) {
                    val act = activity ?: currActivity()
                    if (act != null && currentEp != null && media != null) {
                        download(
                            act,
                            currentEp,
                            media!!.userPreferredName
                        )
                    }
                } else {
                    handleDownloadAddonSelection(currentEp)
                }
            }
        }

        private fun handleDownloadAddonSelection(currentEp: Episode?) {
            val ep = currentEp ?: return
            val selectedVideo = if (extractor.videos.size > ep.selectedVideo) {
                extractor.videos[ep.selectedVideo]
            } else {
                extractor.videos.getOrNull(0)
            }

            val downloadAddonManager: DownloadAddonManager = Injekt.get()
            if (!downloadAddonManager.isAvailable()) {
                val ctx = context ?: currContext()
                ctx?.customAlertDialog()?.apply {
                    setTitle(R.string.download_addon_not_installed)
                    setMessage(R.string.would_you_like_to_install)
                    setPosButton(R.string.yes) {
                        ContextCompat.startActivity(
                            ctx,
                            Intent(ctx, SettingsAddonActivity::class.java),
                            null
                        )
                    }
                    setNegButton(R.string.no) {}
                    show()
                }
                dismissAllowingStateLoss()
                return
            }

            selectedVideo?.file?.url?.let { url ->
                if (url.startsWith("magnet:") || url.endsWith(".torrent")) {
                    val torrentManager = Injekt.get<TorrentServerManager>()
                    if (!torrentManager.isAvailable()) {
                        toast(R.string.torrent_addon_not_available)
                        return
                    }
                }
            }

            promptSubtitlesAndAudioTracks()
        }

        private fun promptSubtitlesAndAudioTracks() {
            val selectedSubtitles = mutableListOf<String>()
            val selectedAudioTracks = mutableListOf<String>()

            val onComplete = {
                onEpisodeDownloadHandler?.onFinishingUserSelection(
                    extractor.server.name,
                    selectedSubtitles,
                    selectedAudioTracks
                )
            }

            val onAudioPrompt = {
                promptAudioTracks(selectedAudioTracks) { onComplete.invoke() }
            }

            if (extractor.subtitles.isNotEmpty()) {
                promptSubtitles(selectedSubtitles, onAudioPrompt)
            } else {
                onAudioPrompt()
            }
        }

        private fun promptSubtitles(
            selectedSubtitles: MutableList<String>,
            onComplete: () -> Unit
        ) {
            val subtitles = extractor.subtitles
            val subtitleNamesArray = subtitles.map { it.language }.toTypedArray()
            val subLanguages = arrayOf(
                "Albanian", "Arabic", "Bosnian", "Bulgarian", "Chinese", "Croatian", "Czech", "Danish", "Dutch", "English",
                "Estonian", "Finnish", "French", "Georgian", "German", "Greek", "Hebrew", "Hindi", "Indonesian", "Irish",
                "Italian", "Japanese", "Korean", "Lithuanian", "Luxembourgish", "Macedonian", "Mongolian", "Norwegian",
                "Polish", "Portuguese", "Punjabi", "Romanian", "Russian", "Serbian", "Slovak", "Slovenian", "Spanish",
                "Turkish", "Ukrainian", "Urdu", "Vietnamese"
            )
            val prefLang = subLanguages.getOrNull(PrefManager.getVal<Int>(PrefName.SubLanguage)) ?: "English"
            val isPrefEnglish = prefLang.equals("English", ignoreCase = true)
            val hasPrefMatch = if (!isPrefEnglish) subtitleNamesArray.any { it.contains(prefLang, ignoreCase = true) } else false
            val englishRegex = Regex("""(?i)(?:^|[^a-zA-Z])(en|eng|english)(?:[^a-zA-Z]|$)""")

            val checkedItems = BooleanArray(subtitleNamesArray.size) { index ->
                val name = subtitleNamesArray[index]
                val isDefaultMatch = if (hasPrefMatch) {
                    name.contains(prefLang, ignoreCase = true)
                } else {
                    name.contains("English", true) || englishRegex.containsMatchIn(name) || subtitles.size == 1
                }
                if (isDefaultMatch) {
                    selectedSubtitles.add(subtitles[index].language)
                }
                isDefaultMatch
            }

            val currContext = currContext() ?: requireContext()
            currContext.customAlertDialog().apply {
                setTitle(R.string.download_subtitle)
                multiChoiceItems(subtitleNamesArray, checkedItems) {
                    it.forEachIndexed { index, isChecked ->
                        val subtitleName = subtitles[index].language
                        if (isChecked) {
                            if (!selectedSubtitles.contains(subtitleName)) selectedSubtitles.add(subtitleName)
                        } else {
                            selectedSubtitles.remove(subtitleName)
                        }
                    }
                }
                setPosButton(R.string.download) {
                    onComplete()
                }
                setNegButton(R.string.skip) {
                    selectedSubtitles.clear()
                    onComplete()
                }
                setNeutralButton(R.string.cancel) {
                    selectedSubtitles.clear()
                }
                show()
            }
        }

        private fun promptAudioTracks(
            selectedAudioTracks: MutableList<String>,
            onComplete: () -> Unit
        ) {
            val audioTracks = extractor.audioTracks.map { it.lang }
            if (audioTracks.isEmpty()) {
                onComplete()
                return
            }
            val audioNamesArray = audioTracks.toTypedArray()
            val checkedItems = BooleanArray(audioNamesArray.size) { false }
            val currContext = currContext() ?: requireContext()

            currContext.customAlertDialog().apply {
                setTitle(R.string.download_audio_tracks)
                multiChoiceItems(audioNamesArray, checkedItems) {
                    it.forEachIndexed { index, isChecked ->
                        val audioName = extractor.audioTracks[index].lang
                        if (isChecked) {
                            selectedAudioTracks.add(audioName)
                        } else {
                            selectedAudioTracks.remove(audioName)
                        }
                    }
                }
                setPosButton(R.string.download) {
                    onComplete()
                }
                setNegButton(R.string.skip) {
                    selectedAudioTracks.clear()
                    onComplete()
                }
                setNeutralButton(R.string.cancel) {
                    selectedAudioTracks.clear()
                }
                show()
            }
        }

        private fun bindVideoDetails(binding: UrlRowData, video: Video) {
            if (video.format == VideoType.CONTAINER && video.size != null) {
                val formattedSize = if (video.size == 0.0) {
                    getString(R.string.size_unknown)
                } else {
                    DecimalFormat("#.##").format(video.size ?: 0)
                }
                val prefix = if (video.extraNote != null) " : " else ""
                binding.size = getString(R.string.mb_size, "$prefix$formattedSize")
            }
            val isPref = video.preferred || extractor.isPreferred
            // CONTAINER is the plain-file default, not worth a line on every card
            val note = listOfNotNull(
                video.format.name.takeIf { video.format != VideoType.CONTAINER },
                "Preferred".takeIf { isPref }
            ).joinToString(" • ")
            binding.note = note
            val hoster = video.hoster ?: extractor.server.hoster
            val cleanServerName = if (hoster != null && extractor.server.name.startsWith("$hoster - ")) {
                extractor.server.name.removePrefix("$hoster - ")
            } else {
                extractor.server.name
            }
            val label = if (hoster != null && cleanServerName.isNotBlank() && cleanServerName != hoster) {
                "$hoster • $cleanServerName"
            } else {
                extractor.server.name
            }
            if (bindReleaseRow(binding, video)) return
            // multi-line names (release, stats, languages) read better below a short bold first line
            val lines = label.lines().map { it.trim() }.filter { it.isNotEmpty() }
            binding.quality = lines.firstOrNull() ?: label
            binding.details = lines.drop(1).joinToString("\n")
        }

        /**
         * Torrent-style rows (release name plus emoji-tagged seeders / size / source lines)
         * shown as parsed fields: release group (or the clean title) on top, then the clean
         * title, the tags (quality, languages, audio, codec) and seeders · size · source.
         * Returns false for plain stream rows, which keep the label as sent.
         */
        private fun bindReleaseRow(binding: UrlRowData, video: Video): Boolean {
            val name = extractor.server.name
            val row = runCatching {
                rowCache.getOrBuild(SourceRowViewModelCache.rowKey(name, video.format.name, video.file.url)) {
                    SourceRowSummarizer.build(
                        displayLabel = name,
                        qualityText = name,
                        format = video.format,
                        url = video.file.url,
                    )
                }
            }.getOrNull() ?: return false
            if (row.presentation != SourcePresentationKind.RELEASE) return false
            val header = row.header?.takeIf { it.isNotBlank() } ?: return false
            binding.quality = header
            binding.details = releaseDetailLines(row, header).joinToString("\n")
            return true
        }

        private fun releaseDetailLines(row: SourceRowViewModel, header: String): List<String> {
            val title = row.cleanSubtitle?.takeIf { it.isNotBlank() } ?: row.subtitle
            val tags = row.pills.joinToString(" · ") { it.text }
            val meta = row.meta.filter { it.icon != SourceMetaIcon.TRACK }.joinToString(" · ") { it.text }
            return listOfNotNull(title?.takeIf { it != header }, tags, meta).filter { it.isNotBlank() }
        }

        override fun getItemCount(): Int = extractor.videos.size

        private fun onRowClick(position: Int) {
            if (isDownloadMenu == true) {
                onDownloadClick(position)
                return
            }
            tryWith(true) {
                val currentEp = media?.anime?.episodes?.getEpisode(media?.anime?.selectedEpisode) ?: episode
                val epKey = media?.anime?.episodes?.getEpisodeKey(media?.anime?.selectedEpisode) ?: media?.anime?.selectedEpisode
                if (currentEp != null) {
                    currentEp.selectedExtractor = extractor.server.name
                    currentEp.selectedVideo = position
                }
                if (epKey != null) {
                    media?.anime?.episodes?.get(epKey)?.selectedExtractor = extractor.server.name
                    media?.anime?.episodes?.get(epKey)?.selectedVideo = position
                }
                // the box as it is now, not as it was when the sheet opened
                if (ui.makeDefaultChecked) {
                    media!!.selected!!.server = extractor.server.name
                    media!!.selected!!.video = position
                    model.saveSelected(media!!.id, media!!.selected!!)
                }
                Log.d("AnimeDownloader", "Should start the player")
                startExoplayer(media!!)
            }
        }

        private fun onRowLongClick(position: Int) {
            val video = extractor.videos.getOrNull(position) ?: return
            if (video.file.url.startsWith("okhttp://", ignoreCase = true)) {
                ani.dantotsu.snackString(R.string.ext_stream_external_unsupported)
                return
            }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                if (video.file.url.startsWith("magnet:", ignoreCase = true)) {
                    data = Uri.parse(video.file.url)
                } else {
                    setDataAndType(Uri.parse(video.file.url), "video/*")
                }
                putVideoHeaders(video)
            }
            copyToClipboard(video.file.url, true)
            dismissAllowingStateLoss()
            startActivity(Intent.createChooser(intent, "Open Video in :"))
        }
    }

    private class UrlRowData(
        var quality: String = "",
        var details: String = "",
        var note: String = "",
        var size: String? = null,
    )

    companion object {
        fun newInstance(
            server: String? = null,
            la: Boolean = true,
            prev: String? = null,
            isDownload: Boolean,
            episodes: ArrayList<String>
        ): SelectorDialogFragment =
            SelectorDialogFragment().apply {
                arguments = Bundle().apply {
                    putString("server", server)
                    putBoolean("launch", la)
                    putString("prev", prev)
                    putBoolean("isDownload", isDownload)
                    putStringArrayList("episodes", episodes)
                }
            }
    }

    override fun onSaveInstanceState(outState: Bundle) {}

    override fun onDismiss(dialog: DialogInterface) {
        if (launch == false) {
            activity?.hideSystemBarsExtendView()
            model.epChanged.postValue(true)
            if (prevEpisode != null) {
                media?.anime?.selectedEpisode = prevEpisode
                model.setEpisode(media?.anime?.episodes?.get(prevEpisode) ?: return, "prevEp")
            }
        }
        super.onDismiss(dialog)
    }

}
