package ani.dantotsu.media.stacks

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import ani.dantotsu.R
import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.connections.mangabaka.MangaBakaStackDetail
import ani.dantotsu.connections.mangabaka.MangaBakaStackDraft
import ani.dantotsu.connections.mangabaka.MangaBakaStackEditEntry
import ani.dantotsu.connections.mangabaka.MangaBakaStackEntry
import ani.dantotsu.connections.mangabaka.MangaBakaStackStatus
import ani.dantotsu.connections.mangabaka.StackSaveResult
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.rotate
import ani.dantotsu.home.openMedia
import ani.dantotsu.initActivity
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.ScreenTopBar
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.util.customAlertDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Loads one stack and the user's vote / save / follow state on it. */
class StackViewModel : ViewModel() {
    data class State(
        val detail: MangaBakaStackDetail? = null,
        val status: MangaBakaStackStatus? = null,
        val failed: Boolean = false,
        /** The user's own stack being edited; null outside edit mode. */
        val draft: MangaBakaStackDraft? = null,
        val busy: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private var started = false

    fun load(id: Long, own: Boolean, force: Boolean = false) {
        if (started && !force) return
        started = true
        viewModelScope.launch(Dispatchers.IO) {
            val detail = MangaBaka.stacks.detail(id, own)
            val status = if (detail != null && MangaBaka.token != null) MangaBaka.stacks.status(id) else null
            _state.value = State(detail, status, failed = detail == null)
        }
    }

    fun setStatus(status: MangaBakaStackStatus) {
        _state.value = _state.value.copy(status = status)
    }

    /** Loads the stack with its edit token and every entry; [onFail] runs when that fails. */
    fun startEdit(id: Long, onFail: () -> Unit) {
        if (_state.value.busy) return
        _state.value = _state.value.copy(busy = true)
        viewModelScope.launch(Dispatchers.IO) {
            val draft = MangaBaka.stacks.forEditing(id)
            _state.value = _state.value.copy(draft = draft, busy = false)
            if (draft == null) withContext(Dispatchers.Main) { onFail() }
        }
    }

    fun edit(change: (MangaBakaStackDraft) -> MangaBakaStackDraft) {
        _state.value.draft?.let { _state.value = _state.value.copy(draft = change(it)) }
    }

    fun cancelEdit() {
        _state.value = _state.value.copy(draft = null)
    }

    /** Saves the draft; on success leaves edit mode and reloads the stack. */
    fun saveEdit(id: Long, own: Boolean, onResult: (StackSaveResult) -> Unit) {
        val draft = _state.value.draft ?: return
        if (_state.value.busy) return
        _state.value = _state.value.copy(busy = true)
        viewModelScope.launch(Dispatchers.IO) {
            val result = MangaBaka.stacks.save(id, draft)
            _state.value = _state.value.copy(busy = false, draft = if (result == StackSaveResult.SAVED) null else draft)
            if (result == StackSaveResult.SAVED) load(id, own, force = true)
            withContext(Dispatchers.Main) { onResult(result) }
        }
    }
}

/** One stack: its curator, description, vote / save / follow toggles and its ranked titles. */
class StackActivity : AppCompatActivity() {
    private val model: StackViewModel by viewModels()
    private var stackId = 0L
    private var own = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        stackId = intent.getLongExtra(EXTRA_ID, 0L)
        own = intent.getBooleanExtra(EXTRA_OWN, false)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: getString(R.string.stacks)
        model.load(stackId, own)
        setContent {
            DantotsuTheme {
                val state by model.state.collectAsState()
                // Back leaves edit mode first, dropping the unsaved edits.
                androidx.activity.compose.BackHandler(enabled = state.draft != null) { model.cancelEdit() }
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    ScreenTopBar(state.detail?.stack?.title ?: title, onBack = { onBackPressedDispatcher.onBackPressed() })
                    Box(Modifier.fillMaxSize()) {
                        val detail = state.detail
                        val draft = state.draft
                        when {
                            draft != null -> EditBody(draft, state.busy)
                            detail != null -> Body(detail, state.status)
                            state.failed -> Text(
                                getString(R.string.stack_load_failed), color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.Center).padding(32.dp),
                            )
                            else -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Body(d: MangaBakaStackDetail, status: MangaBakaStackStatus?) {
        LazyColumn(
            Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Header(d, status) }
            items(d.entries, key = { "${it.rank}:${it.media.id}" }) { EntryRow(it) }
            if (d.hiddenCount > 0) item {
                Text(
                    getString(R.string.stack_hidden_entries, d.hiddenCount), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp, modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }

    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    @Composable
    private fun Header(d: MangaBakaStackDetail, status: MangaBakaStackStatus?) {
        val s = d.stack
        // The user's own stack, wherever it was opened from (a profile, browse, a series page).
        val mine = own || (MangaBaka.token != null && s.ownerUsername != null && s.ownerUsername.equals(MangaBaka.username, ignoreCase = true))
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CoverFan(s.covers, coverWidth = 72.dp)
                Column(Modifier.padding(start = 16.dp).weight(1f)) {
                    s.ownerName?.let { name ->
                        Text(
                            name, color = MaterialTheme.colorScheme.primary,
                            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                            modifier = Modifier.clickable(enabled = s.ownerUsername != null) {
                                StacksActivity.open(this@StackActivity, username = s.ownerUsername, title = getString(R.string.stacks_by, name))
                            },
                        )
                    }
                    Text(stackCounts(s), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                }
            }
            d.description?.let {
                Text(it, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
            }
            FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (status != null && !mine) {
                    FilterChip(status.voted, { toggle(status.copy(voted = !status.voted)) { MangaBaka.stacks.setVoted(s.id, !status.voted) } },
                        label = { Text(getString(R.string.vote)) })
                    FilterChip(status.saved, { toggle(status.copy(saved = !status.saved)) { MangaBaka.stacks.setSaved(s.id, !status.saved) } },
                        label = { Text(getString(R.string.save)) })
                    FilterChip(status.followed, { toggle(status.copy(followed = !status.followed)) { MangaBaka.stacks.setFollowed(s.id, !status.followed) } },
                        label = { Text(getString(R.string.follow)) })
                }
                if (mine) {
                    FilterChip(false, { beginEdit() }, label = { Text(getString(R.string.edit)) })
                    FilterChip(false, { pickVisibility(s.visibility) }, label = { Text(getString(R.string.stack_visibility)) })
                    FilterChip(false, { confirmDelete(s.title) }, label = { Text(getString(R.string.delete)) })
                }
                FilterChip(false, { openLinkInBrowser(s.url) }, label = { Text(getString(R.string.view_on_site, "MangaBaka")) })
                FilterChip(false, {
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, s.url) }, null))
                }, label = { Text(getString(R.string.share)) })
            }
            if (MangaBaka.token != null && !MangaBaka.hasScope("stack.write")) {
                Text(getString(R.string.mangabaka_relogin_stacks), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }
        }
    }

    @Composable
    private fun EntryRow(e: MangaBakaStackEntry) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { openMedia(this, e.media) }
                .background(MaterialTheme.colorScheme.surfaceVariant).padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "#${e.rank}", color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(40.dp),
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp),
            )
            Box(Modifier.width(56.dp).height(80.dp).clip(RoundedCornerShape(8.dp))) { NetworkImage(e.media.cover, Modifier.fillMaxSize()) }
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(
                    e.media.userPreferredName, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                )
                e.media.userStatus?.let {
                    Text(it.lowercase().replaceFirstChar(Char::titlecase), color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                }
                e.note?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, maxLines = 4, overflow = TextOverflow.Ellipsis) }
            }
        }
    }

    private fun beginEdit() {
        if (!MangaBaka.hasScope("stack.write")) {
            snackString(getString(R.string.mangabaka_relogin_stacks))
            return
        }
        model.startEdit(stackId) { snackString(getString(R.string.stack_load_failed)) }
    }

    /** Edit mode: title, description, and each entry's place, note and removal; saved in one write. */
    @Composable
    private fun EditBody(d: MangaBakaStackDraft, busy: Boolean) {
        LazyColumn(
            Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = d.title, onValueChange = { v -> model.edit { it.copy(title = v.take(200)) } },
                        label = { Text(getString(R.string.stack_title_hint)) }, singleLine = true,
                        isError = d.title.isBlank(), modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = d.description ?: "", onValueChange = { v -> model.edit { it.copy(description = v) } },
                        label = { Text(getString(R.string.stack_description_hint)) }, minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton({ model.cancelEdit() }, enabled = !busy) { Text(getString(R.string.cancel)) }
                        TextButton(
                            {
                                model.saveEdit(stackId, own) { result ->
                                    snackString(
                                        when (result) {
                                            StackSaveResult.SAVED -> getString(R.string.stack_saved)
                                            StackSaveResult.STALE -> getString(R.string.stack_changed_elsewhere)
                                            StackSaveResult.FAILED -> getString(R.string.stack_update_failed, d.title)
                                        }
                                    )
                                    if (result == StackSaveResult.STALE) model.startEdit(stackId) {}
                                }
                            },
                            enabled = !busy && d.title.isNotBlank(),
                        ) { Text(getString(R.string.save)) }
                    }
                }
            }
            itemsIndexed(d.entries, key = { _, e -> e.seriesId }) { i, e -> EditRow(i, d.entries.size, e) }
        }
    }

    @Composable
    private fun EditRow(index: Int, count: Int, e: MangaBakaStackEditEntry) {
        fun move(to: Int) = model.edit { d ->
            val list = d.entries.toMutableList()
            list.add(to, list.removeAt(index))
            d.copy(entries = list)
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant).padding(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "#${index + 1}", color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(40.dp),
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp),
                )
                Box(Modifier.width(40.dp).height(56.dp).clip(RoundedCornerShape(6.dp))) { NetworkImage(e.media?.cover, Modifier.fillMaxSize()) }
                Text(
                    e.media?.userPreferredName ?: getString(R.string.stack_withheld_entry, e.seriesId),
                    color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                    modifier = Modifier.padding(start = 12.dp).weight(1f),
                )
                IconButton({ move(index - 1) }, enabled = index > 0) {
                    Icon(painterResource(R.drawable.ic_round_expand_more_24), getString(R.string.move_up), Modifier.rotate(180f))
                }
                IconButton({ move(index + 1) }, enabled = index < count - 1) {
                    Icon(painterResource(R.drawable.ic_round_expand_more_24), getString(R.string.move_down))
                }
                IconButton({ model.edit { d -> d.copy(entries = d.entries.filterIndexed { j, _ -> j != index }) } }) {
                    Icon(painterResource(R.drawable.ic_round_delete_24), getString(R.string.remove), Modifier.size(22.dp))
                }
            }
            OutlinedTextField(
                value = e.note ?: "",
                onValueChange = { v ->
                    model.edit { d -> d.copy(entries = d.entries.mapIndexed { j, x -> if (j == index) x.copy(note = v) else x }) }
                },
                label = { Text(getString(R.string.stack_note_hint)) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }

    /** Shows the new state at once and puts it back if the request fails. */
    private fun toggle(next: MangaBakaStackStatus, call: suspend () -> Boolean) {
        if (!MangaBaka.hasScope("stack.write")) {
            snackString(getString(R.string.mangabaka_relogin_stacks))
            return
        }
        val before = model.state.value.status
        model.setStatus(next)
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) { call() }
            if (!ok) {
                before?.let { model.setStatus(it) }
                snackString(getString(R.string.stack_update_failed, model.state.value.detail?.stack?.title ?: ""))
            }
        }
    }

    private fun pickVisibility(current: String?) {
        val values = listOf("draft", "unlisted", "public")
        val labels = arrayOf(getString(R.string.draft), getString(R.string.unlisted), getString(R.string.public_visibility))
        customAlertDialog().apply {
            setTitle(getString(R.string.stack_visibility))
            singleChoiceItems(labels, values.indexOf(current)) { i ->
                lifecycleScope.launch {
                    val ok = withContext(Dispatchers.IO) { MangaBaka.stacks.setVisibility(stackId, values[i]) }
                    if (ok) model.load(stackId, own, force = true)
                    else snackString(getString(R.string.stack_update_failed, model.state.value.detail?.stack?.title ?: ""))
                }
            }
            setNegButton(R.string.cancel)
            show()
        }
    }

    private fun confirmDelete(title: String) {
        customAlertDialog().apply {
            setTitle(getString(R.string.delete_stack))
            setMessage(getString(R.string.delete_stack_confirm, title))
            setPosButton(R.string.delete) {
                lifecycleScope.launch {
                    val ok = withContext(Dispatchers.IO) { MangaBaka.stacks.delete(stackId) }
                    if (ok) finish() else snackString(getString(R.string.stack_update_failed, title))
                }
            }
            setNegButton(R.string.cancel)
            show()
        }
    }

    companion object {
        const val EXTRA_ID = "id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_OWN = "own"
    }
}
