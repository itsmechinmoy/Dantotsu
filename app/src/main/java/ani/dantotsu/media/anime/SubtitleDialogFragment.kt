package ani.dantotsu.media.anime

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.R
import ani.dantotsu.connections.subtitles.OpenSubRestItem
import ani.dantotsu.connections.subtitles.OpenSubtitlesRestApi
import ani.dantotsu.connections.subtitles.StremioSub
import ani.dantotsu.connections.subtitles.StremioSubtitles
import ani.dantotsu.connections.subtitles.SubSourceSub
import ani.dantotsu.connections.subtitles.SubSourceSubtitles
import ani.dantotsu.connections.subtitles.WyzieSub
import ani.dantotsu.connections.subtitles.WyzieSubtitles
import ani.dantotsu.getThemeColor
import ani.dantotsu.media.EpisodeMapper
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.anime.mpv.SubtitleTrack
import ani.dantotsu.media.anime.player.PlayerSubtitleManager
import ani.dantotsu.others.IdMappers
import ani.dantotsu.parsers.Subtitle
import ani.dantotsu.parsers.SubtitleType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class SubtitleDialogFragment : ComposeBottomSheetFragment() {

    override val opensOverImmersiveScreen = true

    // Models for subtitle list items
    object NoneSubtitleOption
    data class ActiveOnlineSubtitle(val title: String, val provider: String, val idOrUrl: String, val format: String? = null)
    data class OtherServerSubtitle(val serverName: String, val subtitle: Subtitle, val suffix: String = "")
    data class EmbeddedSubtitleTrack(val track: SubtitleTrack, val flatIndex: Int = 0)
    enum class TabType { SERVER, ONLINE, LOCAL }

    private companion object {
        /** Track titles PlayerSubtitleManager gives subtitles it loads from a file. */
        const val ONLINE_TRACK_PREFIX = "Online: "
        const val LOCAL_TRACK_PREFIX = "Local: "
    }

    private val ui = SubtitleSheetUi()
    val model: MediaDetailsViewModel by activityViewModels()

    private lateinit var episode: Episode
    private var currentSeasonEpisode: EpisodeMapper.SeasonEpisode? = null
    private var searchJob: Job? = null

    // Tab state: 0 = Subtitles, 1 = Online, 2 = Local, 3 = Sync
    private var currentTab = 0

    // Filter states for online tab
    private var selectedProviderFilter = "All"
    private var selectedLanguageFilter = "All"
    private var currentOnlineResults: List<Any> = emptyList()

    private fun mapLanguageCode(isoCode: String): String = when (isoCode.lowercase(Locale.ROOT)) {
        "eng", "en", "en-us", "en-gb" -> "English"
        "spa", "es", "es-es", "es-419", "es-la" -> "Spanish"
        "fra", "fr", "fr-fr" -> "French"
        "deu", "de", "de-de" -> "German"
        "ita", "it", "it-it" -> "Italian"
        "por", "pt", "pt-br", "pt-pt" -> "Portuguese"
        "rus", "ru", "ru-ru" -> "Russian"
        "jpn", "ja", "ja-jp" -> "Japanese"
        "zho", "chi", "zh", "zh-cn", "zh-tw" -> "Chinese"
        "ara", "ar", "ar-me", "ar-sa" -> "Arabic"
        "hin", "hi" -> "Hindi"
        "kor", "ko", "ko-kr" -> "Korean"
        "pol", "pl", "pl-pl" -> "Polish"
        "tur", "tr", "tr-tr" -> "Turkish"
        "hun", "hu" -> "Hungarian"
        "ron", "ro", "ro-ro" -> "Romanian"
        "ell", "el", "el-gr" -> "Greek"
        "cze", "cs" -> "Czech"
        "swe", "sv", "sv-se" -> "Swedish"
        "dan", "da" -> "Danish"
        "fin", "fi" -> "Finnish"
        "nor", "no" -> "Norwegian"
        "nld", "nl" -> "Dutch"
        "tha", "th" -> "Thai"
        "vie", "vi" -> "Vietnamese"
        "ind", "id" -> "Indonesian"
        "ukr", "uk", "uk-uk" -> "Ukrainian"
        "heb", "he", "he-il" -> "Hebrew"
        "bul", "bg" -> "Bulgarian"
        "hrv", "hr" -> "Croatian"
        "slk", "sk" -> "Slovak"
        "slv", "sl" -> "Slovenian"
        "mon", "mn" -> "Mongolian"
        "srp", "sr" -> "Serbian"
        else -> isoCode
    }

    private fun matchesLanguage(langText: String, filterLanguage: String): Boolean {
        if (filterLanguage.equals("All", ignoreCase = true)) return true
        val mapped = mapLanguageCode(langText)
        if (mapped.contains(filterLanguage, ignoreCase = true)) return true
        if (langText.contains(filterLanguage, ignoreCase = true)) return true

        val matchCodes = when (filterLanguage.lowercase(Locale.ROOT)) {
            "english" -> listOf("eng", "en", "en-us", "en-gb")
            "spanish" -> listOf("spa", "es", "es-es", "es-419", "es-la")
            "french" -> listOf("fra", "fre", "fr", "fr-fr")
            "german" -> listOf("deu", "ger", "de", "de-de")
            "portuguese" -> listOf("por", "pt", "pt-br", "pt-pt")
            "arabic" -> listOf("ara", "ar", "ar-me", "ar-sa")
            "russian" -> listOf("rus", "ru", "ru-ru")
            "japanese" -> listOf("jpn", "ja", "ja-jp")
            "chinese" -> listOf("zho", "chi", "zh", "zh-cn", "zh-tw")
            "hindi" -> listOf("hin", "hi")
            "korean" -> listOf("kor", "ko", "ko-kr")
            "polish" -> listOf("pol", "pl")
            "turkish" -> listOf("tur", "tr")
            "indonesian" -> listOf("ind", "id")
            "vietnamese" -> listOf("vie", "vi")
            "thai" -> listOf("tha", "th")
            "italian" -> listOf("ita", "it")
            else -> listOf(filterLanguage.lowercase(Locale.ROOT))
        }
        val lower = langText.lowercase(Locale.ROOT)
        return matchCodes.any { lower.contains(it) }
    }

    @androidx.compose.runtime.Composable
    override fun Content() {
        SubtitleSheet(ui)
    }

    override fun onStart() {
        super.onStart()
        dialog?.let { dlg ->
            val bottomSheet = dlg.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            if (bottomSheet != null) {
                val behavior = BottomSheetBehavior.from(bottomSheet)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        ui.translateText = getString(R.string.translate_subtitle)
        setupTabNavigation()
        setupOnlineSearchControls()
        setupLocalControls()
        setupSyncControls()
        setupTranslateButton()

        ui.onClose = { dismiss() }

        model.getMedia().observe(viewLifecycleOwner) { media ->
            val anime = media?.anime ?: return@observe
            val eps = anime.episodes ?: return@observe
            val selectedEpisode = anime.selectedEpisode ?: "1"
            val ep = eps.getEpisode(selectedEpisode) ?: return@observe
            episode = ep

            val actualEpisodeNum = MediaNameAdapter.findEpisodeNumber(ep.number)?.toInt()
                ?: ep.number.filter { it.isDigit() }.toIntOrNull()
                ?: selectedEpisode.toIntOrNull()
                ?: 1
            val episodeId = "${media.id}-${episode.number}"

            // Pre-fill search input
            val animeTitleText = media.userPreferredName
            if (ui.query.isBlank()) {
                ui.query = "$animeTitleText Episode $actualEpisodeNum"
            }

            updateActiveSubtitleBadge()
            loadSubtitlesTab(episodeId)
            loadLocalTab(episodeId)

            // Online cached results check
            val cachedOnline = model.getFetchedSubtitles(episodeId)
            if (cachedOnline != null && cachedOnline.isNotEmpty()) {
                currentOnlineResults = cachedOnline
                filterAndDisplayOnlineResults()
            }

            // Background metadata & IMDB mapping
            viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                if (media.idIMDB == null) {
                    try {
                        val imdb = (media.anilistId?.let { IdMappers.getImdbId(it) } ?: media.idMAL?.let { IdMappers.getImdbIdFromMal(it) })
                        if (imdb != null) {
                            media.idIMDB = imdb
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                try {
                    currentSeasonEpisode = EpisodeMapper.mapEpisode(media, actualEpisodeNum, ep)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    private fun setupTabNavigation() {
        ui.onTab = { switchTab(it) }
    }

    private fun switchTab(tabIndex: Int) {
        currentTab = tabIndex
        ui.tab = tabIndex

        if (currentTab == 1 && currentOnlineResults.isEmpty()) {
            performOnlineSearch()
        }
    }

    private fun setupOnlineSearchControls() {
        ui.onSearch = { performOnlineSearch() }
        ui.onRefresh = {
            val media = model.getMedia().value
            if (media != null && ::episode.isInitialized) {
                val episodeId = "${media.id}-${episode.number}"
                model.clearFetchedSubtitles(episodeId)
                val selectedEpisode = media.anime?.selectedEpisode ?: "1"
                val episodeNum = selectedEpisode.toIntOrNull() ?: 1
                model.clearFetchedSubtitles("${media.id}-$episodeNum")
                currentOnlineResults = emptyList()
                performOnlineSearch()
            }
        }
        ui.onProvider = { provider ->
            selectedProviderFilter = provider
            ui.provider = provider
            filterAndDisplayOnlineResults()
        }
        ui.onLanguage = { lang ->
            ui.language = if (ui.language == lang) "All" else lang
            selectedLanguageFilter = ui.language
            filterAndDisplayOnlineResults()
        }
    }

    private fun setupLocalControls() {
        ui.onImport = {
            (requireActivity() as? MpvPlayerActivity)?.requestLocalSubtitle()
            dismiss()
        }
    }

    private fun updateActiveSubtitleBadge() {
        val mpvActivity = activity as? MpvPlayerActivity
        val subManager = mpvActivity?.subtitleManager
        val activeOnlineName = if (subManager?.activeSubtitleId != null &&
            subManager.activeSubtitleDisplayName?.contains("[Server]") != true &&
            subManager.activeSubtitleDisplayName?.startsWith("[Local]") != true
        ) {
            subManager.activeSubtitleDisplayName
        } else null

        val media = model.getMedia().value ?: return
        val savedEpSub = EpisodeSubtitleStore.getSavedSubtitle(media.id, episode.number)
        val onlineName = activeOnlineName ?: savedEpSub?.let { "${it.displayName} (${it.provider})" }
        val savedLang: String? = PrefManager.getNullableCustomVal("subLang_${media.id}", null, String::class.java)

        val badgeText = when {
            onlineName != null -> {
                getString(R.string.active_sub_prefix, onlineName)
            }
            savedLang == null || savedLang == "None" -> getString(R.string.status_sub_off)
            savedLang.startsWith("[Local]") -> {
                val clean = savedLang.removePrefix("[Local]").trim()
                getString(R.string.active_sub_prefix, "Local: $clean")
            }
            savedLang.startsWith("Embedded:") -> {
                val displayName = savedLang.removePrefix("Embedded:").trim()
                getString(R.string.active_sub_prefix, "Stream: $displayName")
            }
            savedLang.startsWith("Online:") -> {
                PrefManager.setCustomVal("subLang_${media.id}", null)
                getString(R.string.status_sub_off)
            }
            else -> getString(R.string.active_sub_prefix, "${mapLanguageCode(savedLang)} [Server]")
        }

        ui.activeBadge = liveBadgeText(mpvActivity, onlineName, savedLang) ?: badgeText
    }

    /**
     * The badge from what mpv shows now (its live `sid`), like Animiru's player; null keeps the saved-choice text.
     * Only overrides the saved text when the two disagree, so the provider/server labels stay as before.
     */
    private fun liveBadgeText(mpvActivity: MpvPlayerActivity?, onlineName: String?, savedLang: String?): String? {
        if (mpvActivity == null || mpvActivity.liveSubtitleTracks.isEmpty()) return null
        val live = mpvActivity.liveSubtitleTrack ?: return getString(R.string.status_sub_off)
        val savedSaysOff = onlineName == null && (savedLang == null || savedLang == "None" || savedLang.startsWith("Online:"))
        if (!savedSaysOff) return null
        return getString(R.string.active_sub_prefix, live.rawTitle ?: live.name)
    }

    private fun resolveActiveExternalSubtitle(mediaId: Int, mpvActivity: MpvPlayerActivity?, savedLang: String?): Any? {
        val subManager = mpvActivity?.subtitleManager
        val isOnlineActive = subManager?.activeSubtitleId != null &&
            subManager.activeSubtitleDisplayName?.contains("[Server]") != true &&
            subManager.activeSubtitleDisplayName?.startsWith("[Local]") != true
        val savedEpSub = EpisodeSubtitleStore.getSavedSubtitle(mediaId, episode.number)

        return when {
            isOnlineActive -> {
                val displayName = subManager.activeSubtitleDisplayName ?: "Online Subtitle"
                val title = displayName.substringBefore(" (")
                val provider = displayName.substringAfter(" (", "Online").removeSuffix(")")
                val id = subManager.activeSubtitleId ?: ""
                ActiveOnlineSubtitle(title, provider, id)
            }
            savedEpSub != null -> ActiveOnlineSubtitle(savedEpSub.displayName, savedEpSub.provider, savedEpSub.id)
            savedLang?.startsWith("[Local]") == true -> Subtitle(language = savedLang, url = "")
            else -> null
        }
    }

    private fun collectEmbeddedSubtitleTracks(mpvActivity: MpvPlayerActivity?): List<EmbeddedSubtitleTrack> {
        val tracks = mpvActivity?.currentEmbeddedSubtitleTracks ?: return emptyList()
        if (tracks.isEmpty()) return emptyList()
        var flatIndex = 0
        return tracks.filter { !it.isExternal }.map { track ->
            EmbeddedSubtitleTrack(track, flatIndex++)
        }
    }

    private fun collectOtherServerSubtitles(): List<OtherServerSubtitle> {
        val extractors = episode.extractors ?: return emptyList()
        val result = mutableListOf<OtherServerSubtitle>()
        extractors.forEach { extractor ->
            if (extractor.server.name != episode.selectedExtractor && extractor.subtitles.isNotEmpty()) {
                val langCounts = mutableMapOf<String, Int>()
                extractor.subtitles.forEach { sub ->
                    val count = (langCounts[sub.language] ?: 0) + 1
                    langCounts[sub.language] = count
                    val suffix = if (count > 1) " #$count" else ""
                    result.add(OtherServerSubtitle(extractor.server.name, sub, suffix))
                }
            }
        }
        return result
    }

    private fun loadSubtitlesTab(episodeId: String) {
        val media = model.getMedia().value ?: return
        val items = mutableListOf<Any>()
        val savedLang: String? = PrefManager.getNullableCustomVal("subLang_${media.id}", null, String::class.java)

        items.add(NoneSubtitleOption)
        val mpvActivity = activity as? MpvPlayerActivity
        resolveActiveExternalSubtitle(media.id, mpvActivity, savedLang)?.let { items.add(it) }

        val currentExtractor = episode.extractors?.find { it.server.name == episode.selectedExtractor }
        if (currentExtractor != null && currentExtractor.subtitles.isNotEmpty()) {
            items.addAll(currentExtractor.subtitles)
        }

        items.addAll(collectEmbeddedSubtitleTracks(mpvActivity))
        items.addAll(collectOtherServerSubtitles())

        val hasAnySubtitles = items.size > 1
        ui.noServerBanner = !hasAnySubtitles
        ui.serverCards = buildCards(items, TabType.SERVER)

        if (!episode.allStreams) {
            val sourceIndex = media.selected?.sourceIndex ?: 0
            lifecycleScope.launch(Dispatchers.IO) {
                model.loadEpisodeVideos(episode, sourceIndex, post = false)
                withContext(Dispatchers.Main) {
                    if (view != null && isAdded && currentTab == 0) {
                        loadSubtitlesTab(episodeId)
                    }
                }
            }
        }
    }

    private fun loadLocalTab(episodeId: String) {
        val localSubs = model.getLocalSubtitles(episodeId)
        ui.noLocalBanner = localSubs.isEmpty()
        ui.localCards = buildCards(localSubs, TabType.LOCAL)
    }

    private fun resolveTargetEpisodeNumber(queryText: String): Int {
        val actualEpNum = if (this@SubtitleDialogFragment::episode.isInitialized) {
            MediaNameAdapter.findEpisodeNumber(episode.number)?.toInt()
                ?: episode.number.filter { it.isDigit() }.toIntOrNull()
                ?: 1
        } else 1

        val parsedEpFromQuery = if (queryText.isNotBlank()) {
            MediaNameAdapter.findEpisodeNumber(queryText)?.toInt()
        } else null
        return parsedEpFromQuery ?: actualEpNum
    }

    private suspend fun fetchAllOnlineSubtitles(
        imdbId: String,
        targetEpisodeNum: Int,
        seasonEpisode: EpisodeMapper.SeasonEpisode,
        queryText: String,
        media: ani.dantotsu.media.Media
    ): List<Any> {
        val onlineSubs = mutableListOf<Any>()
        try {
            onlineSubs.addAll(WyzieSubtitles.getWyzieSubtitles(imdbId, seasonEpisode.season, seasonEpisode.episode))
        } catch (e: Exception) {
            e.printStackTrace()
        }
        try {
            onlineSubs.addAll(SubSourceSubtitles.getSubtitles(imdbId, targetEpisodeNum, seasonEpisode.season))
        } catch (e: Exception) {
            e.printStackTrace()
        }
        try {
            onlineSubs.addAll(OpenSubtitlesRestApi.search(imdbId, targetEpisodeNum, seasonEpisode.season, queryText))
        } catch (e: Exception) {
            e.printStackTrace()
        }
        try {
            val fetchedStremio = StremioSubtitles.getSubtitles(media, seasonEpisode.season, seasonEpisode.episode)
            val existingUrls = onlineSubs.mapNotNull {
                when (it) {
                    is WyzieSub -> it.url
                    is StremioSub -> it.url
                    else -> null
                }
            }.toSet()
            val uniqueStremio = fetchedStremio.filter { sub ->
                sub.url !in existingUrls && (!sub.id.contains(":1:1") || targetEpisodeNum == 1)
            }
            onlineSubs.addAll(uniqueStremio)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return onlineSubs
    }

    private fun performOnlineSearch() {
        searchJob?.cancel()
        val media = model.getMedia().value ?: return

        ui.onlineLoading = true
        ui.noOnlineBanner = false
        ui.onlineCards = emptyList()

        val queryText = ui.query.trim()

        searchJob = viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val imdbId = media.idIMDB ?: (media.anilistId?.let { IdMappers.getImdbId(it) } ?: media.idMAL?.let { IdMappers.getImdbIdFromMal(it) })
                if (imdbId != null) {
                    media.idIMDB = imdbId
                }

                val targetEpisodeNum = resolveTargetEpisodeNumber(queryText)
                val seasonEpisode = EpisodeMapper.mapEpisode(
                    media,
                    targetEpisodeNum,
                    if (this@SubtitleDialogFragment::episode.isInitialized) episode else null
                )
                currentSeasonEpisode = seasonEpisode

                val onlineSubs = if (imdbId != null) {
                    fetchAllOnlineSubtitles(imdbId, targetEpisodeNum, seasonEpisode, queryText, media)
                } else {
                    emptyList()
                }

                withContext(Dispatchers.Main) {
                    ui.onlineLoading = false
                    currentOnlineResults = onlineSubs
                    model.saveFetchedSubtitles("${media.id}-${targetEpisodeNum}", onlineSubs)
                    filterAndDisplayOnlineResults()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    ui.onlineLoading = false
                    filterAndDisplayOnlineResults()
                }
            }
        }
    }

    private fun filterAndDisplayOnlineResults() {
        var filtered = currentOnlineResults

        // Provider Filter
        if (selectedProviderFilter == "Wyzie") {
            filtered = filtered.filterIsInstance<WyzieSub>()
        } else if (selectedProviderFilter == "OpenSubtitles" || selectedProviderFilter == "Stremio") {
            filtered = filtered.filter { it is StremioSub || it is OpenSubRestItem }
        } else if (selectedProviderFilter == "SubSource") {
            filtered = filtered.filterIsInstance<SubSourceSub>()
        }

        // Language Filter
        if (selectedLanguageFilter != "All") {
            filtered = filtered.filter { item ->
                when (item) {
                    is WyzieSub -> matchesLanguage(item.language, selectedLanguageFilter) ||
                            matchesLanguage(item.displayLabel, selectedLanguageFilter)
                    is StremioSub -> matchesLanguage(item.lang, selectedLanguageFilter)
                    is SubSourceSub -> matchesLanguage(item.lang, selectedLanguageFilter)
                    is OpenSubRestItem -> matchesLanguage(item.language, selectedLanguageFilter)
                    else -> true
                }
            }
        }

        // Text Search Filter if user entered custom text
        val queryText = ui.query.trim()
        if (queryText.isNotEmpty() && !queryText.startsWith(model.getMedia().value?.userPreferredName ?: "", ignoreCase = true)) {
            filtered = filtered.filter { item ->
                when (item) {
                    is WyzieSub -> item.displayLabel.contains(queryText, ignoreCase = true) ||
                            item.language.contains(queryText, ignoreCase = true) ||
                            item.format.contains(queryText, ignoreCase = true)
                    is StremioSub -> item.lang.contains(queryText, ignoreCase = true) ||
                            mapLanguageCode(item.lang).contains(queryText, ignoreCase = true)
                    is SubSourceSub -> item.releaseName.contains(queryText, ignoreCase = true) ||
                            item.lang.contains(queryText, ignoreCase = true)
                    is OpenSubRestItem -> item.fileName.contains(queryText, ignoreCase = true) ||
                            item.language.contains(queryText, ignoreCase = true)
                    else -> true
                }
            }
        }

        ui.noOnlineBanner = filtered.isEmpty()
        ui.onlineCards = buildCards(filtered, TabType.ONLINE)
    }

    // ==========================================
    // TAB 4: SYNC CONTROLS
    // ==========================================
    private var audioCapturedTime: Long? = null
    private var subCapturedTime: Long? = null

    private fun setupTranslateButton() {
        val manager = (activity as? MpvPlayerActivity)?.subtitleManager
        ui.onTranslate = {
            val langs = ani.dantotsu.media.anime.player.SubtitleTranslator.languages
            val saved = PrefManager.getVal<String>(PrefName.SubtitleTranslateLang)
            com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.translate_subtitle_choose)
                .setSingleChoiceItems(langs.map { it.second }.toTypedArray(), langs.indexOfFirst { it.first == saved }.coerceAtLeast(0)) { dialog, which ->
                    val (code, name) = langs[which]
                    PrefManager.setVal(PrefName.SubtitleTranslateLang, code)
                    dialog.dismiss()
                    ui.translateEnabled = false
                    manager?.translateActiveSubtitle(
                        code, name,
                        onProgress = { p ->
                            ui.translateText = getString(R.string.translating_subtitle, (p * 100).toInt())
                        },
                        onFinished = {
                            ui.translateEnabled = true
                            ui.translateText = getString(R.string.translate_subtitle)
                        }
                    )
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    private fun setupSyncControls() {
        val subtitleManager = (activity as? MpvPlayerActivity)?.subtitleManager

        fun formatDelay(delay: Long): String {
            val seconds = delay / 1000.0
            return if (delay >= 0) String.format(Locale.ROOT, "+%.1fs", seconds) else String.format(Locale.ROOT, "%.1fs", seconds)
        }

        fun kindOf(delay: Long) = when {
            delay == 0L -> DelayKind.IN_SYNC
            delay > 0 -> DelayKind.DELAYED
            else -> DelayKind.EARLIER
        }

        fun updateSubDelayDisplay() {
            val delay = subtitleManager?.subtitleDelayMs ?: 0L
            ui.subDelayText = formatDelay(delay)
            ui.subDelayKind = kindOf(delay)
        }

        fun updateAudioDelayDisplay() {
            val delay = subtitleManager?.audioDelayMs ?: 0L
            ui.audioDelayText = formatDelay(delay)
            ui.audioDelayKind = kindOf(delay)
        }

        ui.onSubDelay = { delta ->
            val current = subtitleManager?.subtitleDelayMs ?: 0L
            subtitleManager?.setSubtitleDelay(if (delta == null) 0L else current + delta)
            updateSubDelayDisplay()
        }
        ui.onAudioDelay = { delta ->
            val current = subtitleManager?.audioDelayMs ?: 0L
            subtitleManager?.setAudioDelay(if (delta == null) 0L else current + delta)
            updateAudioDelayDisplay()
        }

        // Live Sync Helper
        fun formatTime(ms: Long): String {
            val totalSec = ms / 1000
            val m = totalSec / 60
            val s = totalSec % 60
            val millis = ms % 1000 / 100
            return String.format(Locale.ROOT, "%02d:%02d.%d", m, s, millis)
        }

        fun checkAndCalculateSync() {
            val a = audioCapturedTime
            val s = subCapturedTime
            if (a != null && s != null) {
                val offset = a - s
                subtitleManager?.setSubtitleDelay(offset)
                updateSubDelayDisplay()
                val offsetStr = if (offset >= 0) "+${offset}ms" else "${offset}ms"
                ui.syncStatus = "Audio: ${formatTime(a)} | Sub: ${formatTime(s)}\nCalculated offset: $offsetStr (Applied!)"
                toast(getString(R.string.sync_applied_toast, offsetStr))
                audioCapturedTime = null
                subCapturedTime = null
            }
        }

        ui.onHearingAudio = {
            val currentPos = (activity as? MpvPlayerActivity)?.playerView?.mpvView?.currentPosition?.value ?: 0L
            audioCapturedTime = currentPos
            ui.syncStatus = getString(R.string.sync_audio_captured, formatTime(currentPos))
            checkAndCalculateSync()
        }

        ui.onSeenSubtitle = {
            val currentPos = (activity as? MpvPlayerActivity)?.playerView?.mpvView?.currentPosition?.value ?: 0L
            subCapturedTime = currentPos
            ui.syncStatus = getString(R.string.sync_sub_captured, formatTime(currentPos))
            checkAndCalculateSync()
        }

        updateSubDelayDisplay()
        updateAudioDelayDisplay()
    }

    // ==========================================
    // RECYCLER VIEW ADAPTER
    // ==========================================

        private class CardDraft {
        var icon: Int = R.drawable.ic_round_subtitles_24
        var title: String = ""
        var details: String = ""
        var badge: String? = null
        var selected: Boolean = false
        var deletable: Boolean = false
        var onDelete: () -> Unit = {}
        var onClick: () -> Unit = {}

        fun build() = SubtitleCard(icon, title, details, badge, selected, deletable, onDelete, onClick)
    }

    private data class SubtitleBindContext(
        val mpvActivity: MpvPlayerActivity?,
        val mediaId: Int,
        val effectiveOnlineId: String?,
        val savedLang: String?,
        /** True once mpv has listed subtitle tracks: cards then follow mpv's live `sid`, not the saved choice. */
        val liveKnown: Boolean = false,
        val liveTrack: SubtitleTrack? = null
    ) {
        val liveTitle: String? get() = liveTrack?.let { it.rawTitle ?: it.name }
    }

    private fun buildCards(items: List<Any>, tabType: TabType): List<SubtitleCard> {
        val builder = CardBuilder(tabType)
        val ctx = builder.buildBindContext()
        return items.map { builder.build(it, ctx) }
    }

    private inner class CardBuilder(private val tabType: TabType) {

        fun buildBindContext(): SubtitleBindContext {
            val mpvActivity = activity as? MpvPlayerActivity
            val subManager = mpvActivity?.subtitleManager
            val isOnlineActive = subManager?.activeSubtitleId != null &&
                subManager.activeSubtitleDisplayName?.contains("[Server]") != true &&
                subManager.activeSubtitleDisplayName?.startsWith("[Local]") != true
            val activeOnlineId = if (isOnlineActive) subManager.activeSubtitleId else null

            val media = model.getMedia().value
            val mediaId = media?.id ?: 0
            val savedEpSub = media?.let { EpisodeSubtitleStore.getSavedSubtitle(it.id, episode.number) }
            val effectiveOnlineId = activeOnlineId ?: savedEpSub?.id
            val savedLang: String? = PrefManager.getNullableCustomVal("subLang_${mediaId}", null, String::class.java)

            return SubtitleBindContext(
                mpvActivity = mpvActivity,
                mediaId = mediaId,
                effectiveOnlineId = effectiveOnlineId,
                savedLang = savedLang,
                liveKnown = mpvActivity?.liveSubtitleTracks?.isNotEmpty() == true,
                liveTrack = mpvActivity?.liveSubtitleTrack
            )
        }

        /** A server subtitle is live when mpv shows the external track loaded from its URL (or, failing that, its label). */
        private fun isLiveServerTrack(item: Subtitle, embedUrl: String, live: SubtitleTrack?): Boolean {
            if (live == null || !live.isExternal) return false
            val title = live.rawTitle ?: live.name
            if (title.startsWith(ONLINE_TRACK_PREFIX) || title.startsWith(LOCAL_TRACK_PREFIX)) return false
            val url = PlayerSubtitleManager.unwrapProxyUrl(PlayerSubtitleManager.resolveSubtitleUrl(item.file.url, embedUrl, ""))
            return live.externalFilename == url || title.equals(item.language, ignoreCase = true)
        }

        private fun bindNoneOption(card: CardDraft, ctx: SubtitleBindContext) {
            card.icon = R.drawable.ic_round_subtitles_off_24
            card.title = getString(R.string.subtitles_off)
            card.details = getString(R.string.subtitles_off_desc)

            val isSelected = if (ctx.liveKnown) {
                ctx.liveTrack == null
            } else {
                ctx.effectiveOnlineId == null && (ctx.savedLang == "None" || (ctx.savedLang == null && (episode.selectedSubtitle == null || episode.selectedSubtitle == -1)))
            }
            if (isSelected) {
                card.selected = true
            }

            card.onClick = {
                episode.selectedSubtitle = null
                model.setEpisode(episode, "Subtitle")
                PrefManager.setCustomVal("subLang_${ctx.mediaId}", "None")
                ctx.mpvActivity?.subtitleManager?.clearOnlineSubtitle(ctx.mediaId, episode.number)
                ctx.mpvActivity?.subtitleManager?.disableSubtitles()
                updateActiveSubtitleBadge()
                dismiss()
            }
        }

        @SuppressLint("SetTextI18n")
        private fun bindActiveOnline(item: ActiveOnlineSubtitle, card: CardDraft, ctx: SubtitleBindContext) {
            card.icon = R.drawable.ic_globe_24
            card.title = item.title
            card.details = "${item.provider} • Active Online Subtitle"

            val ext = item.format ?: "SRT"
            card.badge = ext

            val isSelected = if (ctx.liveKnown) {
                ctx.liveTitle?.startsWith(ONLINE_TRACK_PREFIX) == true
            } else {
                ctx.effectiveOnlineId != null
            }
            if (isSelected) {
                card.selected = true
            }

            card.onClick = {
                updateActiveSubtitleBadge()
                dismiss()
            }
        }

        private fun bindLocalSubtitle(item: Subtitle, card: CardDraft, ctx: SubtitleBindContext) {
            val fileName = item.language.removePrefix("[Local]").trim()
            card.icon = R.drawable.ic_round_folder_24
            card.title = fileName
            card.details = "Local Storage Subtitle"

            val ext = fileName.substringAfterLast('.', "").uppercase(Locale.ROOT)
            if (ext.isNotBlank()) {
                card.badge = ext
            }
            val isSelected = if (ctx.liveKnown) {
                ctx.liveTitle == "$LOCAL_TRACK_PREFIX$fileName"
            } else {
                ctx.effectiveOnlineId == null && (ctx.savedLang == item.language || (ctx.savedLang?.startsWith("[Local]") == true && ctx.savedLang.contains(fileName)))
            }
            if (isSelected) {
                card.selected = true
            }

            card.deletable = tabType == TabType.LOCAL
            card.onDelete = {
                val epId = "${ctx.mediaId}-${episode.number}"
                model.removeLocalSubtitle(epId, item)
                loadLocalTab(epId)
                if (ctx.savedLang == item.language) {
                    PrefManager.setCustomVal("subLang_${ctx.mediaId}", "None")
                    updateActiveSubtitleBadge()
                }
            }

            card.onClick = {
                episode.selectedSubtitle = null
                PrefManager.setCustomVal("subLang_${ctx.mediaId}", item.language)
                ctx.mpvActivity?.subtitleManager?.clearOnlineSubtitle(ctx.mediaId, episode.number)
                if (item.file.url.isNotBlank()) {
                    ctx.mpvActivity?.reApplyLocalSubtitle(item.file.url)
                }
                updateActiveSubtitleBadge()
                dismiss()
            }
        }

        @SuppressLint("SetTextI18n")
        private fun bindServerSubtitle(item: Subtitle, card: CardDraft, ctx: SubtitleBindContext) {
            val langName = mapLanguageCode(item.language)
            card.icon = R.drawable.ic_round_subtitles_24
            card.title = langName
            val currentServerName = episode.selectedExtractor ?: getString(R.string.current_server_subs)
            card.details = "$currentServerName • ${item.language}"

            val formatTag = when (item.type) {
                SubtitleType.ASS -> "ASS"
                SubtitleType.VTT -> "VTT"
                SubtitleType.SRT -> "SRT"
                else -> null
            }
            if (formatTag != null) {
                card.badge = formatTag
            }

            val currentExtractor = episode.extractors?.find { it.server.name == episode.selectedExtractor }
            val curSubs = currentExtractor?.subtitles ?: emptyList()
            val subIndex = curSubs.indexOf(item)

            val sel = episode.selectedSubtitle?.takeIf { it in curSubs.indices }
                ?: curSubs.indexOfFirst { it.language.equals(ctx.savedLang, ignoreCase = true) }.takeIf { it != -1 }
                ?: 0
            val isSelected = if (ctx.liveKnown) {
                isLiveServerTrack(item, currentExtractor?.server?.embed?.url.orEmpty(), ctx.liveTrack)
            } else {
                ctx.effectiveOnlineId == null && ctx.savedLang == item.language && sel == subIndex
            }
            if (isSelected) {
                card.selected = true
            }

            card.onClick = {
                val curExt = episode.extractors?.find { it.server.name == episode.selectedExtractor }
                val subIdx = curExt?.subtitles?.indexOf(item) ?: -1
                episode.selectedSubtitle = subIdx
                model.setEpisode(episode, "Subtitle")
                PrefManager.setCustomVal("subLang_${ctx.mediaId}", item.language)
                ctx.mpvActivity?.subtitleManager?.clearOnlineSubtitle(ctx.mediaId, episode.number)
                val resolvedUrl = PlayerSubtitleManager.resolveSubtitleUrl(
                    item.file.url,
                    curExt?.server?.embed?.url.orEmpty(),
                    ""
                )
                val selected = ctx.mpvActivity?.subtitleManager?.selectSubtitleByLabel(item.language, resolvedUrl) == true
                if (!selected && item.file.url.isNotBlank()) {
                    ctx.mpvActivity?.subtitleManager?.applyOtherServerSubtitle(item, episode.selectedExtractor ?: "Server", item.language)
                }
                updateActiveSubtitleBadge()
                dismiss()
            }
        }

        @SuppressLint("SetTextI18n")
        private fun bindOtherServer(item: OtherServerSubtitle, card: CardDraft, ctx: SubtitleBindContext) {
            val langName = mapLanguageCode(item.subtitle.language)
            card.icon = R.drawable.ic_round_subtitles_24
            card.title = "$langName${item.suffix} [${item.serverName}]"
            card.details = "${item.serverName} • ${item.subtitle.language}${item.suffix}"

            val uniqueKey = "${item.subtitle.language}${item.suffix} [${item.serverName}]"
            // PlayerSubtitleManager loads another server's subtitle as "Online: <language> [<server>]".
            val isSelected = if (ctx.liveKnown) {
                ctx.liveTitle == "$ONLINE_TRACK_PREFIX${item.subtitle.language} [${item.serverName}]" &&
                    (item.suffix.isEmpty() || ctx.savedLang == uniqueKey)
            } else {
                ctx.effectiveOnlineId == null && ctx.savedLang == uniqueKey
            }
            if (isSelected) {
                card.selected = true
            }

            card.onClick = {
                episode.selectedSubtitle = null
                PrefManager.setCustomVal("subLang_${ctx.mediaId}", uniqueKey)
                ctx.mpvActivity?.subtitleManager?.clearOnlineSubtitle(ctx.mediaId, episode.number)
                ctx.mpvActivity?.subtitleManager?.applyOtherServerSubtitle(item.subtitle, item.serverName, uniqueKey)
                updateActiveSubtitleBadge()
                dismiss()
            }
        }

        @SuppressLint("SetTextI18n")
        private fun bindEmbeddedTrack(item: EmbeddedSubtitleTrack, card: CardDraft, ctx: SubtitleBindContext) {
            val langName = item.track.language?.let { mapLanguageCode(it) } ?: "Stream Track ${item.flatIndex + 1}"
            val rawName = item.track.name
            val accurateName = when {
                rawName.isBlank() || rawName == "Track ${item.track.id}" -> "$langName (Track ${item.flatIndex + 1})"
                rawName.contains(langName, ignoreCase = true) -> rawName.replaceFirstChar { it.uppercase() }
                else -> "$langName (${rawName.replaceFirstChar { it.uppercase() }})"
            }

            card.icon = R.drawable.ic_round_subtitles_24
            card.title = accurateName
            card.details = "${getString(R.string.embedded_stream_subs)} • ${rawName.ifBlank { "Track ${item.flatIndex + 1}" }}"

            val uniqueKey = "Embedded:$accurateName"
            val isTrackMatched = if (ctx.savedLang != null) ctx.savedLang == uniqueKey else item.track.isSelected
            val isSelected = if (ctx.liveKnown) {
                ctx.liveTrack?.id == item.track.id
            } else {
                ctx.effectiveOnlineId == null && isTrackMatched
            }
            if (isSelected) {
                card.selected = true
            }

            card.onClick = {
                episode.selectedSubtitle = null
                PrefManager.setCustomVal("subLang_${ctx.mediaId}", uniqueKey)
                ctx.mpvActivity?.subtitleManager?.clearOnlineSubtitle(ctx.mediaId, episode.number)
                ctx.mpvActivity?.subtitleManager?.selectSubtitleTrack(item.track.id)
                updateActiveSubtitleBadge()
                dismiss()
            }
        }

        @SuppressLint("SetTextI18n")
        private fun bindWyzieSub(item: WyzieSub, card: CardDraft, ctx: SubtitleBindContext) {
            val langName = mapLanguageCode(item.language)
            val displayTitle = item.displayLabel.ifBlank { langName }
            card.icon = R.drawable.ic_globe_24
            card.title = displayTitle

            val seInfo = currentSeasonEpisode?.let { "S${it.season}.E${it.episode}" } ?: ""
            card.details = "Wyzie • ${if (seInfo.isNotEmpty()) "$seInfo • " else ""}$langName"

            card.badge = item.format.uppercase(Locale.ROOT)

            val isSelected = ctx.effectiveOnlineId != null && ctx.effectiveOnlineId == item.url
            if (isSelected) {
                card.selected = true
            }

            card.onClick = {
                val mpvActivity = requireActivity() as? MpvPlayerActivity
                if (mpvActivity != null) {
                    episode.selectedSubtitle = -1
                    mpvActivity.applyWyzieSubtitle(item)
                }
                updateActiveSubtitleBadge()
                dismiss()
            }
        }

        @SuppressLint("SetTextI18n")
        private fun bindSubSourceSub(item: SubSourceSub, card: CardDraft, ctx: SubtitleBindContext) {
            val langName = mapLanguageCode(item.lang)
            val releaseTitle = item.releaseName.ifBlank { langName }
            card.icon = R.drawable.ic_globe_24
            card.title = releaseTitle
            card.details = "SubSource • $langName"
            card.badge = "SRT"

            val isSelected = ctx.effectiveOnlineId != null && ctx.effectiveOnlineId == item.id
            if (isSelected) {
                card.selected = true
            }

            card.onClick = {
                val mpvActivity = requireActivity() as? MpvPlayerActivity
                if (mpvActivity != null) {
                    episode.selectedSubtitle = -1
                    mpvActivity.applySubSourceSubtitle(item)
                }
                updateActiveSubtitleBadge()
                dismiss()
            }
        }

        @SuppressLint("SetTextI18n")
        private fun bindOpenSubRest(item: OpenSubRestItem, card: CardDraft, ctx: SubtitleBindContext) {
            val langName = mapLanguageCode(item.language)
            val displayTitle = item.fileName.ifBlank { langName }
            card.icon = R.drawable.ic_globe_24
            card.title = displayTitle
            card.details = "OpenSubtitles • $langName"

            val ext = item.fileName.substringAfterLast('.', "").uppercase(Locale.ROOT)
            if (ext.isNotBlank()) {
                card.badge = ext
            }

            val isSelected = ctx.effectiveOnlineId != null && ctx.effectiveOnlineId == item.fileId.toString()
            if (isSelected) {
                card.selected = true
            }

            card.onClick = {
                val mpvActivity = requireActivity() as? MpvPlayerActivity
                if (mpvActivity != null) {
                    episode.selectedSubtitle = -1
                    mpvActivity.applyOpenSubRestSubtitle(item)
                }
                updateActiveSubtitleBadge()
                dismiss()
            }
        }

        @SuppressLint("SetTextI18n")
        private fun bindStremioSub(item: StremioSub, card: CardDraft, ctx: SubtitleBindContext) {
            val langName = mapLanguageCode(item.lang)
            card.icon = R.drawable.ic_globe_24
            card.title = langName

            val seInfo = currentSeasonEpisode?.let { "S${it.season}.E${it.episode}" } ?: ""
            card.details = "OpenSubtitles • ${if (seInfo.isNotEmpty()) "$seInfo • " else ""}${item.lang}"

            val isSelected = ctx.effectiveOnlineId != null && (ctx.effectiveOnlineId == item.id || ctx.effectiveOnlineId == item.url)
            if (isSelected) {
                card.selected = true
            }

            card.onClick = {
                val mpvActivity = requireActivity() as? MpvPlayerActivity
                if (mpvActivity != null) {
                    episode.selectedSubtitle = -1
                    mpvActivity.applyOnlineSubtitle(item, langName, "OpenSubtitles")
                }
                updateActiveSubtitleBadge()
                dismiss()
            }
        }

        fun build(item: Any, ctx: SubtitleBindContext): SubtitleCard {
            val card = CardDraft()
            when (item) {
                is NoneSubtitleOption -> bindNoneOption(card, ctx)
                is ActiveOnlineSubtitle -> bindActiveOnline(item, card, ctx)
                is Subtitle -> if (item.language.startsWith("[Local]")) {
                    bindLocalSubtitle(item, card, ctx)
                } else {
                    bindServerSubtitle(item, card, ctx)
                }
                is OtherServerSubtitle -> bindOtherServer(item, card, ctx)
                is EmbeddedSubtitleTrack -> bindEmbeddedTrack(item, card, ctx)
                is WyzieSub -> bindWyzieSub(item, card, ctx)
                is SubSourceSub -> bindSubSourceSub(item, card, ctx)
                is OpenSubRestItem -> bindOpenSubRest(item, card, ctx)
                is StremioSub -> bindStremioSub(item, card, ctx)
            }
            return card.build()
        }
    }

    override fun onDestroyView() {
        searchJob?.cancel()
                super.onDestroyView()
    }
}
