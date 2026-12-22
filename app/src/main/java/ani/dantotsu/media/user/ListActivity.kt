package ani.dantotsu.media.user

import android.os.Bundle
import android.view.Window
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.getThemeColor
import ani.dantotsu.hideSystemBarsExtendView
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.ui.tv.rememberTvEditState
import ani.dantotsu.ui.tv.tvClickToEdit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ListActivity : AppCompatActivity() {
    private val scope = lifecycleScope
    private var selectedTabIdx by mutableIntStateOf(0)
    private var tabTitles by mutableStateOf<List<String>>(emptyList())
    private var pagerAdapter by mutableStateOf<ListViewPagerAdapter?>(null)
    private var loading by mutableStateOf(true)
    private var searchOpen by mutableStateOf(false)
    private var searchText by mutableStateOf("")
    private var sortOpen by mutableStateOf(false)
    private var filterOpen by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()

        val surfaceColor = getThemeColor(com.google.android.material.R.attr.colorSurface)
        window.statusBarColor = surfaceColor
        window.navigationBarColor = surfaceColor
        val immersive = PrefManager.getVal<Boolean>(PrefName.ImmersiveMode)
        if (!immersive) {
            window.statusBarColor = ContextCompat.getColor(this, R.color.nav_bg_inv)
        } else {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            hideSystemBarsExtendView()
        }

        val anime = intent.getBooleanExtra("anime", true)
        val isNovelExtra = if (intent.hasExtra("isNovel")) intent.getBooleanExtra("isNovel", false) else null
        val listTypeLabel = when {
            anime -> getString(R.string.anime)
            isNovelExtra == true -> getString(R.string.novel)
            else -> getString(R.string.manga)
        }
        val title = getString(R.string.user_list, intent.getStringExtra("username"), listTypeLabel)
        val model: ListViewModel by viewModels()

        setContent {
            DantotsuTheme {
                ListShell(
                    title = title,
                    actions = listOf(
                        ListAction(R.drawable.ic_round_search_24, getString(R.string.search)) {
                            searchOpen = !searchOpen
                            if (!searchOpen) {
                                searchText = ""
                                model.unfilterLists()
                            }
                        },
                        ListAction(R.drawable.ic_shuffle_24, getString(R.string.random_selection)) {
                            (supportFragmentManager.findFragmentByTag("f$selectedTabIdx") as? ListFragment)?.randomOptionClick()
                        },
                    ),
                    tabs = tabTitles,
                    selectedTab = selectedTabIdx,
                    onTabSelected = { selectedTabIdx = it },
                    adapter = pagerAdapter,
                    loading = loading,
                    // edge-to-edge is forced on new Android, so the bar is padded in both modes
                    topInset = true,
                    extraActions = {
                        androidx.compose.foundation.layout.Box {
                            Icon(
                                painterResource(R.drawable.ic_round_filter_alt_24), getString(R.string.filter),
                                tint = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(40.dp).clickable { filterOpen = true }.padding(8.dp),
                            )
                            ani.dantotsu.ui.components.AppDropdownMenu(filterOpen, { filterOpen = false }) {
                                DropdownMenuItem(text = { Text("All") }, onClick = { model.unfilterLists(); filterOpen = false })
                                val genres = model.getAllGenres()
                                if (genres.isNotEmpty()) {
                                    HorizontalDivider()
                                    Text("Filter by Genre", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                                    genres.forEach { g ->
                                        DropdownMenuItem(text = { Text(g) }, onClick = { model.filterLists(g); filterOpen = false })
                                    }
                                }
                                val tags = model.getAllTags()
                                if (tags.isNotEmpty()) {
                                    HorizontalDivider()
                                    Text("Filter by Tag", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                                    tags.forEach { t ->
                                        DropdownMenuItem(text = { Text(t) }, onClick = { model.filterListsByTag(t); filterOpen = false })
                                    }
                                }
                            }
                        }
                        androidx.compose.foundation.layout.Box {
                            Icon(
                                painterResource(R.drawable.ic_round_sort_24), getString(R.string.sort_by),
                                tint = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(40.dp).clickable { sortOpen = true }.padding(8.dp),
                            )
                            ani.dantotsu.ui.components.AppDropdownMenu(sortOpen, { sortOpen = false }) {
                                listOf(
                                    R.string.sort_by_score to "score",
                                    R.string.sort_by_title to "title",
                                    R.string.sort_by_release_date to "release",
                                    R.string.sort_by_last_updated to "updatedAt",
                                ).forEach { (label, sort) ->
                                    DropdownMenuItem(text = { Text(getString(label)) }, onClick = {
                                        sortOpen = false
                                        PrefManager.setVal(
                                            if (anime) PrefName.AnimeListSortOrder else PrefName.MangaListSortOrder, sort
                                        )
                                        loading = true
                                        pagerAdapter = null
                                        scope.launch {
                                            withContext(Dispatchers.IO) {
                                                model.loadLists(anime, intent.getIntExtra("userId", 0), sort, isNovelExtra)
                                            }
                                        }
                                    })
                                }
                            }
                        }
                    },
                    searchRow = {
                        if (searchOpen) {
                            val editState = rememberTvEditState()
                            OutlinedTextField(
                                value = searchText,
                                onValueChange = { searchText = it; model.searchLists(it) },
                                readOnly = editState.readOnly,
                                singleLine = true,
                                label = { Text(getString(R.string.search)) },
                                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.onBackground,
                                    unfocusedBorderColor = MaterialTheme.colorScheme.onBackground,
                                    focusedLabelColor = MaterialTheme.colorScheme.onBackground,
                                    cursorColor = MaterialTheme.colorScheme.onBackground,
                                ),
                                trailingIcon = { Icon(painterResource(R.drawable.ic_round_search_24), null) },
                                textStyle = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                                shape = RoundedCornerShape(28.dp),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).tvClickToEdit(editState),
                            )
                        }
                    },
                )
            }
        }

        model.getLists().observe(this) {
            val defaultKeys = listOf(
                "Reading", "Watching", "Completed", "Paused", "Dropped", "Planning", "Favourites", "Rewatching", "Rereading", "All"
            )
            val userKeys: Array<String> = resources.getStringArray(R.array.keys)
            if (it != null) {
                loading = false
                val keys = it.keys.toList().map { key -> userKeys.getOrNull(defaultKeys.indexOf(key)) ?: key }
                val values = it.values.toList()
                tabTitles = keys.indices.map { i -> "${keys[i]} (${values[i].size})" }
                pagerAdapter = ListViewPagerAdapter(it.size, false, this)
            }
        }

        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(true) }
        live.observe(this) {
            if (it) {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        model.loadLists(anime, intent.getIntExtra("userId", 0), isNovel = isNovelExtra)
                    }
                    live.postValue(false)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        Refresh.activity.remove(this.hashCode())
    }
}
