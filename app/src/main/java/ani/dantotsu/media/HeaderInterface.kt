package ani.dantotsu.media

import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.ui.theme.DantotsuTheme
import kotlinx.coroutines.launch

abstract class HeaderInterface : RecyclerView.Adapter<HeaderInterface.SearchHeaderViewHolder>() {
    private val itemViewType = 6969
    var search: Runnable? = null
    var requestFocus: Runnable? = null
    protected lateinit var searchHistoryAdapter: SearchHistoryAdapter
    protected lateinit var ui: SearchHeaderUi

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SearchHeaderViewHolder {
        val context = parent.context
        val history = RecyclerView(context).apply { layoutManager = LinearLayoutManager(context) }
        val headerUi = SearchHeaderUi(history)
        val view = ComposeView(context).apply {
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                // item_search_header cancelled the list's 16dp side padding
                val side = (-16 * context.resources.displayMetrics.density).toInt()
                marginStart = side
                marginEnd = side
            }
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { DantotsuTheme { SearchHeader(headerUi) } }
        }
        return SearchHeaderViewHolder(headerUi, view)
    }

    fun setHistoryVisibility(visible: Boolean) {
        if (!::ui.isInitialized) return
        ui.historyMode = visible
        if (visible) updateClearHistoryVisibility()
    }

    protected fun updateClearHistoryVisibility() {
        ui.hasHistory = searchHistoryAdapter.itemCount > 0
    }

    /** Wires the history list to the query field and keeps the "clear" button in sync with it. */
    protected fun bindHistoryList(type: ani.dantotsu.connections.anilist.AnilistSearch.SearchType) {
        searchHistoryAdapter = SearchHistoryAdapter(type) { ui.setQuery(it, notify = true, cursorAtEnd = true) }
        searchHistoryAdapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onChanged() = updateClearHistoryVisibility()
            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = updateClearHistoryVisibility()
            override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = updateClearHistoryVisibility()
        })
        ui.historyList.adapter = searchHistoryAdapter
    }

    /** Runs [searchTitle] and flips between history and results as the text changes. */
    protected fun bindQueryChanges(activity: SearchActivity, searchTitle: () -> Unit) {
        ui.onSearch = searchTitle
        ui.onQueryChanged = { text ->
            if (text.isBlank()) {
                activity.emptyMediaAdapter()
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).let { scope ->
                    scope.launch {
                        kotlinx.coroutines.delay(200)
                        activity.runOnUiThread { setHistoryVisibility(true) }
                    }
                }
            } else {
                setHistoryVisibility(false)
                searchTitle()
            }
        }
        ui.onClearHistory = { searchHistoryAdapter.clearHistory() }
        search = Runnable { searchTitle() }
        requestFocus = Runnable { ui.requestFocus() }
    }

    fun addHistory() {
        if (::searchHistoryAdapter.isInitialized && ui.queryText.isNotBlank()) {
            searchHistoryAdapter.add(ui.queryText)
        }
    }

    inner class SearchHeaderViewHolder(val ui: SearchHeaderUi, view: ComposeView) :
        RecyclerView.ViewHolder(view)

    override fun getItemCount(): Int = 1

    override fun getItemViewType(position: Int): Int {
        return itemViewType
    }
}
