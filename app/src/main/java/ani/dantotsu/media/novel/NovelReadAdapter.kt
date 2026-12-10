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
import ani.dantotsu.R
import ani.dantotsu.media.SourceOptionsSpec
import ani.dantotsu.media.SourceOptionsState
import ani.dantotsu.media.StyleOption
import ani.dantotsu.media.sourceOptionsView
import ani.dantotsu.util.TextBoxState
import ani.dantotsu.util.textBoxView
import ani.dantotsu.databinding.ItemNovelHeaderBinding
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

    var progress: View? = null
    var _binding: ItemNovelHeaderBinding? = null

    fun clearBinding() {
        _binding = null
        progress = null
    }

    override fun onViewRecycled(holder: ViewHolder) {
        super.onViewRecycled(holder)
        _binding = null
        progress = null
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NovelReadAdapter.ViewHolder {
        val binding =
            ItemNovelHeaderBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        progress = binding.progress.root
        return ViewHolder(binding)
    }

    private val imm = fragment.requireContext()
        .getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val binding = holder.binding
        _binding = binding
        progress = binding.progress.root

        binding.faqbutton.setOnClickListener {
            startActivity(
                fragment.requireContext(),
                Intent(fragment.requireContext(), FAQActivity::class.java),
                null
            )
        }

        val isLocal = media.format == "LOCAL" || media.format == "LOCAL_NOVEL"
        if (isLocal) {
            bindLocalHeader(binding)
        } else {
            bindRemoteHeader(binding)
        }
    }

    private fun bindLocalHeader(binding: ItemNovelHeaderBinding) {
        binding.novelSourceContainer.visibility = View.GONE
        binding.divider.visibility = View.GONE
        binding.searchBar.visibility = View.GONE
        binding.novelLocalHeader.visibility = View.VISIBLE
        binding.novelLocalFilter.setOnClickListener {
            showFilterDialog()
        }
    }

    private fun bindRemoteHeader(binding: ItemNovelHeaderBinding) {
        val search = setupNovelSearch(binding)
        setupNovelSourceSelection(binding, search)
        setupNovelActionButtons(binding)
    }

    private fun setupNovelSearch(binding: ItemNovelHeaderBinding): () -> Boolean {
        fun search(): Boolean {
            val query = binding.searchBarText.text.toString()
            val source = media.selected!!.sourceIndex.let { if (it >= novelReadSources.names.size) 0 else it }
            fragment.source = source
            binding.searchBarText.clearFocus()
            imm.hideSoftInputFromWindow(binding.searchBarText.windowToken, 0)
            fragment.search(query, source, true)
            return true
        }

        binding.searchBarText.setText(fragment.searchQuery)
        binding.searchBarText.setOnEditorActionListener { _, actionId, _ ->
            when (actionId) {
                IME_ACTION_SEARCH -> search()
                else -> false
            }
        }
        binding.searchBar.setEndIconOnClickListener { search() }
        return ::search
    }

    private fun setupNovelSourceSelection(binding: ItemNovelHeaderBinding, search: () -> Boolean) {
        val source = media.selected!!.sourceIndex.let { if (it >= novelReadSources.names.size) 0 else it }
        if (novelReadSources.names.isNotEmpty() && source in 0 until novelReadSources.names.size) {
            binding.mediaSource.setText(novelReadSources.names[source], false)
        }
        val displayNames = novelReadSources.names.filter { it != "Local" }
        binding.mediaSource.setAdapter(
            ArrayAdapter(
                fragment.requireContext(),
                R.layout.item_dropdown,
                displayNames
            )
        )
        updateLayoutForSource(binding, source)

        binding.mediaSource.setOnItemClickListener { _, _, i, _ ->
            val actualIndex = novelReadSources.names.indexOf(displayNames[i])
            fragment.onSourceChange(actualIndex)
            updateLayoutForSource(binding, actualIndex)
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

    private fun updateLayoutVisibility(binding: ItemNovelHeaderBinding, isLocal: Boolean, isLnReader: Boolean) {
        val searchVisible = !isLocal && !isLnReader
        binding.searchBar.isVisible = searchVisible
        binding.divider.isGone = isLocal
        binding.wrongTitleButton.isGone = isLocal
        binding.mediaSourceTitle.isGone = isLocal
        binding.mediaSourceTitle.text = "Found : ${media.name ?: media.nameRomaji}"
        binding.mediaSourceTitle.isSelected = true
        binding.chaptersHeaderRow.isVisible = true
    }

    private fun updateLayoutForSource(binding: ItemNovelHeaderBinding, idx: Int) {
        val isLocal = isLocalSource(idx)
        val isLnReader = isLnReaderSource(idx)
        updateLayoutVisibility(binding, isLocal, isLnReader)
        binding.mediaSourceSettings.isVisible = false
    }

    private fun setupNovelActionButtons(binding: ItemNovelHeaderBinding) {
        binding.mediaNestedButton.setOnClickListener {
            showFilterDialog()
        }

        binding.wrongTitleButton.setOnClickListener {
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
        if (progress == null) return
        val lastReadName = PrefManager.getCustomVal("${media.id}_last_read_volume", "")

        var continueNovel: ShowResponse? = null
        if (lastReadName.isNotBlank() && responses.isNotEmpty()) {
            continueNovel = responses.firstOrNull { it.name == lastReadName } ?: responses.first()
        } else if (responses.isNotEmpty()) {
            continueNovel = responses.first()
        }

        val binding = ItemNovelHeaderBinding.bind(progress!!.parent as View)
        if (continueNovel != null) {
            binding.sourceContinue.visibility = View.VISIBLE
            binding.itemMediaImage.loadImage(media.banner ?: media.cover)
            binding.mediaSourceContinueText.text = fragment.getString(R.string.continue_reading) + "\n" + continueNovel.name
            binding.sourceContinue.setOnClickListener {
                fragment.onNovelClick(continueNovel)
            }
        } else {
            binding.sourceContinue.visibility = View.GONE
        }
    }

    fun updateChips(limit: Int, names: Array<String>, arr: Array<Int>, selected: Int = 0) {
        val binding = _binding
        if (binding != null) {
            ani.dantotsu.util.PaginationChipHelper.buildChips(
                context = fragment.requireContext(),
                chipGroup = binding.mediaSourceChipGroup,
                scrollView = binding.mediaWatchChipScroll,
                limit = limit,
                names = names,
                arr = arr,
                selected = selected,
                onChipClicked = { position, start, end ->
                    fragment.onChipClicked(position, start, end)
                }
            )
        }
    }

    fun clearChips() {
        _binding?.mediaSourceChipGroup?.removeAllViews()
    }

    fun startLoading() {
        _binding?.sourceContinue?.visibility = View.GONE
        _binding?.sourceNotFound?.visibility = View.GONE
        _binding?.faqbutton?.visibility = View.GONE
        clearChips()
        progress?.visibility = View.VISIBLE
    }

    fun handleSourceNotFound(isEmpty: Boolean) {
        _binding?.sourceNotFound?.isGone = !isEmpty
        _binding?.faqbutton?.isGone = !isEmpty
    }

    override fun getItemCount(): Int = 1

    inner class ViewHolder(val binding: ItemNovelHeaderBinding) :
        RecyclerView.ViewHolder(binding.root)
}