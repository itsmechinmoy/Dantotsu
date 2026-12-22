package ani.dantotsu.forum

import androidx.compose.material3.FilterChipDefaults
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import ani.dantotsu.ui.components.ProgressSpinner
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.ForumThread
import ani.dantotsu.initActivity
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.components.uniqueKeys
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.util.ActivityMarkdownCreator
import ani.dantotsu.util.TextBoxState
import ani.dantotsu.util.customAlertDialog
import ani.dantotsu.util.textBoxView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ForumActivity : AppCompatActivity() {

    private val threads = mutableStateListOf<ForumThread>()
    private var currentPage = 1
    private var hasNextPage = true
    private var isLoading = false
    private var loading by mutableStateOf(false)
    private var refreshing by mutableStateOf(false)
    private var empty by mutableStateOf(false)
    private var selectedCategoryId by mutableStateOf<Int?>(null)
    private var currentSearch: String? = null

    private val categories = listOf(
        "All" to null, "General" to 1, "Anime" to 2, "Manga" to 3, "Release Discussions" to 4, "News" to 5
    )

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)

        setContent {
            DantotsuTheme {
                val listState = rememberLazyListState()
                LaunchedEffect(listState) {
                    snapshotFlow {
                        val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                        last >= listState.layoutInfo.totalItemsCount - 4 && listState.layoutInfo.totalItemsCount > 0
                    }.distinctUntilChanged().collect { near -> if (near && hasNextPage) loadThreads(false) }
                }
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
                        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
                            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    painterResource(R.drawable.ic_round_arrow_back_ios_new_24), null,
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(24.dp).clickable { onBackPressedDispatcher.onBackPressed() },
                                )
                                Text(
                                    getString(R.string.forum),
                                    color = MaterialTheme.colorScheme.onBackground,
                                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                                    modifier = Modifier.weight(1f).padding(start = 16.dp),
                                )
                                Icon(
                                    painterResource(R.drawable.ic_round_search_24), null,
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.padding(end = 12.dp).size(28.dp).clickable { showSearch() }.padding(2.dp),
                                )
                            }
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                categories.forEach { (name, id) ->
                                    FilterChip(
                                        selected = selectedCategoryId == id,
                                        onClick = { selectedCategoryId = id; loadThreads(true) },
                                        label = { Text(name) },
                                        shape = androidx.compose.foundation.shape.CircleShape,
                                        // Chip.Choice: a filled grey pill, tinted primary when chosen
                                        border = null,
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                                            labelColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.87f),
                                            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                                            selectedLabelColor = MaterialTheme.colorScheme.primary,
                                        ),
                                    )
                                }
                            }
                        }
                        ani.dantotsu.ui.components.AppPullToRefreshBox(isRefreshing = refreshing, onRefresh = { refreshing = true; loadThreads(true) }, modifier = Modifier.fillMaxSize()) {
                            LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 80.dp), modifier = Modifier.fillMaxSize()) {
                                val keys = threads.uniqueKeys { it.id }
                                itemsIndexed(threads, key = { i, _ -> keys[i] }) { _, thread -> ForumThreadCard(thread, this@ForumActivity) }
                            }
                            if (loading) ProgressSpinner(Modifier.align(Alignment.Center))
                            if (empty && !loading) {
                                Text(
                                    "No threads found",
                                    color = MaterialTheme.colorScheme.onBackground,
                                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
                                    modifier = Modifier.align(Alignment.Center),
                                )
                            }
                        }
                    }
                    if (Anilist.token != null) {
                        ani.dantotsu.ui.components.AppFab(
                            onClick = {
                                startActivity(
                                    Intent(this@ForumActivity, ActivityMarkdownCreator::class.java).apply {
                                        putExtra("type", "thread")
                                        putIntegerArrayListExtra("categories", arrayListOf(selectedCategoryId ?: 1))
                                    }
                                )
                            },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp),
                        ) {
                            Icon(painterResource(R.drawable.ic_round_edit_note_24), getString(R.string.create_thread))
                        }
                    }
                }
            }
        }

        loadThreads(true)
    }

    override fun onResume() {
        super.onResume()
        if (threads.isEmpty()) loadThreads(true)
    }

    private fun showSearch() {
        val box = TextBoxState(currentSearch ?: "")
        customAlertDialog().apply {
            setTitle(R.string.search)
            setCustomView(textBoxView(box, "Search threads...", singleLine = true))
            setPosButton(R.string.search) {
                currentSearch = box.text.trim().ifBlank { null }
                loadThreads(true)
            }
            setNeutralButton("Clear") {
                currentSearch = null
                loadThreads(true)
            }
            setNegButton(R.string.cancel)
            show()
        }
    }

    private fun loadThreads(refresh: Boolean) {
        if (isLoading) {
            refreshing = false
            return
        }
        isLoading = true
        if (refresh) {
            currentPage = 1
            hasNextPage = true
            if (!refreshing) loading = true
            empty = false
        }
        lifecycleScope.launch {
            val res = withContext(Dispatchers.IO) {
                Anilist.query.getThreads(categoryId = selectedCategoryId, search = currentSearch, page = currentPage)
            }
            val page = res?.data?.page?.threads ?: emptyList()
            hasNextPage = res?.data?.page?.pageInfo?.hasNextPage ?: false
            if (refresh) threads.clear()
            if (page.isNotEmpty()) {
                threads.addAll(page.filter { n -> threads.none { it.id == n.id } })
                currentPage++
            }
            empty = threads.isEmpty()
            loading = false
            refreshing = false
            isLoading = false
        }
    }
}
