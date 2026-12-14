package ani.dantotsu.offline

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AlphaAnimation
import android.view.animation.LayoutAnimationController
import android.widget.AbsListView
import android.widget.AutoCompleteTextView
import android.widget.GridView
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.marginBottom
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.source.model.SManga
import ani.dantotsu.R
import ani.dantotsu.bottomBarOrNull
import ani.dantotsu.download.anime.OfflineAnimeAdapter
import ani.dantotsu.download.anime.OfflineAnimeModel
import ani.dantotsu.download.anime.OfflineAnimeSearchListener
import ani.dantotsu.getThemeColor
import ani.dantotsu.initActivity
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.media.Selected
import ani.dantotsu.navBarHeight
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.parsers.MangaSources
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.toast
import ani.dantotsu.util.Logger
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.source.local.entries.anime.LocalAnimeSource
import tachiyomi.source.local.entries.manga.LocalMangaSource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class LocalFragment : Fragment(), OfflineAnimeSearchListener {

    private val localAnimeSource by lazy { LocalAnimeSource(Injekt.get<Application>()) }
    private val localMangaSource by lazy { LocalMangaSource(Injekt.get<Application>()) }
    private var downloads: List<OfflineAnimeModel> = listOf()
    
    private lateinit var gridView: GridView
    private lateinit var adapter: OfflineAnimeAdapter
    private lateinit var total: OfflineLabel
    private lateinit var host: OfflinePageHost
    private lateinit var noAnimeText: OfflineLabel
    private var scanJob: Job = Job()

    enum class LocalMediaType { ANIME, MANGA, NOVEL }
    private var currentMode = LocalMediaType.ANIME
    private val localNovelSource by lazy { tachiyomi.source.local.entries.novel.LocalNovelSource(Injekt.get<Application>()) }

    // SAF folder
    private val folderPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            requireContext().contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            val docFile = androidx.documentfile.provider.DocumentFile.fromTreeUri(requireContext(), uri)
            var localDir = docFile?.findFile("local")
            if (localDir == null) {
                localDir = docFile?.createDirectory("local")
            }
            localDir?.findFile("anime") ?: localDir?.createDirectory("anime")
            localDir?.findFile("manga") ?: localDir?.createDirectory("manga")
            localDir?.findFile("novel") ?: localDir?.createDirectory("novel")
            localDir?.findFile(".nomedia") ?: localDir?.createFile("", ".nomedia")
            
            PrefManager.setVal(PrefName.LocalDir, uri.toString())
            snackString("Master 'local' folder selected/created! Place anime, manga, and novels in their respective subfolders and refresh.")
            scanLocal()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        host = OfflinePageHost(
            requireContext(), when (currentMode) {
                LocalMediaType.ANIME -> "Local Anime"
                LocalMediaType.MANGA -> "Local Manga"
                LocalMediaType.NOVEL -> "Local Novel"
            }, R.drawable.ic_round_source_24, listOf("ANIME", "MANGA", "NOVEL"),
            LocalMediaType.values().indexOf(currentMode),
        )
        val page = host
        total = page.total
        noAnimeText = page.empty
        if (!(PrefManager.getVal(PrefName.ImmersiveMode) as Boolean)) {
            page.view.rootView.fitsSystemWindows = true
        }
        page.onAvatar = { folderPickerLauncher.launch(null) }
        page.onSearch = { onSearchQuery(it) }
        page.onTab = { i ->
            val mode = LocalMediaType.values()[i]
            if (mode != currentMode) {
                currentMode = mode
                page.hint = when (mode) {
                    LocalMediaType.ANIME -> "Local Anime"
                    LocalMediaType.MANGA -> "Local Manga"
                    LocalMediaType.NOVEL -> "Local Novel"
                }
                scanLocal()
            }
        }
        page.onStyle = {
            PrefManager.setVal(PrefName.OfflineView, it)
            gridView.visibility = View.GONE
            gridView = page.gridFor(it)
            adapter.notifyNewGrid()
            grid()
        }
        gridView = page.gridFor(page.style)
        page.refresh.setOnChildScrollUpCallback { _, _ -> gridView.canScrollVertically(-1) }
        page.refresh.setOnRefreshListener {
            animeDownloadsCache = null
            mangaDownloadsCache = null
            novelDownloadsCache = null
            scanLocal()
            page.refresh.isRefreshing = false
        }

        grid()
        return page.view
    }

    private fun grid() {
        gridView.visibility = View.VISIBLE
        val fadeIn = AlphaAnimation(0f, 1f)
        fadeIn.duration = 300
        gridView.layoutAnimation = LayoutAnimationController(fadeIn)
        adapter = OfflineAnimeAdapter(requireContext(), downloads, this)
        scanLocal()
        gridView.adapter = adapter
        gridView.scheduleLayoutAnimation()
        gridView.setOnItemClickListener { _, _, position, _ ->
            val item = adapter.getItem(position) as OfflineAnimeModel
            lifecycleScope.launch {
                val media = when (currentMode) {
                    LocalMediaType.ANIME -> createMediaFromLocalAnime(item)
                    LocalMediaType.MANGA -> createMediaFromLocalManga(item)
                    LocalMediaType.NOVEL -> createMediaFromLocalNovel(item)
                }
                MediaDetailsActivity.mediaSingleton = media
                ContextCompat.startActivity(
                    requireActivity(),
                    Intent(requireContext(), MediaDetailsActivity::class.java)
                        .putExtra("download", true),
                    null
                )
            }
        }
    }

    override fun onSearchQuery(query: String) {
        adapter.onSearchQuery(query)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val scrollTop = host
        scrollTop.onScrollTop = {
            gridView.smoothScrollToPositionFromTop(0, 0)
        }

        gridView.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView, scrollState: Int) {}
            override fun onScroll(
                view: AbsListView,
                firstVisibleItem: Int,
                visibleItemCount: Int,
                totalItemCount: Int
            ) {
                val first = view.getChildAt(0)
                val visibility = first != null && first.top < 0
                scrollTop.scrollTopOffset =
                    -(navBarHeight + (bottomBarOrNull?.height ?: 0) + (bottomBarOrNull?.marginBottom ?: 0)).toFloat()
                scrollTop.scrollTopShown = visibility
            }
        })
        initActivity(requireActivity())
    }

    override fun onResume() {
        super.onResume()
        scanLocal()
    }

    override fun onPause() {
        super.onPause()
        downloads = listOf()
    }

    override fun onDestroy() {
        super.onDestroy()
        downloads = listOf()
    }

    override fun onStop() {
        super.onStop()
        downloads = listOf()
    }

    private fun updateEmptyState() {
        when (currentMode) {
            LocalMediaType.ANIME -> {
                val dirSet = PrefManager.getVal<String>(PrefName.LocalDir).isNotBlank()
                if (!dirSet) {
                    noAnimeText.text = "Tap the folder icon to select your local anime folder"
                    noAnimeText.visibility = View.VISIBLE
                    total.text = "Local Anime"
                } else if (downloads.isEmpty()) {
                    noAnimeText.text = "No local anime found in selected folder"
                    noAnimeText.visibility = View.VISIBLE
                    total.text = "Local Anime (0)"
                } else {
                    noAnimeText.visibility = View.GONE
                    total.text = "Local Anime (${downloads.size})"
                }
            }
            LocalMediaType.MANGA -> {
                val dirSet = PrefManager.getVal<String>(PrefName.LocalDir).isNotBlank()
                if (!dirSet) {
                    noAnimeText.text = "Tap the folder icon to select your local manga folder"
                    noAnimeText.visibility = View.VISIBLE
                    total.text = "Local Manga"
                } else if (downloads.isEmpty()) {
                    noAnimeText.text = "No local manga found in selected folder"
                    noAnimeText.visibility = View.VISIBLE
                    total.text = "Local Manga (0)"
                } else {
                    noAnimeText.visibility = View.GONE
                    total.text = "Local Manga (${downloads.size})"
                }
            }
            LocalMediaType.NOVEL -> {
                val dirSet = PrefManager.getVal<String>(PrefName.LocalDir).isNotBlank()
                if (!dirSet) {
                    noAnimeText.text = "Tap the folder icon to select your local novel folder"
                    noAnimeText.visibility = View.VISIBLE
                    total.text = "Local Novel"
                } else if (downloads.isEmpty()) {
                    noAnimeText.text = "No local novels found in selected folder"
                    noAnimeText.visibility = View.VISIBLE
                    total.text = "Local Novel (0)"
                } else {
                    noAnimeText.visibility = View.GONE
                    total.text = "Local Novel (${downloads.size})"
                }
            }
        }
    }

    private fun scanLocal() {
        when (currentMode) {
            LocalMediaType.ANIME -> scanLocalAnime()
            LocalMediaType.MANGA -> scanLocalManga()
            LocalMediaType.NOVEL -> scanLocalNovel()
        }
    }

    private fun scanLocalAnime() {
        if (animeDownloadsCache != null) {
            downloads = animeDownloadsCache!!
            adapter.setItems(downloads)
            updateEmptyState()
            return
        }

        downloads = listOf()
        adapter.setItems(downloads)
        noAnimeText.visibility = View.GONE
        total.text = "Local Anime (Scanning...)"
        if (scanJob.isActive) {
            scanJob.cancel()
        }
        scanJob = Job()
        CoroutineScope(Dispatchers.IO + scanJob).launch {
            try {
                val animesPage = try { localAnimeSource.getPopularAnime(1) } catch (e: Exception) { null }
                val localItems = animesPage?.animes?.map { sAnime ->
                    val details = localAnimeSource.getAnimeDetails(sAnime)
                    val episodes = localAnimeSource.getEpisodeList(sAnime)

                    val title = details.title
                    val totalEps = episodes.size.toString()

                    val cachedCover = ani.dantotsu.settings.saving.PrefManager
                        .getCustomVal<String>("local_cover_${title}", "")
                        .takeIf { s -> s.isNotEmpty() && s != "null" }
                    val cachedBanner = ani.dantotsu.settings.saving.PrefManager
                        .getCustomVal<String>("local_banner_${title}", "")
                        .takeIf { s -> s.isNotEmpty() && s != "null" }

                    val coverUri = if (cachedCover != null) {
                        Uri.parse(cachedCover)
                    } else {
                        details.thumbnail_url?.let { Uri.parse(it) }
                    }
                    val bannerUri = if (cachedBanner != null) {
                        Uri.parse(cachedBanner)
                    } else {
                        null
                    }

                    OfflineAnimeModel(
                        title = title,
                        folderName = sAnime.url,
                        score = "0",
                        totalEpisode = totalEps,
                        totalEpisodeList = totalEps,
                        watchedEpisode = "~",
                        type = "local",
                        episodes = " Episodes",
                        isOngoing = false,
                        isUserScored = false,
                        image = coverUri,
                        banner = bannerUri,
                        description = details.description,
                        genres = details.genre,
                        status = when (details.status) {
                            SAnime.ONGOING -> "RELEASING"
                            SAnime.COMPLETED -> "FINISHED"
                            SAnime.CANCELLED -> "CANCELLED"
                            SAnime.ON_HIATUS -> "HIATUS"
                            SAnime.UPCOMING -> "NOT_YET_RELEASED"
                            else -> "UNKNOWN"
                        },
                        author = details.author ?: details.artist
                    )
                } ?: emptyList()

                val appDownloadsManager = ani.dantotsu.download.DownloadsManager(requireContext())
                val appDownloadedAnime = appDownloadsManager.animeDownloadedTypes
                    .groupBy { it.titleName }
                    .map { (title, eps) ->
                        val firstEp = eps.firstOrNull()
                        val totalEps = eps.size.toString()
                        val cachedCover = ani.dantotsu.settings.saving.PrefManager
                            .getCustomVal<String>("local_cover_${title}", "")
                            .takeIf { s -> s.isNotEmpty() && s != "null" }
                        val coverUri = if (cachedCover != null) Uri.parse(cachedCover) else null

                        OfflineAnimeModel(
                            title = title,
                            folderName = title,
                            score = "0",
                            totalEpisode = totalEps,
                            totalEpisodeList = totalEps,
                            watchedEpisode = "~",
                            type = "downloaded",
                            episodes = " Episodes",
                            isOngoing = false,
                            isUserScored = false,
                            image = coverUri,
                            banner = null
                        )
                    }

                val merged = (appDownloadedAnime + localItems).distinctBy { it.title.trim().lowercase() }
                downloads = merged
                animeDownloadsCache = merged
                withContext(Dispatchers.Main) {
                    adapter.setItems(downloads)
                    updateEmptyState()
                }
            } catch (e: Exception) {
                Logger.log("Error scanning local anime: ${e.message}")
                Logger.log(e)
                withContext(Dispatchers.Main) {
                    updateEmptyState()
                }
            }
        }
    }

    private fun scanLocalManga() {
        if (mangaDownloadsCache != null) {
            downloads = mangaDownloadsCache!!
            adapter.setItems(downloads)
            updateEmptyState()
            return
        }

        downloads = listOf()
        adapter.setItems(downloads)
        noAnimeText.visibility = View.GONE
        total.text = "Local Manga (Scanning...)"
        if (scanJob.isActive) {
            scanJob.cancel()
        }
        scanJob = Job()
        CoroutineScope(Dispatchers.IO + scanJob).launch {
            try {
                val mangasPage = try { localMangaSource.getPopularManga(1) } catch (e: Exception) { null }
                val localItems = mangasPage?.mangas?.map { sManga ->
                    val details = localMangaSource.getMangaDetails(sManga)
                    val chapters = localMangaSource.getChapterList(sManga)
                    createLocalOfflineModel(sManga, details, chapters.size, " Chapters")
                } ?: emptyList()

                val appDownloadsManager = ani.dantotsu.download.DownloadsManager(requireContext())
                val appDownloadedManga = appDownloadsManager.mangaDownloadedTypes
                    .groupBy { it.titleName }
                    .map { (title, chaps) ->
                        val totalChaps = chaps.size.toString()
                        val cachedCover = ani.dantotsu.settings.saving.PrefManager
                            .getCustomVal<String>("local_cover_${title}", "")
                            .takeIf { s -> s.isNotEmpty() && s != "null" }
                        val coverUri = if (cachedCover != null) Uri.parse(cachedCover) else null

                        OfflineAnimeModel(
                            title = title,
                            folderName = title,
                            score = "0",
                            totalEpisode = totalChaps,
                            totalEpisodeList = totalChaps,
                            watchedEpisode = "~",
                            type = "downloaded",
                            episodes = " Chapters",
                            isOngoing = false,
                            isUserScored = false,
                            image = coverUri,
                            banner = null
                        )
                    }

                val merged = (appDownloadedManga + localItems).distinctBy { it.title.trim().lowercase() }
                downloads = merged
                mangaDownloadsCache = merged
                withContext(Dispatchers.Main) {
                    adapter.setItems(downloads)
                    updateEmptyState()
                }
            } catch (e: Exception) {
                Logger.log("Error scanning local manga: ${e.message}")
                Logger.log(e)
                withContext(Dispatchers.Main) {
                    updateEmptyState()
                }
            }
        }
    }

    private fun createMediaFromLocalAnime(item: OfflineAnimeModel): Media {
        val localSourceIndex = AnimeSources.list.indexOfFirst { it.name == "Local" }
            .takeIf { it >= 0 } ?: 0

        return Media(
            id = 0,
            name = item.title,
            nameRomaji = item.title,
            userPreferredName = item.title,
            isAdult = false,
            description = item.description,
            status = item.status ?: "UNKNOWN",
            genres = item.genres?.split(",")?.map { it.trim() } as? ArrayList<String> ?: arrayListOf(),
            anime = ani.dantotsu.media.anime.Anime(
                totalEpisodes = item.totalEpisode.toIntOrNull()
            ),
        ).also {
            it.format = "LOCAL"
            it.folderName = item.folderName
            it.cover = ani.dantotsu.settings.saving.PrefManager.getCustomVal<String>("local_cover_${item.title}", "")
                .takeIf { s -> s.isNotEmpty() && s != "null" } ?: item.image?.toString()
            it.banner = ani.dantotsu.settings.saving.PrefManager.getCustomVal<String>("local_banner_${item.title}", "")
                .takeIf { s -> s.isNotEmpty() && s != "null" } ?: item.banner?.toString()
            it.selected = Selected(
                sourceIndex = localSourceIndex,
                server = "Local"
            )
        }
    }

    private fun createMediaFromLocalManga(item: OfflineAnimeModel): Media {
        val localSourceIndex = MangaSources.list.indexOfFirst { it.name == "Local" }
            .takeIf { it >= 0 } ?: 0

        return Media(
            id = 0,
            name = item.title,
            nameRomaji = item.title,
            userPreferredName = item.title,
            isAdult = false,
            description = item.description,
            status = item.status ?: "UNKNOWN",
            genres = item.genres?.split(",")?.map { it.trim() } as? ArrayList<String> ?: arrayListOf(),
            manga = ani.dantotsu.media.manga.Manga(
                totalChapters = item.totalEpisode.toIntOrNull()
            ),
        ).also {
            it.format = "LOCAL"
            it.folderName = item.folderName
            it.cover = ani.dantotsu.settings.saving.PrefManager.getCustomVal<String>("local_cover_${item.title}", "")
                .takeIf { s -> s.isNotEmpty() && s != "null" } ?: item.image?.toString()
            it.banner = ani.dantotsu.settings.saving.PrefManager.getCustomVal<String>("local_banner_${item.title}", "")
                .takeIf { s -> s.isNotEmpty() && s != "null" } ?: item.banner?.toString()
            it.selected = Selected(
                sourceIndex = localSourceIndex,
                server = "Local"
            )
        }
    }

    private fun scanLocalNovel() {
        if (novelDownloadsCache != null) {
            downloads = novelDownloadsCache!!
            adapter.setItems(downloads)
            updateEmptyState()
            return
        }

        downloads = listOf()
        adapter.setItems(downloads)
        noAnimeText.visibility = View.GONE
        total.text = "Local Novel (Scanning...)"
        if (scanJob.isActive) {
            scanJob.cancel()
        }
        scanJob = Job()
        CoroutineScope(Dispatchers.IO + scanJob).launch {
            try {
                val mangasPage = localNovelSource.getPopularManga(1)
                val newDownloads = mangasPage.mangas.map { sManga ->
                    val details = localNovelSource.getMangaDetails(sManga)
                    val chapters = localNovelSource.getChapterList(sManga)
                    createLocalOfflineModel(sManga, details, chapters.size, " Volumes")
                }
                downloads = newDownloads
                novelDownloadsCache = newDownloads
                withContext(Dispatchers.Main) {
                    adapter.setItems(downloads)
                    updateEmptyState()
                }
            } catch (e: Exception) {
                Logger.log("Error scanning local novel: ${e.message}")
                Logger.log(e)
                withContext(Dispatchers.Main) {
                    updateEmptyState()
                }
            }
        }
    }

    private fun createMediaFromLocalNovel(item: OfflineAnimeModel): Media {
        val localSourceIndex = ani.dantotsu.parsers.NovelSources.list.indexOfFirst { it.name == "Local" }
            .takeIf { it >= 0 } ?: 0

        return Media(
            id = 0,
            name = item.title,
            nameRomaji = item.title,
            userPreferredName = item.title,
            isAdult = false,
            description = item.description,
            status = item.status ?: "UNKNOWN",
            genres = item.genres?.split(",")?.map { it.trim() } as? ArrayList<String> ?: arrayListOf(),
            anime = null,
            manga = ani.dantotsu.media.manga.Manga(
                totalChapters = item.totalEpisode.toIntOrNull()
            )
        ).also {
            it.format = "LOCAL_NOVEL" 
            it.folderName = item.folderName
            it.cover = ani.dantotsu.settings.saving.PrefManager.getCustomVal<String>("local_cover_${item.title}", "")
                .takeIf { s -> s.isNotEmpty() && s != "null" } ?: item.image?.toString()
            it.banner = ani.dantotsu.settings.saving.PrefManager.getCustomVal<String>("local_banner_${item.title}", "")
                .takeIf { s -> s.isNotEmpty() && s != "null" } ?: item.banner?.toString()
            it.selected = Selected(
                sourceIndex = localSourceIndex,
                server = "Local"
            )
        }
    }

    companion object {
       // cache to memory 
        var animeDownloadsCache: List<OfflineAnimeModel>? = null
        var mangaDownloadsCache: List<OfflineAnimeModel>? = null
        var novelDownloadsCache: List<OfflineAnimeModel>? = null
    }
    private fun createLocalOfflineModel(
        sManga: SManga,
        details: SManga,
        chaptersCount: Int,
        episodesSuffix: String
    ): OfflineAnimeModel {
        val title = details.title
        val totalChaps = chaptersCount.toString()

        val cachedCover = ani.dantotsu.settings.saving.PrefManager
            .getCustomVal<String>("local_cover_${title}", "")
            .takeIf { s -> s.isNotEmpty() && s != "null" }
        val cachedBanner = ani.dantotsu.settings.saving.PrefManager
            .getCustomVal<String>("local_banner_${title}", "")
            .takeIf { s -> s.isNotEmpty() && s != "null" }

        val coverUri = if (cachedCover != null) {
            Uri.parse(cachedCover)
        } else {
            details.thumbnail_url?.let { Uri.parse(it) }
        }
        val bannerUri = if (cachedBanner != null) {
            Uri.parse(cachedBanner)
        } else {
            null
        }

        return OfflineAnimeModel(
            title = title,
            folderName = sManga.url,
            score = "0",
            totalEpisode = totalChaps,
            totalEpisodeList = totalChaps,
            watchedEpisode = "~",
            type = "local",
            episodes = episodesSuffix,
            isOngoing = false,
            isUserScored = false,
            image = coverUri,
            banner = bannerUri,
            description = details.description,
            genres = details.genre,
            status = when (details.status) {
                SManga.ONGOING -> "RELEASING"
                SManga.COMPLETED -> "FINISHED"
                SManga.CANCELLED -> "CANCELLED"
                SManga.ON_HIATUS -> "HIATUS"
                else -> "UNKNOWN"
            },
            author = details.author ?: details.artist
        )
    }
}
