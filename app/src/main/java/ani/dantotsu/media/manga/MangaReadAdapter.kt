package ani.dantotsu.media.manga

import eu.kanade.tachiyomi.source.legacyLang
import android.content.Intent
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.TextView
import androidx.core.content.ContextCompat.getString
import androidx.core.content.ContextCompat.startActivity
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.DropdownAdapter
import ani.dantotsu.R
import ani.dantotsu.currActivity
import ani.dantotsu.currContext
import ani.dantotsu.media.SourceOptionsSpec
import ani.dantotsu.media.SourceOptionsState
import ani.dantotsu.media.StyleOption
import ani.dantotsu.media.sourceOptionsView
import ani.dantotsu.util.TextBoxState
import ani.dantotsu.util.textBoxView
import ani.dantotsu.media.SourceHeader
import ani.dantotsu.media.SourceHeaderUi
import ani.dantotsu.media.subscribeImageView
import ani.dantotsu.media.anime.episodeProgressFraction
import ani.dantotsu.isOnline
import ani.dantotsu.loadImage
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.SourceSearchDialogFragment
import ani.dantotsu.media.anime.handleProgress
import ani.dantotsu.openSettings
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.others.webview.CookieCatcher
import ani.dantotsu.parsers.DynamicMangaParser
import ani.dantotsu.parsers.MangaReadSources
import ani.dantotsu.parsers.MangaSources
import ani.dantotsu.parsers.OfflineMangaParser
import ani.dantotsu.px
import ani.dantotsu.settings.FAQActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.toast
import ani.dantotsu.util.customAlertDialog
import eu.kanade.tachiyomi.data.notification.Notifications.CHANNEL_SUBSCRIPTION_CHECK
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.util.system.WebViewUtil
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch


