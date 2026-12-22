package ani.dantotsu.media.stacks

import ani.dantotsu.ui.components.AppTabIndicator
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import ani.dantotsu.ui.components.ProgressSpinner
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import ani.dantotsu.ui.tv.tvClickToEdit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.dantotsu.R
import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.connections.mangabaka.MangaBakaStack
import ani.dantotsu.connections.mangabaka.MangaBakaStackPage
import ani.dantotsu.initActivity
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.components.ScreenTopBar
import ani.dantotsu.ui.theme.DantotsuTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Which stacks a list shows. */
enum class StackSource { BROWSE, MINE, SAVED, FOLLOWED, SERIES, USER }

/** Pages one stack list at a time; a new source or query starts it again. */
class StacksViewModel : ViewModel() {
    data class State(
        val stacks: List<MangaBakaStack> = emptyList(),
        val loading: Boolean = false,
        val hasNext: Boolean = true,
        val loaded: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private var page = 0
    private var job: Job? = null
    @Volatile private var key: Triple<StackSource, String?, Long?>? = null
    /** The list shown, so coming back to the screen can load it again. */
    private var last: (() -> Unit)? = null

    fun reset(source: StackSource, query: String?, arg: String?, seriesId: Long?, force: Boolean = false) {
        val k = Triple(source, query ?: arg, seriesId)
        last = { reset(source, query, arg, seriesId, force = true) }
        if (k == key && !force) return
        key = k
        job?.cancel()
        page = 0
        _state.value = State()
        loadMore(source, query, arg, seriesId)
    }

    fun loadMore(source: StackSource, query: String?, arg: String?, seriesId: Long?) {
        val s = _state.value
        if (s.loading || !s.hasNext) return
        _state.value = s.copy(loading = true)
        val next = page + 1
        val forKey = key
        job = viewModelScope.launch(Dispatchers.IO) {
            val result: MangaBakaStackPage = when (source) {
                StackSource.BROWSE -> if (query.isNullOrBlank()) MangaBaka.stacks.browse(next) else MangaBaka.stacks.search(query, next)
                StackSource.MINE -> MangaBaka.stacks.mine(next)
                StackSource.SAVED -> MangaBaka.stacks.saved(next)
                StackSource.FOLLOWED -> MangaBaka.stacks.followed(next)
                StackSource.SERIES -> seriesId?.let { MangaBaka.stacks.forSeries(it, next) } ?: MangaBakaStackPage(emptyList(), false)
                StackSource.USER -> arg?.let { MangaBaka.stacks.forUser(it, next) } ?: MangaBakaStackPage(emptyList(), false)
            }
            // A page for a list no longer shown (the tab or search changed meanwhile) is dropped.
            if (forKey != key) return@launch
            page = next
            val cur = _state.value
            _state.value = cur.copy(
                stacks = (cur.stacks + result.stacks).distinctBy { it.id },
                loading = false, hasNext = result.hasNext, loaded = true,
            )
        }
    }

    /** Loads the list shown again, for the user's own stacks after one was edited or deleted. */
    fun reloadMine() {
        if (key?.first == StackSource.MINE) last?.invoke()
    }
}

/**
 * MangaBaka Stacks: browse and search public stacks, and (signed in) the user's own, saved and
 * followed stacks. Opened with a series id it lists the stacks holding that series; with a
 * username, that user's public stacks.
 */
class StacksActivity : AppCompatActivity() {
    private val model: StacksViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        val seriesId = intent.getLongExtra(EXTRA_SERIES, -1L).takeIf { it > 0 }
        val username = intent.getStringExtra(EXTRA_USER)
        val fixedTitle = intent.getStringExtra(EXTRA_TITLE)
        // A fixed list (one series or one user) has no tabs; otherwise the user's tabs need stack.read.
        val tabs = when {
            seriesId != null -> listOf(StackSource.SERIES)
            username != null -> listOf(StackSource.USER)
            MangaBaka.hasScope("stack.read") -> listOf(StackSource.BROWSE, StackSource.MINE, StackSource.SAVED, StackSource.FOLLOWED)
            else -> listOf(StackSource.BROWSE)
        }
        setContent {
            DantotsuTheme {
                var tab by rememberSaveable { mutableStateOf(0) }
                var query by rememberSaveable { mutableStateOf("") }
                var submitted by rememberSaveable { mutableStateOf("") }
                val source = tabs[tab.coerceIn(tabs.indices)]
                LaunchedEffect(source, submitted) { model.reset(source, submitted, username, seriesId) }
                val state by model.state.collectAsState()
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    ScreenTopBar(fixedTitle ?: getString(R.string.stacks), onBack = { onBackPressedDispatcher.onBackPressed() })
                    if (tabs.size > 1) {
                        PrimaryScrollableTabRow(selectedTabIndex = tab, edgePadding = 16.dp, indicator = { AppTabIndicator(tab) }, containerColor = MaterialTheme.colorScheme.background) {
                            tabs.forEachIndexed { i, s ->
                                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(getString(tabLabel(s))) })
                            }
                        }
                    }
                    if (source == StackSource.BROWSE) {
                        StackSearchField(query, { query = it }) { submitted = query.trim() }
                    }
                    StackList(state, own = source == StackSource.MINE) {
                        model.loadMore(source, submitted, username, seriesId)
                    }
                }
            }
        }
    }

    override fun onRestart() {
        super.onRestart()
        model.reloadMine()
    }

    /** The same rounded search field as the search screen. */
    @Composable
    private fun StackSearchField(query: String, onChange: (String) -> Unit, onSearch: () -> Unit) {
        val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
        val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        val editState = ani.dantotsu.ui.tv.rememberTvEditState()
        val onBackground = MaterialTheme.colorScheme.onBackground
        fun submit() {
            onSearch()
            editState.deactivate()
            focusManager.clearFocus()
            keyboard?.hide()
        }
        OutlinedTextField(
            value = query, onValueChange = onChange, singleLine = true,
            readOnly = editState.readOnly,
            label = { Text(getString(R.string.search_stacks)) },
            textStyle = androidx.compose.ui.text.TextStyle(
                fontFamily = ani.dantotsu.ui.theme.PoppinsFamily,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 14.sp,
            ),
            trailingIcon = {
                androidx.compose.material3.Icon(
                    androidx.compose.ui.res.painterResource(R.drawable.ic_round_search_24), null, tint = onBackground,
                    modifier = Modifier.clickable { submit() },
                )
            },
            shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                focusedContainerColor = androidx.compose.ui.res.colorResource(R.color.bg),
                unfocusedContainerColor = androidx.compose.ui.res.colorResource(R.color.bg),
                unfocusedBorderColor = MaterialTheme.colorScheme.primaryContainer,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit() }),
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)
                .height(64.dp).then(Modifier.tvClickToEdit(editState)),
        )
    }

    @Composable
    private fun StackList(state: StacksViewModel.State, own: Boolean, onEnd: () -> Unit) {
        val listState = rememberLazyListState()
        val atEnd by remember {
            derivedStateOf {
                val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                last >= listState.layoutInfo.totalItemsCount - 3
            }
        }
        LaunchedEffect(atEnd, state.stacks.size) { if (atEnd && state.loaded) onEnd() }
        Box(Modifier.fillMaxSize()) {
            if (state.loaded && state.stacks.isEmpty() && !state.loading) {
                Text(
                    getString(R.string.no_stacks), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                )
            }
            LazyColumn(
                state = listState, modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(state.stacks, key = { it.id }) { s -> StackCard(s, Modifier.fillMaxWidth()) { openStack(this@StacksActivity, s, own) } }
                if (state.loading) item {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { ProgressSpinner() }
                }
            }
        }
    }

    private fun tabLabel(s: StackSource) = when (s) {
        StackSource.BROWSE -> R.string.browse
        StackSource.MINE -> R.string.my_stacks
        StackSource.SAVED -> R.string.saved
        StackSource.FOLLOWED -> R.string.following
        else -> R.string.stacks
    }

    companion object {
        const val EXTRA_SERIES = "series"
        const val EXTRA_USER = "user"
        const val EXTRA_TITLE = "title"

        fun open(context: Context, seriesId: Long? = null, username: String? = null, title: String? = null) {
            context.startActivity(
                Intent(context, StacksActivity::class.java).apply {
                    seriesId?.let { putExtra(EXTRA_SERIES, it) }
                    username?.let { putExtra(EXTRA_USER, it) }
                    title?.let { putExtra(EXTRA_TITLE, it) }
                }
            )
        }
    }
}
