package ani.dantotsu.media

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.ui.components.ComposeItemHolder
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.AnilistSearch.SearchType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefManager.asLiveClass
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.saving.SharedPreferenceClassLiveData
import java.io.Serializable

data class SearchHistory(val search: String, val time: Long) : Serializable {
    companion object {
        private const val serialVersionUID = 1L
    }
}

class SearchHistoryAdapter(type: SearchType, private val searchClicked: (String) -> Unit) :
    ListAdapter<String, ComposeItemHolder>(
        DIFF_CALLBACK_INSTALLED
    ) {
    private var searchHistoryLiveData: SharedPreferenceClassLiveData<List<SearchHistory>>? = null
    private var searchHistory: MutableList<SearchHistory>? = null
    private var historyType: PrefName = when (type) {
        SearchType.ANIME -> PrefName.SortedAnimeSH
        SearchType.MANGA -> PrefName.SortedMangaSH
        SearchType.CHARACTER -> PrefName.SortedCharacterSH
        SearchType.STAFF -> PrefName.SortedStaffSH
        SearchType.STUDIO -> PrefName.SortedStudioSH
        SearchType.USER -> PrefName.SortedUserSH
    }

    private fun MutableList<SearchHistory>?.sorted(): List<String>? =
        this?.sortedByDescending { it.time }?.map { it.search }

    init {
        searchHistoryLiveData =
            PrefManager.getLiveVal(historyType, mutableListOf<SearchHistory>()).asLiveClass()
        searchHistoryLiveData?.observeForever { data ->
            searchHistory = data.toMutableList()
            submitList(searchHistory?.sorted())
        }
    }

    fun remove(item: String) {
        searchHistory?.let { list ->
            list.removeAll { it.search == item }
        }
        PrefManager.setVal(historyType, searchHistory)
        submitList(searchHistory?.sorted())
    }

    fun add(item: String) {
        val maxSize = 25
        if (searchHistory?.any { it.search == item } == true || item.isBlank()) return
        if (PrefManager.getVal(PrefName.Incognito)) return
        searchHistory?.add(SearchHistory(item, System.currentTimeMillis()))
        if ((searchHistory?.size ?: 0) > maxSize) {
            searchHistory?.removeAt(
                searchHistory?.sorted()?.lastIndex ?: 0
            )
        }
        submitList(searchHistory?.sorted())
        PrefManager.setVal(historyType, searchHistory)
    }

    fun clearHistory() {
        searchHistory?.clear()
        PrefManager.setVal(historyType, searchHistory)
        submitList(searchHistory?.sorted())
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ComposeItemHolder =
        ComposeItemHolder.create(parent)

    override fun onBindViewHolder(holder: ComposeItemHolder, position: Int) {
        val item = getItem(position)
        holder.show {
            Row(
                Modifier.fillMaxWidth().padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    item, color = MaterialTheme.colorScheme.onBackground, fontSize = 15.sp,
                    fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).clickable { searchClicked(item) },
                )
                Icon(
                    painterResource(R.drawable.ic_round_close_24), null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.clickable { remove(item) },
                )
            }
        }
    }

    companion object {
        val DIFF_CALLBACK_INSTALLED = object : DiffUtil.ItemCallback<String>() {
            override fun areItemsTheSame(
                oldItem: String,
                newItem: String
            ): Boolean {
                return oldItem == newItem
            }

            override fun areContentsTheSame(
                oldItem: String,
                newItem: String
            ): Boolean {
                return oldItem == newItem
            }
        }
    }
}
