package ani.dantotsu.settings.rows

import ani.dantotsu.ui.theme.padding
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.ColorStateList
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import ani.dantotsu.R
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.ui.tv.rememberTvEditState
import ani.dantotsu.ui.tv.tvClickToEdit
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.color.MaterialColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * One option of a [ChoiceSheet]. [detail] is a short second line that says what the option
 * does or costs; leave it null when it would only repeat the label. Options with the same
 * [group] are listed under one header (in list order); [groupDetail] is read from the first
 * option of the group.
 */
class ChoiceOption(
    val label: CharSequence,
    val detail: CharSequence? = null,
    val enabled: Boolean = true,
    val group: CharSequence? = null,
    val groupDetail: CharSequence? = null,
)

/**
 * The app's "pick one" pattern: a bottom sheet with the options as a grouped card. A tap applies
 * the choice and closes the sheet.
 *
 * Not a fragment: like the dialogs it replaces it closes on rotation, so callers keep plain
 * lambdas.
 */
object ChoiceSheet {

    private const val PICK_DISMISS_MS = 150L
    private const val DISABLED_ALPHA = 0.38f

    fun single(
        context: Context,
        title: CharSequence,
        options: List<ChoiceOption>,
        selected: Int,
        note: CharSequence? = null,
        /** Closed without a pick. */
        onCancel: (() -> Unit)? = null,
        searchable: Boolean = false,
        onPick: (Int) -> Unit,
    ) {
        val activity = context.findActivity() ?: return
        if (activity.isFinishing || activity.isDestroyed) return
        val owner = activity as? androidx.appcompat.app.AppCompatActivity ?: return

        val dialog = BottomSheetDialog(activity)
        var picked = false
        val metrics = activity.resources.displayMetrics
        val items = buildItems(options)

        val content = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                DantotsuTheme {
                    SheetContent(title, note, items, selected, searchable) { index ->
                        picked = true
                        if (index != selected) onPick(index)
                        dialog.dismiss()
                    }
                }
            }
        }
        // The dialog's window has no view-tree owners of its own; Compose needs them.
        dialog.window?.decorView?.apply {
            setViewTreeLifecycleOwner(owner as LifecycleOwner)
            setViewTreeSavedStateRegistryOwner(owner as SavedStateRegistryOwner)
        }
        dialog.setContentView(content)
        // TalkBack announces the window title when the sheet opens.
        dialog.setTitle(title)
        dialog.setOnDismissListener { if (!picked) onCancel?.invoke() }
        dialog.behavior.apply {
            if (searchable) {
                skipCollapsed = true
                state = BottomSheetBehavior.STATE_EXPANDED
            } else {
                // Short lists open whole; long ones open at 60% and drag up to full height.
                peekHeight = (metrics.heightPixels * 0.6f).toInt()
                skipCollapsed = false
                state = BottomSheetBehavior.STATE_COLLAPSED
            }
        }
        dialog.show()
        // The default sheet surface is a tinted container; use the theme's surface so OLED and
        // custom themes match the screen behind it.
        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.backgroundTintList =
            ColorStateList.valueOf(
                MaterialColors.getColor(content, com.google.android.material.R.attr.colorSurface)
            )
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    private sealed interface Item {
        class Group(val title: CharSequence, val detail: CharSequence?) : Item
        class Option(val index: Int, val option: ChoiceOption) : Item
    }

    private fun buildItems(options: List<ChoiceOption>): List<Item> {
        val out = ArrayList<Item>(options.size + 2)
        var group: CharSequence? = null
        options.forEachIndexed { i, option ->
            if (option.group != null && option.group != group) {
                out += Item.Group(option.group, option.groupDetail)
            }
            group = option.group
            out += Item.Option(i, option)
        }
        return out
    }

    private fun filterItems(items: List<Item>, rawQuery: String): List<Item> {
        val query = rawQuery.trim()
        if (query.isEmpty()) return items
        val out = ArrayList<Item>(items.size)
        var pendingGroup: Item.Group? = null
        for (item in items) {
            when (item) {
                is Item.Group -> pendingGroup = item
                is Item.Option -> {
                    val matches = item.option.label.contains(query, ignoreCase = true) ||
                        item.option.detail?.contains(query, ignoreCase = true) == true
                    if (matches) {
                        pendingGroup?.let {
                            out += it
                            pendingGroup = null
                        }
                        out += item
                    }
                }
            }
        }
        return out
    }

    @Composable
    private fun SheetContent(
        title: CharSequence,
        note: CharSequence?,
        items: List<Item>,
        initial: Int,
        searchable: Boolean,
        onPick: (Int) -> Unit,
    ) {
        var selected by remember { mutableIntStateOf(initial) }
        var searchQuery by remember { mutableStateOf("") }
        val visibleItems = remember(items, searchQuery) {
            if (searchable) filterItems(items, searchQuery) else items
        }
        val scope = rememberCoroutineScope()
        val screenHeight = LocalConfiguration.current.screenHeightDp.dp
        val listState = rememberLazyListState()
        val density = LocalDensity.current

        // Put the current choice in view (long lists: languages, time zones).
        LaunchedEffect(Unit) {
            val position = items.indexOfFirst { it is Item.Option && it.index == initial }
            if (initial > 0 && position >= 0) {
                listState.scrollToItem(position, -with(density) { (screenHeight * 0.15f).roundToPx() })
            }
        }

        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
            Box(
                Modifier
                    .padding(top = 14.dp)
                    .align(Alignment.CenterHorizontally)
                    .size(width = 32.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary),
            )
            Text(
                title.toString(),
                color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                modifier = Modifier
                    .padding(start = 32.dp, end = 32.dp, top = 16.dp)
                    .semantics { heading() },
            )
            if (!note.isNullOrBlank()) {
                Row(Modifier.padding(start = 32.dp, end = 32.dp, top = 4.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_round_info_24),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(top = 2.dp, end = 8.dp)
                            .size(18.dp),
                    )
                    Text(
                        note.toString(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (searchable) {
                val editState = rememberTvEditState()
                val focus = LocalFocusManager.current
                val keyboard = LocalSoftwareKeyboardController.current
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    readOnly = editState.readOnly,
                    singleLine = true,
                    placeholder = {
                        Text(
                            stringResource(R.string.search),
                            style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
                        )
                    },
                    trailingIcon = { Icon(painterResource(R.drawable.ic_round_search_24), null) },
                    textStyle = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        editState.deactivate()
                        focus.clearFocus()
                        keyboard?.hide()
                    }),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp)
                        .tvClickToEdit(editState),
                )
            }
            if (visibleItems.isEmpty()) {
                Text(
                    stringResource(R.string.torrent_no_results),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(vertical = 24.dp, horizontal = 32.dp),
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .heightIn(max = screenHeight)
                        .padding(top = 12.dp, bottom = 4.dp),
                ) {
                    itemsIndexed(visibleItems) { position, item ->
                        when (item) {
                            is Item.Group -> GroupHeader(item)
                            is Item.Option -> OptionRow(
                                item = item,
                                chosen = item.index == selected,
                                first = visibleItems.getOrNull(position - 1) !is Item.Option,
                                last = visibleItems.getOrNull(position + 1) !is Item.Option,
                            ) {
                                selected = item.index
                                // Let the radio animate before the sheet goes.
                                scope.launch {
                                    delay(PICK_DISMISS_MS)
                                    onPick(item.index)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun GroupHeader(item: Item.Group) {
        Column(Modifier.fillMaxWidth().padding(start = 32.dp, top = 20.dp, end = 32.dp, bottom = 8.dp)) {
            Text(
                item.title.toString(),
                color = MaterialTheme.colorScheme.primary,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                modifier = Modifier.semantics { heading() },
            )
            if (!item.detail.isNullOrBlank()) {
                Text(
                    item.detail.toString(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 13.sp),
                )
            }
        }
    }

    /** The chosen option takes the secondary container, so it reads at a glance and not only by the radio. */
    @Composable
    private fun OptionRow(item: Item.Option, chosen: Boolean, first: Boolean, last: Boolean, onClick: () -> Unit) {
        val option = item.option
        val shape = optionShape(first, last)
        val colors = MaterialTheme.colorScheme
        val fill = if (chosen) colors.secondaryContainer else colors.surfaceVariant
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = if (first) 0.dp else 2.dp)
                .clip(shape)
                .background(fill)
                .selectable(selected = chosen, enabled = option.enabled, role = Role.RadioButton, onClick = onClick)
                .heightIn(min = 56.dp)
                .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // item_choice_option: a 40dp radio, then the labels 8dp after it
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                RadioButton(selected = chosen, onClick = null, enabled = option.enabled)
            }
            OptionText(option, chosen, Modifier.weight(1f).padding(start = 8.dp))
        }
    }
    private fun optionShape(first: Boolean, last: Boolean): RoundedCornerShape {
        val top = if (first) 20.dp else 4.dp
        val bottom = if (last) 20.dp else 4.dp
        return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
    }

    @Composable
    private fun OptionText(option: ChoiceOption, chosen: Boolean, modifier: Modifier) {
        val colors = MaterialTheme.colorScheme
        val alpha = if (option.enabled) 1f else DISABLED_ALPHA
        Column(modifier) {
            Text(
                option.label.toString(),
                color = if (chosen) colors.onSecondaryContainer else colors.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
                modifier = Modifier.alpha(alpha),
            )
            if (!option.detail.isNullOrBlank()) {
                Text(
                    option.detail.toString(),
                    color = colors.onSurfaceVariant,
                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
                    modifier = Modifier.padding(top = 2.dp).alpha(alpha),
                )
            }
        }
    }
}
