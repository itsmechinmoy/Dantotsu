package ani.dantotsu.media.anime

import android.content.Intent
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.chip.ChipGroup
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.NumberPicker
import androidx.core.content.ContextCompat
import androidx.core.content.ContextCompat.getString
import androidx.core.content.ContextCompat.startActivity
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.FileUrl
import ani.dantotsu.DropdownAdapter
import ani.dantotsu.R
import ani.dantotsu.currActivity
import ani.dantotsu.currContext
import ani.dantotsu.media.MetadataOption
import ani.dantotsu.media.SourceOptionsSpec
import ani.dantotsu.media.SourceOptionsState
import ani.dantotsu.media.StyleOption
import ani.dantotsu.media.sourceOptionsView
import ani.dantotsu.suffixChip
import ani.dantotsu.displayTimer
import ani.dantotsu.isOnline
import ani.dantotsu.loadImage
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.media.SourceHeader
import ani.dantotsu.media.SourceHeaderUi
import ani.dantotsu.media.subscribeImageView
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.SourceSearchDialogFragment
import ani.dantotsu.openSettings
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.others.webview.CookieCatcher
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.parsers.DynamicAnimeParser
import ani.dantotsu.parsers.OfflineAnimeParser
import ani.dantotsu.parsers.WatchSources
import ani.dantotsu.px
import ani.dantotsu.settings.FAQActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.toast
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.chip.Chip
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.data.notification.Notifications.CHANNEL_SUBSCRIPTION_CHECK
import eu.kanade.tachiyomi.util.system.WebViewUtil
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch


