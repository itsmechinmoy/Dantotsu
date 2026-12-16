package ani.dantotsu.media.novel

import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.ImageButton
import androidx.core.content.ContextCompat.startActivity
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.DropdownAdapter
import ani.dantotsu.R
import ani.dantotsu.media.SourceOptionsSpec
import ani.dantotsu.media.SourceOptionsState
import ani.dantotsu.media.StyleOption
import ani.dantotsu.media.sourceOptionsView
import ani.dantotsu.util.TextBoxState
import ani.dantotsu.util.textBoxView
import ani.dantotsu.media.Media
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.loadImage
import ani.dantotsu.parsers.NovelReadSources
import ani.dantotsu.others.webview.CookieCatcher
import ani.dantotsu.settings.FAQActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.customAlertDialog
import eu.kanade.tachiyomi.util.system.WebViewUtil

class NovelReadAdapter(
    private val media: Media,
    private val fragment: NovelReadFragment,
    private val novelReadSources: NovelReadSources
) : RecyclerView.Adapter<NovelReadAdapter.ViewHolder>() {

    private val ui = NovelHeaderUi()

    fun hideProgress() {
        ui.progressVisible = false
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NovelReadAdapter.ViewHolder {
        val density = parent.resources.displayMetrics.density
        val view = androidx.compose.ui.platform.ComposeView(parent.context).apply {
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = (-24 * density).toInt()
                marginEnd = (-24 * density).toInt()
            }
            setViewCompositionStrategy(androidx.compose.ui.platform.ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { ani.dantotsu.ui.theme.DantotsuTheme { NovelHeader(ui) } }
        }
        return ViewHolder(view)
    }

    private val imm = fragment.requireContext()
        .getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        ui.onFaq = {
            startActivity(
                fragment.requireContext(),
                Intent(fragment.requireContext(), FAQActivity::class.java),
                null
            )
        }

        val isLocal = media.format == "LOCAL" || media.format == "LOCAL_NOVEL"
        if (isLocal) {
            bindLocalHeader()
        } else {
            bindRemoteHeader()
        }
    }

    private fun bindLocalHeader() {
        ui.showSourceContainer = false
        ui.showDivider = false
        ui.showSearch = false
        ui.showLocalHeader = true
        ui.onOptions = { showFilterDialog() }
    }

    private fun bindRemoteHeader() {
        val search = setupNovelSearch()
        setupNovelSourceSelection(search)
        setupNovelActionButtons()
    }

    private fun setupNovelSearch(): () -> Boolean {
        fun search(): Boolean {
            val source = media.selected!!.sourceIndex.let { if (it >= novelReadSources.names.size) 0 else it }
            fragment.source = source
            fragment.search(ui.query, source, true)
            return true
        }

        ui.query = fragment.searchQuery ?: ""
        ui.onSearch = { search() }
        return ::search
    }

    private fun setupNovelSourceSelection(search: () -> Boolean) {
        val source = media.selected!!.sourceIndex.let { if (it >= novelReadSources.names.size) 0 else it }
        if (novelReadSources.names.isNotEmpty() && source in 0 until novelReadSources.names.size) {
            ui.sourceText = novelReadSources.names[source]
        }
        val displayNames = novelReadSources.names.filter { it != "Local" }
        ui.sourceNames = displayNames
        updateLayoutForSource(source)

        ui.onSource = { i ->
            val actualIndex = novelReadSources.names.indexOf(displayNames[i])
            ui.sourceText = displayNames[i]
            fragment.onSourceChange(actualIndex)
            updateLayoutForSource(actualIndex)
            search()
        }
    }

    private fun isLocalSource(idx: Int): Boolean {
        if (idx !in novelReadSources.names.indices) return false
        val name = novelReadSources.names[idx]
        return name == "Local" || name == "Downloaded"
    }

    private fun isLnReaderSource(idx: Int): Boolean {
        return idx in novelReadSources.names.indices &&
                novelReadSources[idx] is ani.dantotsu.parsers.HtmlNovelParser
    }

    private fun updateLayoutVisibility(isLocal: Boolean, isLnReader: Boolean) {
        ui.showSearch = !isLocal && !isLnReader
        ui.showDivider = !isLocal
        ui.showWrong = !isLocal
        ui.showTitle = !isLocal
        ui.titleText = "Found : ${media.name ?: media.nameRomaji}"
        ui.showChaptersRow = true
    }

    private fun updateLayoutForSource(idx: Int) {
        updateLayoutVisibility(isLocalSource(idx), isLnReaderSource(idx))
    }

    private fun setupNovelActionButtons() {
        ui.onOptions = { showFilterDialog() }
        ui.onWrong = {
            val dialog = ani.dantotsu.media.SourceSearchDialogFragment().apply {
                isNovel = true
                media = fragment.media
                onSourceSelected = { selected ->
                    val isLnReader = fragment.model.novelSources[fragment.source] is ani.dantotsu.parsers.HtmlNovelParser
                    if (isLnReader) {
                        fragment.overrideNovelSource(selected, fragment.source)
                    } else {
                        fragment.resetChapterState()
                        fragment.onNovelClick(selected)
                    }
                }
            }
            dialog.show(fragment.requireActivity().supportFragmentManager, "SourceSearchDialogFragment")
        }
    }

    private fun showFilterDialog() {
        val context = fragment.requireContext()
        val state = SourceOptionsState(reversed = fragment.reverse, style = fragment.style)
        val currentSource = fragment.source
        val names = novelReadSources.names
        val isLocalSource = currentSource in 0 until names.size && (names[currentSource] == "Local" || names[currentSource] == "Downloaded")
        val spec = SourceOptionsSpec(
            styles = listOf(
                StyleOption(0, R.drawable.ic_round_view_list_24, context.getString(R.string.list)),
                StyleOption(1, R.drawable.ic_round_view_comfy_24, context.getString(R.string.compact)),
                StyleOption(2, R.drawable.ic_round_grid_view_24, "Cover"),
            ),
            showDownload = fragment.media.format != "LOCAL",
            showWebview = !isLocalSource,
            resetSummary = "Clear stored chapter details",
            onDownload = { showMultiDownloadDialog(state) },
            onWebview = { openSourceWebview() },
            onReset = { confirmResetProgress() },
        )
        context.customAlertDialog().apply {
            setTitle("Options")
            setCustomView(context.sourceOptionsView(state, spec))
            setPosButton(R.string.ok) {
                if (state.run) fragment.onLayoutChanged(state.style, state.reversed)
            }
            setNegButton(R.string.cancel)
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
                if (value != null && value > 0) {
                    state.downloadCount = value.toString()
                    fragment.multiDownload(value)
                } else {
                    ani.dantotsu.toast("Please enter a valid number")
                }
            }
            setNegButton(R.string.cancel)
            show()
        }
    }

    private fun openSourceWebview() {
        if (!WebViewUtil.supportsWebView(fragment.requireContext())) {
            ani.dantotsu.toast(R.string.webview_not_installed)
            return
        }
        val src = fragment.source
        if (novelReadSources.names.isEmpty() || src !in 0 until novelReadSources.names.size) return
        val url = novelReadSources[src]?.hostUrl?.takeIf { it.isNotBlank() && it != "Empty" && it != "Offline" } ?: return
        val intent = Intent(fragment.requireContext(), CookieCatcher::class.java)
            .putExtra("url", url)
            .putExtra("headers", hashMapOf<String, String>())
        fragment.requireContext().startActivity(intent)
    }

    private fun confirmResetProgress() {
        fragment.requireContext().customAlertDialog().apply {
            setTitle("Delete Progress for all chapters of ${fragment.media.nameRomaji}")
            setMessage("This will delete all the locally stored progress for chapters")
            setPosButton(R.string.ok) {
                val prefix = "${fragment.media.id}_"
                val regex = Regex("^${prefix}\\d+$")
                PrefManager.getAllCustomValsForMedia(prefix)
                    .keys
                    .filter { it.matches(regex) }
                    .onEach { key -> PrefManager.removeCustomVal(key) }
                ani.dantotsu.snackString("Deleted the progress of Chapters for ${fragment.media.nameRomaji}")
            }
            setNegButton(R.string.no)
            show()
        }
    }

    fun updateContinue(responses: List<ShowResponse>) {
        val lastReadName = PrefManager.getCustomVal("${media.id}_last_read_volume", "")

        var continueNovel: ShowResponse? = null
        if (lastReadName.isNotBlank() && responses.isNotEmpty()) {
            continueNovel = responses.firstOrNull { it.name == lastReadName } ?: responses.first()
        } else if (responses.isNotEmpty()) {
            continueNovel = responses.first()
        }

        if (continueNovel != null) {
            ui.continueImage = media.banner ?: media.cover
            ui.continueText = fragment.getString(R.string.continue_reading) + "\n" + continueNovel.name
            ui.onContinue = { fragment.onNovelClick(continueNovel) }
        } else {
            ui.continueText = null
        }
    }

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

    fun startLoading() {
        ui.continueText = null
        ui.sourceNotFound = false
        clearChips()
        ui.progressVisible = true
    }

    fun handleSourceNotFound(isEmpty: Boolean) {
        ui.sourceNotFound = isEmpty
    }

    override fun getItemCount(): Int = 1

    inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view)
}
