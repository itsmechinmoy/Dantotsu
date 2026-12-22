package ani.dantotsu.media

import ani.dantotsu.ui.tv.rememberTvEditState
import ani.dantotsu.ui.tv.tvClickToEdit
import androidx.compose.foundation.lazy.rememberLazyListState
import ani.dantotsu.ui.components.fadingEdges
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.Stable
import ani.dantotsu.ui.theme.padding
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.ui.theme.PoppinsFamily

/** State behind the search header; [SearchAdapter] and [SupportingSearchAdapter] fill it in. */
@Stable
class SearchHeaderUi(val historyList: RecyclerView) {
    var query by mutableStateOf(TextFieldValue(""))
        private set
    var hint by mutableStateOf("")
    var incognito by mutableStateOf(false)
    var historyMode by mutableStateOf(true)
    var hasHistory by mutableStateOf(false)
    var showImageSearch by mutableStateOf(true)
    var showFilter by mutableStateOf(true)
    var showStyleButtons by mutableStateOf(true)
    var showAdult by mutableStateOf(false)
    var adultChecked by mutableStateOf(false)
    var showListOnly by mutableStateOf(false)

    /** null = unchecked, true = checked, false = indeterminate, as the old tri-state box. */
    var listOnly by mutableStateOf<Boolean?>(null)
    var style by mutableIntStateOf(0)
    var filterIcon by mutableIntStateOf(R.drawable.ic_round_filter_alt_24)
    val chips = mutableStateListOf<String>()
    var focusTick by mutableIntStateOf(0)

    var onQueryChanged: (String) -> Unit = {}
    var onSearch: () -> Unit = {}
    var onImageSearch: () -> Unit = {}
    var onClearHistory: () -> Unit = {}
    var onFilter: () -> Unit = {}
    var onSort: (Int) -> Unit = {}
    var onChip: (Int) -> Unit = {}
    var onStyle: (Int) -> Unit = {}
    var onAdult: (Boolean) -> Unit = {}
    var onListOnly: (Boolean?) -> Unit = {}

    /** Sets the text; [notify] mirrors the old text watcher firing on programmatic changes. */
    fun setQuery(text: String, notify: Boolean = false, cursorAtEnd: Boolean = false) {
        query = TextFieldValue(text, if (cursorAtEnd) TextRange(text.length) else TextRange.Zero)
        if (notify) onQueryChanged(text)
    }

    val queryText get() = query.text

    fun requestFocus() {
        focusTick++
    }

    fun userEdited(value: TextFieldValue) {
        val changed = value.text != query.text
        query = value
        if (changed) onQueryChanged(value.text)
    }
}

private val sortLabels = listOf("Score", "Popular", "Trending", "New Releases", "A-Z", "Z-A", "Pure pain", "Favourites", "Recently Updated")

@Composable
fun SearchHeader(ui: SearchHeaderUi) {
    Column(Modifier.fillMaxWidth().padding(MaterialTheme.padding.small)) {
        SearchField(ui)
        if (ui.showListOnly || ui.showAdult) CheckRow(ui)
        ActionRow(ui)
        AnimatedVisibility(!ui.historyMode, enter = fadeIn(), exit = fadeOut()) { ResultsRow(ui) }
        AnimatedVisibility(ui.historyMode, enter = fadeIn(), exit = fadeOut()) {
            AndroidView(
                { ui.historyList },
                Modifier.fillMaxWidth().padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 16.dp),
            )
        }
    }
}

@Composable
private fun SearchField(ui: SearchHeaderUi) {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(ui.focusTick) { if (ui.focusTick > 0) runCatching { focus.requestFocus() } }
    val onBackground = MaterialTheme.colorScheme.onBackground
    // on TV the keyboard waits for OK, so landing on the field with the remote doesn't cover the results
    val editState = rememberTvEditState()
    OutlinedTextField(
        value = ui.query,
        onValueChange = ui::userEdited,
        readOnly = editState.readOnly,
        modifier = Modifier.fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = if (ui.showListOnly || ui.showAdult) 0.dp else 12.dp)
            .height(64.dp).focusRequester(focus).tvClickToEdit(editState),
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        label = { Text(ui.hint) },
        textStyle = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
        leadingIcon = if (ui.incognito) {
            { Icon(painterResource(R.drawable.ic_incognito_24), null, tint = onBackground) }
        } else null,
        trailingIcon = {
            Icon(
                painterResource(R.drawable.ic_round_search_24), null, tint = onBackground,
                modifier = Modifier.clickable { ui.onSearch() },
            )
        },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {
            ui.onSearch()
            editState.deactivate()
            focusManager.clearFocus()
            keyboard?.hide()
        }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colorResource(R.color.bg),
            unfocusedContainerColor = colorResource(R.color.bg),
            unfocusedBorderColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    )
}