class AnimeWatchAdapter(
    private val media: Media,
    private val fragment: AnimeWatchFragment,
    private val watchSources: WatchSources
) : RecyclerView.Adapter<AnimeWatchAdapter.ViewHolder>() {
    private var autoSelect = true
    var subscribe: MediaDetailsActivity.PopImageButton? = null
    private val ui = SourceHeaderUi(subscribeImageView(fragment.requireContext()))

    fun clearBinding() {
        subscribe = null
    }

    var options: List<String> = listOf()
        set(value) {
            field = value
            updateScanlatorDropdown()
        }
    var hiddenScanlators: MutableList<String> = mutableListOf()

    /** True once a season was picked or restored; until then the first season is shown. */
    var seasonChosen = false
    var scanlatorSelectionListener: ScanlatorSelectionListener? = null

    fun updateSelectedSource(newIndex: Int) {
        if (newIndex in 0 until watchSources.names.size) {
            ui.sourceNames = watchSources.names.filter { it != "Local" }
            ui.sourceText = watchSources.names[newIndex]
            watchSources[newIndex].apply {
                this.selectDub = media.selected!!.preferDub
                ui.titleText = showUserText
                ui.dubVisible = isDubAvailableSeparately()
            }
            setLanguageList(0, newIndex)
        }
    }

    interface ScanlatorSelectionListener {
        fun onScanlatorsSelected()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val density = parent.resources.displayMetrics.density
        val view = androidx.compose.ui.platform.ComposeView(parent.context).apply {
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = (-24 * density).toInt()
                marginEnd = (-24 * density).toInt()
            }
            setViewCompositionStrategy(androidx.compose.ui.platform.ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { ani.dantotsu.ui.theme.DantotsuTheme { SourceHeader(ui) } }
        }
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        setupHeaderControls()
        val source = setupSourceAndDub()
        setupActionButtons(source)
        handleEpisodes()
        ui.onListTitleLong = { showResetProgressDialog() }
    }

    private fun airingParams(): Pair<Int, Long>? {
        val anime = media.anime ?: return null
        val next = anime.nextAiringEpisode ?: return null
        val time = anime.nextAiringEpisodeTime ?: return null
        return if (time - System.currentTimeMillis() / 1000 <= 86400 * 28.toLong()) next + 1 to time * 1000 else null
    }

    private fun setupHeaderControls() {
        ui.onFaq = {
            startActivity(
                fragment.requireContext(),
                Intent(fragment.requireContext(), FAQActivity::class.java),
                null
            )
        }
        ui.listTitle = R.string.eps
        ui.airing = airingParams()
        // Youtube
        ui.showYt = media.anime?.youtube != null && PrefManager.getVal(PrefName.ShowYtButton)
        ui.onYt = {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(media.anime?.youtube))
            fragment.requireContext().startActivity(intent)
        }

        // Wrong Title
        ui.onWrong = {
            SourceSearchDialogFragment().show(
                fragment.requireActivity().supportFragmentManager,
                null
            )
        }
        val offline = !isOnline(fragment.requireContext()) || PrefManager.getVal(PrefName.OfflineMode)

        ui.showParty = !offline
        ui.showTorrent = true
        ui.partyActive = ani.dantotsu.together.WatchRoomManager.state.value.isConnected
        ui.onParty = {
            ani.dantotsu.together.WatchRoomBottomSheet
                .newInstance(media.userPreferredName, inPlayer = false)
                .show(fragment.parentFragmentManager, "WatchRoomBottomSheet")
        }

        ui.showSource = !offline
        ui.showWrong = !offline
        ui.showTitle = !offline
    }

    private fun setupSourceAndDub(): Int {
        ui.dubChecked = media.selected!!.preferDub
        ui.onDub = { fragment.onDubClicked(it) }

        // Source Selection
        var source =
            media.selected!!.sourceIndex.let { if (it >= watchSources.names.size) 0 else it }
        setLanguageList(media.selected!!.langIndex, source)
        updateScanlatorDropdown()

        val displayNames = watchSources.names.filter { it != "Local" }
        ui.sourceNames = displayNames

        if (watchSources.names.isNotEmpty() && source in watchSources.names.indices) {
            ui.sourceText = watchSources.names[source]
            watchSources[source].apply {
                this.selectDub = media.selected!!.preferDub
                ui.titleText = showUserText
                showUserTextListener = { MainScope().launch { ui.titleText = it } }
                ui.dubVisible = isDubAvailableSeparately()
            }
        }
        ui.onSourceOpen = { autoSelect = false }
        ui.onSource = { i ->
            val actualIndex = watchSources.names.indexOf(displayNames[i])
            val isOffline = watchSources.isDownloadedSource(actualIndex)
            ui.sourceText = displayNames[i]
            fragment.onSourceChange(actualIndex).apply {
                ui.titleText = showUserText
                showUserTextListener = { MainScope().launch { ui.titleText = it } }
                ui.dubChecked = selectDub
                ui.dubVisible = isDubAvailableSeparately()
                source = actualIndex
                setLanguageList(0, actualIndex)
            }
            subscribeButton(false)
            fragment.loadEpisodes(actualIndex, isOffline)
        }

        ui.onLanguage = { i ->
            (watchSources[source] as? DynamicAnimeParser)?.let { ext ->
                ext.sourceLanguage = i
                fragment.onLangChange(i)
                fragment.onSourceChange(media.selected!!.sourceIndex).apply {
                    ui.titleText = showUserText
                    showUserTextListener = { MainScope().launch { ui.titleText = it } }
                    ui.dubChecked = selectDub
                    ui.dubVisible = isDubAvailableSeparately()
                    setLanguageList(i, source)
                }
                subscribeButton(false)
                fragment.loadEpisodes(media.selected!!.sourceIndex, true)
            }
        }

        ui.onRefresh = { fragment.refreshList() }

        // Settings
        ui.onSettings = {
            (watchSources[source] as? DynamicAnimeParser)?.let { ext ->
                fragment.openSettings(ext.extension)
            }
        }
        return source
    }

    private fun setupActionButtons(source: Int) {
        // Subscribe
        subscribe = MediaDetailsActivity.PopImageButton(
            fragment.lifecycleScope,
            ui.subscribeView,
            R.drawable.ic_round_notifications_active_24,
            R.drawable.ic_round_notifications_none_24,
            R.color.bg_opp,
            R.color.violet_400,
            fragment.subscribed,
            true
        ) {
            fragment.onNotificationPressed(it, ui.sourceText)
        }

        // A rebind recreates the button; keep the state the loaded list gave it, or a list that
        // loaded before this bind would leave the bell disabled.
        subscribe?.enabled(subscribeEnabled)

        ui.subscribeView.setOnLongClickListener {
            openSettings(fragment.requireContext(), CHANNEL_SUBSCRIPTION_CHECK)
        }

        // Play via Torrent / Magnet Button
        ui.onTorrent = { fragment.openDirectTorrent() }
        ui.onTorrentLong = { toast(fragment.getString(R.string.play_via_torrent_magnet)) }

        // Nested Button
        ui.onNested = { showNestedOptionsDialog(source) }
    }

    private fun showResetProgressDialog() {
        fragment.requireContext().customAlertDialog().apply {
            setTitle(" Delete Progress for all episodes of ${media.nameRomaji}")
            setMessage("This will delete all the locally stored progress for all episodes")
            setPosButton(R.string.ok) {
                val prefix = "${media.id}_"
                val regex = Regex("^${prefix}\\d+$")

                PrefManager.getAllCustomValsForMedia(prefix)
                    .keys
                    .filter { it.matches(regex) }
                    .onEach { key -> PrefManager.removeCustomVal(key) }
                fragment.onStoredProgressCleared()
                snackString("Deleted the progress of all Episodes for ${media.nameRomaji}")
            }
            setNegButton(R.string.no)
            show()
        }
    }

    private fun showNestedOptionsDialog(source: Int) {
        val context = fragment.requireContext()
        val state = SourceOptionsState(
            reversed = media.selected!!.recyclerReversed,
            style = media.selected!!.recyclerStyle ?: PrefManager.getVal(PrefName.AnimeDefaultView),
            metadataApi = PrefManager.getVal<Int>(PrefName.EpisodeMetadataSource),
        )
        val local = media.format == "LOCAL"
        val spec = SourceOptionsSpec(
            styles = listOf(
                StyleOption(0, R.drawable.ic_round_view_list_24, context.getString(R.string.list)),
                StyleOption(1, R.drawable.ic_round_grid_view_24, context.getString(R.string.grid)),
                StyleOption(2, R.drawable.ic_round_view_comfy_24, context.getString(R.string.compact)),
            ),
            showDownload = !local,
            showWebview = !local,
            resetSummary = context.getString(R.string.clear_stored_episode),
            onDownload = { showMultiDownloadDialog(state) },
            onWebview = { openSourceWebview(source, state) },
            onReset = { showResetProgressDialog() },
            metadata = MetadataOption(
                onToggle = { api ->
                    PrefManager.setVal(PrefName.EpisodeMetadataSource, api)
                    if (api == 0) fragment.loadKitsuEpisodesAsync()
                },
                initial = state.metadataApi,
            ),
        )
        context.customAlertDialog().apply {
            setTitle("Options")
            setCustomView(context.sourceOptionsView(state, spec))
            setPosButton("OK") {
                if (state.run) fragment.onIconPressed(state.style, state.reversed)
                val count = state.downloadCount.toIntOrNull()
                if (count != null && count > 0) fragment.multiDownload(n = count)
                if (state.refresh) fragment.loadEpisodes(source, true)
            }
            setNegButton("Cancel") {
                if (state.refresh) fragment.loadEpisodes(source, true)
            }
            show()
        }
    }

    private fun showMultiDownloadDialog(state: SourceOptionsState) {
        fragment.requireContext().customAlertDialog().apply {
            setTitle("Multi Episode Downloader")
            setMessage("Enter the number of episodes to download")
            val input = NumberPicker(currContext())
            input.minValue = 1
            input.maxValue = 20
            input.value = 1
            setCustomView(input)
            setPosButton(R.string.ok) { state.downloadCount = "${input.value}" }
            setNegButton(R.string.cancel)
            show()
        }
    }

    private fun openSourceWebview(source: Int, state: SourceOptionsState) {
        if (!WebViewUtil.supportsWebView(fragment.requireContext())) {
            toast(R.string.webview_not_installed)
        }
        if (watchSources.names.isEmpty() || source !in 0 until watchSources.names.size) return
        val sourceHttp = (watchSources[source] as? DynamicAnimeParser)?.extension?.sources?.firstOrNull() as? AnimeHttpSource
        val url = sourceHttp?.baseUrl ?: return
        state.refresh = true
        val headersMap = try {
            sourceHttp.headers.toMultimap().mapValues { it.value.getOrNull(0) ?: "" }
        } catch (e: Exception) {
            emptyMap()
        }
        val intent = Intent(fragment.requireContext(), CookieCatcher::class.java)
            .putExtra("url", url)
            .putExtra("headers", headersMap as HashMap<String, String>)
        startActivity(fragment.requireContext(), intent, null)
    }

    private var subscribeEnabled = false

    fun subscribeButton(enabled: Boolean) {
        subscribeEnabled = enabled
        subscribe?.enabled(enabled)
    }

    // Chips
    fun updateChips(limit: Int, names: Array<String>, arr: Array<Int>, selected: Int = 0) {
        ui.chipLabels.clear()
        for (position in arr.indices) {
            val last = if (position + 1 == arr.size) names.size else limit * (position + 1)
            val startRaw = names[limit * position]
            val endRaw = names[last - 1]
            val startDisplay = MediaNameAdapter.findEpisodeNumber(startRaw)?.let {
                if (it % 1 == 0f) it.toInt().toString() else it.toString()
            } ?: startRaw
            val endDisplay = MediaNameAdapter.findEpisodeNumber(endRaw)?.let {
                if (it % 1 == 0f) it.toInt().toString() else it.toString()
            } ?: endRaw
            ui.chipLabels.add("$startDisplay - $endDisplay")
        }
        ui.chipSelected = selected
        ui.onChip = { position ->
            val last = if (position + 1 == arr.size) names.size else limit * (position + 1)
            fragment.onChipClicked(position, limit * position, last - 1)
        }
    }

    fun clearChips() {
        ui.chipLabels.clear()
    }

    fun handleEpisodes() {
        val animeEpisodes = media.anime?.episodes
        if (animeEpisodes.isNullOrEmpty()) {
            ui.continueText = null
            ui.notFoundText = null
            clearChips()
            ui.progressVisible = true
            return
        }

        val episodes = animeEpisodes.keys.toTypedArray()
        if (isUserProgressFinished(episodes)) {
            ui.continueText = null
            ui.progressVisible = false
            return
        }

        val continueEp = resolveContinueEpisodeKey(episodes)
        if (continueEp != null && continueEp in episodes) {
            bindContinueEpisode(continueEp)
        } else {
            ui.continueText = null
        }

        ui.progressVisible = false
        updateSourceNotFoundState()
    }

    private fun isUserProgressFinished(episodes: Array<String>): Boolean {
        val userProgress = media.userProgress ?: return false
        val appEp = PrefManager.getCustomVal<String?>(
            "${media.id}_current_ep", ""
        )?.let { MediaNameAdapter.findEpisodeNumber(it)?.toInt() ?: it.toIntOrNull() } ?: 1

        val maxAvailableEp = episodes.maxOfOrNull { key ->
            MediaNameAdapter.findEpisodeNumber(key)
                ?: media.anime?.episodes?.get(key)?.number?.let { MediaNameAdapter.findEpisodeNumber(it) }
                ?: 0f
        } ?: episodes.size.toFloat()

        return userProgress.toFloat() >= maxAvailableEp && userProgress >= appEp
    }

    private fun checkAppEpHasActiveProgress(episodes: Array<String>, appEp: Int): Boolean {
        val appEpKey = episodes.find { key ->
            val epObj = media.anime?.episodes?.get(key)
            MediaNameAdapter.findEpisodeNumber(key)?.toInt() == appEp ||
                    (epObj?.number != null && MediaNameAdapter.findEpisodeNumber(epObj.number)?.toInt() == appEp)
        } ?: episodes.getOrNull(appEp - 1) ?: return false

        val cleanNum = MediaNameAdapter.findEpisodeNumber(appEpKey)?.let {
            if (it % 1 == 0f) it.toInt().toString() else it.toString()
        }
        val curr = PrefManager.getNullableCustomVal("${media.id}_${appEpKey}", null, Long::class.java)
            ?: cleanNum?.let { PrefManager.getNullableCustomVal("${media.id}_${it}", null, Long::class.java) }
        val max = PrefManager.getNullableCustomVal("${media.id}_${appEpKey}_max", null, Long::class.java)
            ?: cleanNum?.let { PrefManager.getNullableCustomVal("${media.id}_${it}_max", null, Long::class.java) }
        return if (curr != null && max != null && max > 0L) {
            curr.toFloat() / max.toFloat() < PrefManager.getVal<Float>(PrefName.WatchPercentage)
        } else false
    }

    private fun findMatchingEpisodeKey(episodes: Array<String>, targetEpNum: Float): String? {
        val directMatch = episodes.find { key ->
            val epObj = media.anime?.episodes?.get(key)
            MediaNameAdapter.findEpisodeNumber(key) == targetEpNum ||
                    (epObj?.number != null && MediaNameAdapter.findEpisodeNumber(epObj.number) == targetEpNum)
        }
        if (directMatch != null) return directMatch
        val targetIdx = targetEpNum.toInt() - 1
        return if (targetIdx in episodes.indices) episodes[targetIdx] else null
    }

    private fun advanceContinueEpisodeIfWatched(
        episodes: Array<String>,
        continueEp: String
    ): String? {
        val progressWeight = episodeProgressFraction(media.id, continueEp)
        ui.continueProgress = progressWeight
        if ((progressWeight ?: 0f) <= PrefManager.getVal<Float>(PrefName.WatchPercentage)) {
            return continueEp
        }
        val nextIdx = episodes.indexOf(continueEp) + 1
        if (nextIdx !in episodes.indices) {
            return null
        }
        val nextEp = episodes[nextIdx]
        ui.continueProgress = episodeProgressFraction(media.id, nextEp)
        return nextEp
    }

    private fun resolveContinueEpisodeKey(episodes: Array<String>): String? {
        val anilistEp = (media.userProgress ?: 0).plus(1)
        val appEp = PrefManager.getCustomVal<String?>(
            "${media.id}_current_ep", ""
        )?.let { MediaNameAdapter.findEpisodeNumber(it)?.toInt() ?: it.toIntOrNull() } ?: 1

        val appEpHasActiveProgress = checkAppEpHasActiveProgress(episodes, appEp)
        val targetEpNum = if (anilistEp > appEp && !appEpHasActiveProgress) anilistEp.toFloat() else appEp.toFloat()

        val matchingKey = findMatchingEpisodeKey(episodes, targetEpNum) ?: return null
        if (!episodes.contains(matchingKey)) return null

        return advanceContinueEpisodeIfWatched(episodes, matchingKey)
    }

    private fun bindContinueEpisode(continueEp: String) {
        val ep = media.anime?.episodes?.get(continueEp) ?: return
        val cleanedTitle = ep.title?.let { MediaNameAdapter.removeEpisodeNumber(it) }
        val context = fragment.requireContext()

        ui.continueImageFile = ep.thumb ?: FileUrl[media.banner ?: media.cover]
        ui.continueFiller = ep.filler
        ui.continueText = context.getString(
            R.string.continue_episode, ep.number,
            if (ep.filler) context.getString(R.string.filler_tag) else "",
            cleanedTitle
        )
        ui.onContinue = { fragment.onEpisodeClick(continueEp) }
        if (fragment.continueEp) {
            if ((ui.continueProgress ?: 0f) < PrefManager.getVal<Float>(PrefName.WatchPercentage)) {
                fragment.onEpisodeClick(continueEp)
                fragment.continueEp = false
            }
        }
    }

    private fun updateSourceNotFoundState() {
        val sourceFound = media.anime?.episodes?.isNotEmpty() == true
        val isDownloadedSource =
            watchSources[media.selected!!.sourceIndex] is OfflineAnimeParser
        val context = fragment.requireContext()

        ui.notFoundText = when {
            sourceFound -> null
            isDownloadedSource -> context.getString(R.string.download_not_found)
            else -> context.getString(R.string.source_not_found)
        }

        if (!sourceFound && PrefManager.getVal(PrefName.SearchSources) && autoSelect) {
            tryAutoSelectNextSource()
        }
    }

    private fun tryAutoSelectNextSource() {
        if (ui.sourceNames.size > media.selected!!.sourceIndex + 1) {
            val nextIndex = media.selected!!.sourceIndex + 1
            ui.sourceText = ui.sourceNames[nextIndex]
            fragment.onSourceChange(nextIndex).apply {
                ui.titleText = showUserText
                showUserTextListener = { MainScope().launch { ui.titleText = it } }
                ui.dubChecked = selectDub
                ui.dubVisible = isDubAvailableSeparately()
                setLanguageList(0, nextIndex)
            }
            subscribeButton(false)
            fragment.loadEpisodes(nextIndex, false)
        }
    }

    private fun setLanguageList(lang: Int, source: Int) {
        if (watchSources is AnimeSources && source in watchSources.names.indices) {
            val parser = watchSources[source] as? DynamicAnimeParser
            if (parser != null) {
                val languages = parser.extension.sources.map {
                    LanguageMapper.getLanguageName(it.lang)
                }
                if (languages.size > 1) {
                    ui.languageVisible = true
                    ui.languageNames = languages
                    ui.languageText = languages.getOrNull(lang) ?: languages.first()
                } else {
                    ui.languageVisible = false
                }
            } else {
                ui.languageVisible = false
            }
        }
    }

    fun updateScanlatorDropdown() {
        if (options.size <= 1) {
            ui.scanlatorVisible = false
            return
        }

        ui.scanlatorVisible = true
        ui.scanlatorHint = currActivity()?.getString(R.string.season) ?: ""

        ensureInitialHiddenScanlators()

        val allText = currActivity()?.getString(R.string.all_seasons) ?: "All Seasons"
        ui.scanlatorText = determineActiveScanlatorLabel(allText)
        ui.scanlatorNames = listOf(allText) + options
        ui.onScanlator = { onScanlatorDropdownItemSelected(it) }
    }

    private fun ensureInitialHiddenScanlators() {
        // [media] here can be an older copy than the fragment's, so its saved selection is not checked
        if (!seasonChosen && hiddenScanlators.isEmpty()) {
            val defaultSeason = options.firstOrNull()
            if (defaultSeason != null) {
                hiddenScanlators.addAll(options.filter { it != defaultSeason })
            }
        }
    }

    private fun determineActiveScanlatorLabel(allText: String): String {
        return if (hiddenScanlators.isEmpty() || hiddenScanlators.size >= options.size) {
            allText
        } else {
            options.firstOrNull { it !in hiddenScanlators } ?: allText
        }
    }

    private fun onScanlatorDropdownItemSelected(i: Int) {
        hiddenScanlators.clear()
        if (i > 0) {
            val selectedOption = options.getOrNull(i - 1)
            if (selectedOption != null) {
                hiddenScanlators.addAll(options.filter { it != selectedOption })
            }
        }
        seasonChosen = true
        fragment.onScanlatorChange(hiddenScanlators.toList())
        scanlatorSelectionListener?.onScanlatorsSelected()
    }

    override fun getItemCount(): Int = 1

    inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view)
}