class MangaReadAdapter(
    private val media: Media,
    private val fragment: MangaReadFragment,
    private val mangaReadSources: MangaReadSources
) : RecyclerView.Adapter<MangaReadAdapter.ViewHolder>() {

    var subscribe: MediaDetailsActivity.PopImageButton? = null
    private val ui = SourceHeaderUi(subscribeImageView(fragment.requireContext()))

    fun clearBinding() {
        subscribe = null
    }

    val hiddenScanlators = mutableListOf<String>()
    var scanlatorSelectionListener: ScanlatorSelectionListener? = null
    var options = listOf<String>()
        set(value) {
            field = value
            updateScanlatorDropdown()
        }

    private fun clearCustomValsForMedia(mediaId: String, suffix: String) {
        val customVals = PrefManager.getAllCustomValsForMedia("$mediaId$suffix")
        customVals.forEach { (key) ->
            PrefManager.removeCustomVal(key)
            Log.d("PrefManager", "Removed key: $key")
        }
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
        val offline = !isOnline(fragment.requireContext()) || PrefManager.getVal(PrefName.OfflineMode)

        setupHeaderControls(offline)
        val source = setupSourceDropdown()
        setupSubscribeButton()

        ui.showTorrent = false
        ui.showParty = false
        // read at tap time: the source picked after this bind, not the one it was bound with
        ui.onNested = { showLayoutOptionsDialog(media.selected?.sourceIndex ?: source) }

        handleChapters()
    }

    private fun setupHeaderControls(offline: Boolean) {
        ui.listTitle = R.string.chaps

        ui.onFaq = {
            val intent = Intent(fragment.requireContext(), FAQActivity::class.java)
            startActivity(fragment.requireContext(), intent, null)
        }

        ui.onWrong = {
            SourceSearchDialogFragment().show(
                fragment.requireActivity().supportFragmentManager,
                null
            )
        }

        ui.onListTitleLong = {
            fragment.requireContext().customAlertDialog().apply {
                setTitle(" Delete Progress for all chapters of ${media.nameRomaji}")
                setMessage("This will delete all the locally stored progress for chapters")
                setPosButton(R.string.ok) {
                    clearCustomValsForMedia("${media.id}", "_Chapter")
                    clearCustomValsForMedia("${media.id}", "_Vol")
                    fragment.onStoredProgressCleared()
                    snackString("Deleted the progress of Chapters for ${media.nameRomaji}")
                }
                setNegButton(R.string.no)
                show()
            }
        }

        ui.showSource = !offline
        ui.showWrong = !offline
        ui.showTitle = !offline
    }

    private fun setupSourceDropdown(): Int {
        var source = media.selected!!.sourceIndex.let { if (it >= mangaReadSources.names.size) 0 else it }
        setLanguageList(media.selected!!.langIndex, source)
        updateScanlatorDropdown()
        if (mangaReadSources.names.isNotEmpty() && source in 0 until mangaReadSources.names.size) {
            ui.sourceText = mangaReadSources.names[source]
            mangaReadSources[source].apply {
                ui.titleText = showUserText
                showUserTextListener = { MainScope().launch { ui.titleText = it } }
            }
        }
        hiddenScanlators.clear()
        media.selected?.scanlators?.let {
            hiddenScanlators.addAll(it)
        }
        val displayNames = mangaReadSources.names.filter { it != "Local" }
        ui.sourceNames = displayNames
        ui.onSource = { i ->
            val actualIndex = mangaReadSources.names.indexOf(displayNames[i])
            ui.sourceText = displayNames[i]
            fragment.onSourceChange(actualIndex).apply {
                ui.titleText = showUserText
                showUserTextListener = { MainScope().launch { ui.titleText = it } }
                source = actualIndex
                setLanguageList(0, actualIndex)
            }
            subscribeButton(false)
            val invalidate = actualIndex == mangaReadSources.names.size - 1
            fragment.loadChapters(actualIndex, invalidate)
        }

        ui.onLanguage = { i ->
            (mangaReadSources[source] as? DynamicMangaParser)?.let { ext ->
                ext.sourceLanguage = i
                fragment.onLangChange(i, ext.saveName)
                fragment.onSourceChange(media.selected!!.sourceIndex).apply {
                    ui.titleText = showUserText
                    showUserTextListener = { MainScope().launch { ui.titleText = it } }
                    setLanguageList(i, source)
                }
                subscribeButton(false)
                fragment.loadChapters(media.selected!!.sourceIndex, true)
            }
        }

        ui.onRefresh = { fragment.refreshList() }

        ui.onSettings = {
            (mangaReadSources[source] as? DynamicMangaParser)?.let { ext ->
                fragment.openSettings(ext.extension)
            }
        }
        return source
    }

    private fun setupSubscribeButton() {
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
    }

    private fun setupLayoutOptions() = showLayoutOptionsDialog(media.selected?.sourceIndex ?: 0)

    private fun showLayoutOptionsDialog(source: Int) {
        val context = fragment.requireContext()
        val langs = fragment.availableChapterLanguages()
        val state = SourceOptionsState(
            reversed = media.selected!!.recyclerReversed,
            style = media.selected!!.recyclerStyle ?: PrefManager.getVal(PrefName.MangaDefaultView),
            coverThumbnails = PrefManager.getVal(PrefName.ChapterCoverThumbnails),
            hideLocked = media.selected?.hideLocked ?: false,
            excludedLanguages = media.selected?.excludedLanguages?.toSet() ?: emptySet(),
        )
        val local = media.format == "LOCAL"
        val spec = SourceOptionsSpec(
            styles = listOf(
                StyleOption(0, R.drawable.ic_round_view_list_24, context.getString(R.string.list)),
                StyleOption(1, R.drawable.ic_round_view_comfy_24, context.getString(R.string.compact)),
            ),
            showDownload = !local,
            showWebview = !local,
            showCoverThumbnails = true,
            showHideLocked = !local,
            chapterLanguages = langs,
            resetSummary = context.getString(R.string.clear_stored_chapter),
            onDownload = { showMultiDownloadDialog(state) },
            onWebview = { openSourceWebview(source, state) },
            onReset = { confirmResetProgress() },
        )
        context.customAlertDialog().apply {
            setTitle("Options")
            setCustomView(context.sourceOptionsView(state, spec))
            setPosButton("OK") {
                PrefManager.setVal(PrefName.ChapterCoverThumbnails, state.coverThumbnails)
                val sel = media.selected
                if (sel != null) {
                    sel.hideLocked = state.hideLocked
                    sel.excludedLanguages = state.excludedLanguages.toList()
                    fragment.model.saveSelected(media.id, sel)
                }
                if (state.run) {
                    fragment.onChapterFiltersChanged()
                    fragment.onIconPressed(state.style, state.reversed)
                }
                val value = state.downloadCount.toIntOrNull()
                if (value != null && value > 0) fragment.multiDownload(value)
                if (state.refresh) fragment.loadChapters(source, true)
            }
            setNegButton("Cancel") {
                if (state.refresh) fragment.loadChapters(source, true)
            }
            show()
        }
    }

    private fun openSourceWebview(source: Int, state: SourceOptionsState) {
        if (!WebViewUtil.supportsWebView(fragment.requireContext())) {
            toast(R.string.webview_not_installed)
        }
        if (mangaReadSources.names.isEmpty() || source !in 0 until mangaReadSources.names.size) return
        val sourceHttp = (mangaReadSources[source] as? DynamicMangaParser)?.extension?.sources?.firstOrNull() as? HttpSource
        val url = sourceHttp?.baseUrl ?: return
        state.refresh = true
        val headersMap = try {
            sourceHttp.headers.toMultimap().mapValues { entry -> entry.value.getOrNull(0) ?: "" }
        } catch (e: Exception) {
            emptyMap()
        }
        val intent = Intent(fragment.requireContext(), CookieCatcher::class.java)
            .putExtra("url", url)
            .putExtra("headers", headersMap as HashMap<String, String>)
        startActivity(fragment.requireContext(), intent, null)
    }

    private fun confirmResetProgress() {
        fragment.requireContext().customAlertDialog().apply {
            setTitle(" Delete Progress for all chapters of ${media.nameRomaji}")
            setMessage("This will delete all the locally stored progress for chapters")
            setPosButton(R.string.ok) {
                clearCustomValsForMedia("${media.id}", "_Chapter")
                clearCustomValsForMedia("${media.id}", "_Vol")
                fragment.onStoredProgressCleared()
                snackString("Deleted the progress of Chapters for ${media.nameRomaji}")
            }
            setNegButton(R.string.no)
            show()
        }
    }

    private fun showMultiDownloadDialog(state: SourceOptionsState) {
        val context = fragment.requireContext()
        val input = TextBoxState()
        context.customAlertDialog().apply {
            setTitle("Multi Chapter Downloader")
            setMessage("Enter the number of chapters to download")
            setCustomView(context.textBoxView(input, "Number", singleLine = true, numberMaxLength = 4))
            setPosButton(R.string.ok) {
                val value = input.text.toIntOrNull()
                if (value != null && value > 0) state.downloadCount = value.toString() else toast("Please enter a valid number")
            }
            setNegButton(R.string.cancel)
            show()
        }
    }

    private var subscribeEnabled = false

    fun subscribeButton(enabled: Boolean) {
        subscribeEnabled = enabled
        subscribe?.enabled(enabled)
    }

    // Chips
    fun updateChips(limit: Int, names: Array<String>, arr: Array<Int>, selected: Int = 0) {
        ui.chipLabels.clear()
        ui.chipLabels.addAll(ani.dantotsu.util.PaginationChipHelper.labels(limit, names, arr))
        ui.chipSelected = selected
        ui.onChip = { position ->
            val last = if (position + 1 == arr.size) names.size else limit * (position + 1)
            fragment.onChipClicked(position, limit * position, last - 1)
        }
    }

    fun clearChips() {
        ui.chipLabels.clear()
    }

    fun handleChapters() {
        val rawChapters = media.manga?.chapters
        if (rawChapters.isNullOrEmpty()) {
            ui.continueText = null
            ui.notFoundText = null
            clearChips()
            ui.progressVisible = true
            return
        }

        val metaSnap = ExtensionMetaCache.getForMedia(media.id)
        ui.showSourceInfo = metaSnap != null && media.origin != ani.dantotsu.connections.MediaServiceType.EXTENSIONS.id
        ui.onSourceInfo = {
            ExtensionMetaCache.getForMedia(media.id)?.let { snap ->
                SMangaAboutSheet.show(fragment.parentFragmentManager, snap) { related ->
                    fragment.onRelatedTitleClick(related)
                }
            }
        }
        val filteredChapters = rawChapters.filter { chapter ->
            if (mangaReadSources[media.selected!!.sourceIndex] is OfflineMangaParser) {
                true
            } else {
                val groups = chapter.value.scanlators.ifEmpty { listOf(chapter.value.scanlator ?: "Unknown") }
                groups.any { it !in hiddenScanlators }
            }
        }

        val continueChap = findContinueChapter(filteredChapters)
        bindContinueChapter(continueChap, filteredChapters)
        ui.progressVisible = false

        handleMissingSourceSearch(filteredChapters.isNotEmpty())
    }

    private fun findContinueChapter(filteredChapters: Map<String, ani.dantotsu.media.manga.MangaChapter>): ani.dantotsu.media.manga.MangaChapter? {
        val anilistEp = (media.userProgress ?: 0).plus(1)
        val appEp = PrefManager.getNullableCustomVal(
            "${media.id}_current_chp",
            null,
            String::class.java
        )?.let { MediaNameAdapter.findChapterNumber(it)?.toInt() ?: it.toIntOrNull() }
            ?: PrefManager.getNullableCustomVal("${media.id}_current_chp_num", null, String::class.java)?.toIntOrNull()
            ?: 1

        val maxAvailableChapter = filteredChapters.values.maxOfOrNull {
            MediaNameAdapter.findChapterNumber(it.number) ?: 0f
        } ?: filteredChapters.size.toFloat()

        if (media.userProgress != null && media.userProgress!!.toFloat() >= maxAvailableChapter && (media.userProgress ?: 0) >= appEp) {
            return null
        }

        val targetChpNum = (if (anilistEp > appEp) anilistEp else appEp).toFloat()
        return filteredChapters.values.find { ch ->
            val num = MediaNameAdapter.findChapterNumber(ch.number)
            num != null && (num == targetChpNum || num.toInt() == targetChpNum.toInt())
        } ?: filteredChapters.values.elementAtOrNull(targetChpNum.toInt() - 1)
    }

    private fun bindContinueChapter(
        initialContinueChap: ani.dantotsu.media.manga.MangaChapter?,
        filteredChapters: Map<String, ani.dantotsu.media.manga.MangaChapter>
    ) {
        var continueChap = initialContinueChap
        if (continueChap == null) {
            ui.continueText = null
            return
        }
        ui.continueProgress = episodeProgressFraction(media.id, continueChap.number)
        if ((ui.continueProgress ?: 0f) > 0.8f) {
            val chapterList = filteredChapters.values.toList()
            val currIdx = chapterList.indexOf(continueChap)
            if (currIdx != -1 && currIdx + 1 < chapterList.size) {
                continueChap = chapterList[currIdx + 1]
                ui.continueProgress = episodeProgressFraction(media.id, continueChap.number)
            } else {
                continueChap = null
            }
        }

        val chap = continueChap
        if (chap != null) {
            ui.continueImageFile = null
            ui.continueImageUrl = media.banner ?: media.cover
            ui.continueFiller = false
            ui.continueText = fragment.requireContext().getString(
                R.string.continue_chapter,
                chap.number,
                if (!chap.title.isNullOrEmpty()) chap.title else ""
            )
            ui.onContinue = { fragment.onMangaChapterClick(chap) }
            if (fragment.continueEp && (ui.continueProgress ?: 0f) < 0.8f) {
                fragment.onMangaChapterClick(chap)
                fragment.continueEp = false
            }
        } else {
            ui.continueText = null
        }
    }

    private fun handleMissingSourceSearch(sourceFound: Boolean) {
        val isDownloadedSource = mangaReadSources[media.selected!!.sourceIndex] is OfflineMangaParser
        val context = fragment.requireContext()
        ui.notFoundText = when {
            sourceFound -> null
            isDownloadedSource -> context.getString(R.string.download_not_found)
            else -> context.getString(R.string.source_not_found)
        }

        if (!sourceFound && PrefManager.getVal(PrefName.SearchSources)) {
            if (ui.sourceNames.size > media.selected!!.sourceIndex + 1) {
                val nextIndex = media.selected!!.sourceIndex + 1
                ui.sourceText = ui.sourceNames[nextIndex]
                fragment.onSourceChange(nextIndex).apply {
                    ui.titleText = showUserText
                    showUserTextListener = { MainScope().launch { ui.titleText = it } }
                    setLanguageList(0, nextIndex)
                }
                subscribeButton(false)
                val invalidate = nextIndex == mangaReadSources.names.size - 1
                fragment.loadChapters(nextIndex, invalidate)
            }
        }
    }

    private fun setLanguageList(lang: Int, source: Int) {
        if (mangaReadSources is MangaSources && source in mangaReadSources.names.indices) {
            val parser = mangaReadSources[source] as? DynamicMangaParser
            if (parser != null) {
                parser.sourceLanguage = lang
                ui.languageText = try {
                    parser.extension.sources[lang].lang
                } catch (e: IndexOutOfBoundsException) {
                    parser.extension.sources.firstOrNull()?.lang ?: "Unknown"
                }
                val names = parser.extension.sources.map { LanguageMapper.getLanguageName(it.legacyLang) }
                ui.languageNames = names
                ui.languageVisible = names.size > 1
            }
        }
    }

    fun updateScanlatorDropdown() {
        if (options.size > 1) {
            ui.scanlatorVisible = true
            ui.scanlatorHint = currActivity()?.getString(R.string.scanlator) ?: ""

            val allText = currActivity()?.getString(R.string.all_scanlators) ?: "All Scanlators"
            ui.scanlatorNames = listOf(allText) + options
            ui.scanlatorText = if (hiddenScanlators.isEmpty() || hiddenScanlators.size >= options.size) {
                allText
            } else {
                options.firstOrNull { it !in hiddenScanlators } ?: allText
            }
            ui.onScanlator = { i ->
                if (i == 0) {
                    hiddenScanlators.clear()
                } else {
                    val selectedOption = options.getOrNull(i - 1)
                    hiddenScanlators.clear()
                    if (selectedOption != null) {
                        hiddenScanlators.addAll(options.filter { it != selectedOption })
                    }
                }
                fragment.onScanlatorChange(hiddenScanlators)
                scanlatorSelectionListener?.onScanlatorsSelected()
            }
        } else {
            ui.scanlatorVisible = false
        }
    }

    override fun getItemCount(): Int = 1

    inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view)
}

interface ScanlatorSelectionListener {
    fun onScanlatorsSelected()
}