@Composable
private fun CheckRow(ui: SearchHeaderUi) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (ui.showListOnly) {
            val state = when (ui.listOnly) {
                null -> ToggleableState.Off
                true -> ToggleableState.On
                false -> ToggleableState.Indeterminate
            }
            Row(
                Modifier.weight(1f).clickable { ui.onListOnly(when (ui.listOnly) { null -> true; true -> false; false -> null }) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TriStateCheckbox(state, { ui.onListOnly(when (ui.listOnly) { null -> true; true -> false; false -> null }) })
                Text(stringResource(R.string.list_only), color = MaterialTheme.colorScheme.onBackground)
            }
        } else Box(Modifier.weight(1f))
        if (ui.showAdult) {
            Row(
                Modifier.weight(1f).clickable { ui.onAdult(!ui.adultChecked) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                Text(stringResource(R.string.adult), color = MaterialTheme.colorScheme.onBackground)
                androidx.compose.material3.Checkbox(ui.adultChecked, { ui.onAdult(it) })
            }
        } else Box(Modifier.weight(1f))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ActionRow(ui: SearchHeaderUi) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (ui.historyMode && ui.showImageSearch) {
            PillButton(R.drawable.ic_round_search_24, stringResource(R.string.image), ui.onImageSearch)
            Box(Modifier.size(8.dp))
        }
        if (ui.historyMode && ui.hasHistory) {
            PillButton(R.drawable.ic_round_history_24, stringResource(R.string.clear_history), ui.onClearHistory)
            Box(Modifier.size(8.dp))
        }
        if (ui.showFilter) {
            val chips = rememberLazyListState()
            LazyRow(Modifier.weight(1f).padding(end = 8.dp).fadingEdges(chips, horizontal = true), chips, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(ui.chips) { index, chip ->
                    SuggestionChip(
                        onClick = { ui.onChip(index) },
                        label = { Text(chip, fontFamily = PoppinsFamily, fontSize = 13.sp) },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primaryContainer),
                    )
                }
            }
            var menu by rememberSaveable { mutableStateOf(false) }
            Box {
                PillButton(ui.filterIcon, stringResource(R.string.filter), ui.onFilter, onLongClick = { menu = true })
                ani.dantotsu.ui.components.AppDropdownMenu(menu, { menu = false }) {
                    sortLabels.forEachIndexed { i, label ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; ui.onSort(i) })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PillButton(icon: Int, label: String, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    val primary = MaterialTheme.colorScheme.primary
    Row(
        Modifier.height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(colorResource(R.color.nav_bg))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = primary, modifier = Modifier.size(20.dp))
        Box(Modifier.size(4.dp))
        Text(label, color = primary, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp))
    }
}

@Composable
private fun ResultsRow(ui: SearchHeaderUi) {
    val onBackground = MaterialTheme.colorScheme.onBackground
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 16.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.search_results), color = onBackground,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
            modifier = Modifier.weight(1f),
        )
        if (ui.showStyleButtons) {
            Icon(
                painterResource(R.drawable.ic_round_view_list_24), null, tint = onBackground,
                modifier = Modifier.clickable { ui.onStyle(1) }.padding(MaterialTheme.padding.small).alpha(if (ui.style == 1) 1f else 0.33f),
            )
            Icon(
                painterResource(R.drawable.ic_round_grid_view_24), null, tint = onBackground,
                modifier = Modifier.clickable { ui.onStyle(0) }.padding(MaterialTheme.padding.small).alpha(if (ui.style == 0) 1f else 0.33f),
            )
        }
    }
}
