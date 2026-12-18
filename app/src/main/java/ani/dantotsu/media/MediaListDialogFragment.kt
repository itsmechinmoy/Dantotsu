package ani.dantotsu.media

import ani.dantotsu.connections.ServiceWrites
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.saveable.rememberSaveable
import ani.dantotsu.ui.theme.padding
import android.os.Bundle
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.DatePickerFragment
import ani.dantotsu.R
import ani.dantotsu.util.customAlertDialog
import ani.dantotsu.Refresh
import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.connections.PendingProgressUpdate
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.FuzzyDate
import ani.dantotsu.connections.comick.Comick
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.mal.MALQueries
import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.tryWith
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Observer
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.theme.PoppinsFamily

/** MangaBaka's "considering" state, an editor status only MangaBaka saves. */
private const val CONSIDERING = ServiceWrites.CONSIDERING

/** Full list editor: status, progress, volumes, score, dates, repeats, notes, privacy and custom lists. */
class MediaListDialogFragment : ComposeBottomSheetFragment() {

    private val model: MediaDetailsViewModel by activityViewModels()

    /** What the user typed, handed to the save routine. */
    private class Form(
        val status: String, val progress: String, val volumes: String, val score: String,
        val rewatch: String, val notes: String,
        /** MangaBaka only: priority, and the list ids when the user changed the list switches. */
        val priority: Int? = null, val lists: List<Long>? = null,
    )

    @Composable
    override fun Content() {
        var media by remember { mutableStateOf(model.getMedia().value) }
        DisposableEffect(Unit) {
            val observer = Observer<Media?> { media = it }
            model.getMedia().observe(this@MediaListDialogFragment, observer)
            onDispose { model.getMedia().removeObserver(observer) }
        }
        SheetSurface(handle = false) {
            val m = media
            Box(Modifier.fillMaxWidth().navigationBarsPadding()) {
                if (m == null) {
                    Box(Modifier.fillMaxWidth().padding(MaterialTheme.padding.extraLarge), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else {
                    Editor(m)
                }
                // the old layout drew the grab handle over the content, 14dp from the top
                Box(
                    Modifier.align(Alignment.TopCenter).padding(top = 14.dp).size(width = 32.dp, height = 4.dp)
                        .clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.primary),
                )
            }
        }
    }

    @Composable
    private fun Editor(media: Media) {
        // MangaBaka also has "Considering", saved only there (as Planning everywhere else).
        val considering = remember { ServiceWrites.isolatedFor(media) == MediaServiceType.MANGABAKA }
        val statuses = remember {
            resources.getStringArray(R.array.status).let { if (considering) it + CONSIDERING else it }
        }
        val statusStrings = remember {
            statusLabels(resources, media).let { if (considering) it + getString(R.string.considering).uppercase() else it }
        }
        val total = remember { listTotal(media) }
        val volumeTotal = remember { media.manga?.totalVolumes }
        val rescue = remember { PrefManager.getVal<Boolean>(PrefName.RescueMode) }
        val nonAnilist = remember { MediaServiceType.current() != MediaServiceType.ANILIST }
        // Comick saves status, progress, the volume and score, so its editor hides the rest.
        // MangaBaka also saves dates, rereads, notes and the private flag.
        val isolated = remember { ServiceWrites.isolatedFor(media) == MediaServiceType.COMICK }
        val mangaBaka = remember { ServiceWrites.isolatedFor(media) == MediaServiceType.MANGABAKA }
        val removeList = remember { PrefManager.getCustomVal<Set<String>>("removeList", emptySet()) }
        val start = remember { DatePickerFragment(requireActivity(), media.userStartedAt) }
        val end = remember { DatePickerFragment(requireActivity(), media.userCompletedAt) }
        val ed = remember { EditorState(media, statuses, statusStrings, total, volumeTotal, start, end, removeList) }
        var otherOpen by rememberSaveable { mutableStateOf(false) }
        val scope = rememberCoroutineScope()

        if (mangaBaka) MangaBakaListsEffect(media, ed)

        DisposableEffect(Unit) {
            start.dialog.setOnDismissListener { ed.startText = start.date.toStringOrEmpty() }
            end.dialog.setOnDismissListener { ed.endText = end.date.toStringOrEmpty() }
            onDispose {}
        }

        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(32.dp)) {
            EditorTitle()
            Box(Modifier.height(16.dp))
            EditorDropdown(stringResource(R.string.status), R.drawable.ic_round_playlist_play_24, statusStrings.toList(), ed.status) { ed.pickStatus(it) }
            Box(Modifier.height(16.dp))
            ProgressRow(ed.progress, total, { ed.progress = it }, onPlus = { ed.plus() }, onMinus = { ed.minus() })
            if (media.manga != null) VolumesField(ed, volumeTotal)
            Box(Modifier.height(16.dp))
            ScoreField(ed.score) { ed.score = it }
            if (mangaBaka) PriorityDropdown(ed)
            if (!isolated) DateRow(ed, start, end)
            Box(Modifier.height(16.dp))
            OtherHeader(otherOpen) { otherOpen = !otherOpen }
            // AniList's own extras (custom lists, privacy) show only while AniList is active.
            val anilistExtras = !rescue && !nonAnilist
            val mbLists = mangaBaka && ed.listsInitial != null
            if (otherOpen) {
                OtherSection(
                    media, ed.rewatch, { ed.rewatch = it }, ed.notes, { ed.notes = it }, ed.private, { ed.private = it },
                    ed.hide, { ed.hide = it; ed.hideChanged = true }, ed.custom, anilistExtras,
                    entryDetails = !isolated,
                    privateSwitch = anilistExtras || mangaBaka,
                    customLists = anilistExtras || mbLists,
                    listActions = if (mbLists) {
                        { MangaBakaListActions(ed) }
                    } else null,
                )
            }
            Box(Modifier.height(16.dp))
            DeleteSaveRow(
                onDelete = { scope.launch { deleteListEntry(media, scope) { dismissAllowingStateLoss() } } },
                onSave = { scope.launch { save(media, statuses, statusStrings, ed, start, end, mangaBaka, removeList) } },
            )
        }
    }

    /** Saves what the editor holds, then closes it. */
    private suspend fun save(
        media: Media, statuses: Array<String>, statusStrings: Array<String>, ed: EditorState,
        start: DatePickerFragment, end: DatePickerFragment, mangaBaka: Boolean, removeList: Set<String>,
    ) {
        // MangaBaka lists are sent only when the switches changed.
        val listIds = ed.listsInitial?.takeIf { it != ed.custom.toMap() }
            ?.let { MangaBaka.lists.idsFor(ed.custom.filterValues { on -> on }.keys) }
        val saved = executeSaveMedia(
            media, statuses, statusStrings,
            Form(ed.status, ed.progress, ed.volumes, ed.score, ed.rewatch, ed.notes,
                priority = ed.priority.takeIf { mangaBaka }, lists = listIds),
            start.date, end.date,
        )
        if (ed.hideChanged) {
            PrefManager.setCustomVal(
                "removeList",
                if (ed.hide) removeList.plus(media.id.toString()) else removeList.minus(media.id.toString())
            )
        }
        Refresh.all()
        // A failed MangaBaka or Comick write says so instead of claiming the list was updated.
        snackString(getString(if (saved) R.string.list_updated else R.string.list_change_failed))
        dismissAllowingStateLoss()
    }

    /** MangaBaka: which of the user's lists the title is on (loads the library once if needed). */
    @Composable
    private fun MangaBakaListsEffect(media: Media, ed: EditorState) {
        androidx.compose.runtime.LaunchedEffect(media.id) {
            val lists = withContext(Dispatchers.IO) {
                MangaBaka.query.findMangaBakaId(media)?.let { MangaBaka.lists.forSeries(it) }
                    ?: if (MangaBaka.lists.all().isEmpty()) LinkedHashMap() else null
            }
            if (lists != null) {
                ed.custom.clear()
                ed.custom.putAll(lists)
                media.inCustomListsOf = LinkedHashMap(lists)
                ed.listsInitial = lists.toMap()
            }
        }
    }

    @Composable
    private fun VolumesField(ed: EditorState, volumeTotal: Int?) {
        Box(Modifier.height(16.dp))
        EditorField(
            value = ed.volumes,
            onValueChange = { v -> if (acceptsCount(v, volumeTotal)) ed.volumes = v },
            label = stringResource(R.string.volume_progress),
            icon = R.drawable.ic_round_add_circle_outline_24,
            keyboardType = KeyboardType.Number,
            suffix = "/ ${volumeTotal ?: '?'}",
            modifier = Modifier.fillMaxWidth(),
        )
    }

    /** MangaBaka's priority: Low, Normal or High (10, 20, 30). */
    @Composable
    private fun PriorityDropdown(ed: EditorState) {
        Box(Modifier.height(16.dp))
        val labels = listOf(stringResource(R.string.priority_low), stringResource(R.string.priority_normal), stringResource(R.string.priority_high))
        val values = listOf(10, 20, 30)
        EditorDropdown(
            stringResource(R.string.priority), R.drawable.ic_round_playlist_add_24, labels,
            labels[values.indexOf(ed.priority ?: 20).coerceAtLeast(0)],
        ) { ed.priority = values[labels.indexOf(it).coerceAtLeast(0)] }
    }

    @Composable
    private fun DateRow(ed: EditorState, start: DatePickerFragment, end: DatePickerFragment) {
        Box(Modifier.height(16.dp))
        Row {
            EditorPickerField(stringResource(R.string.started_at), ed.startText, R.drawable.ic_round_date_range_24, Modifier.weight(1f)) {
                tryWith(false) { if (!start.dialog.isShowing) start.dialog.show() }
            }
            Box(Modifier.width(16.dp))
            EditorPickerField(stringResource(R.string.completed_at), ed.endText, null, Modifier.weight(1f)) {
                tryWith(false) { if (!end.dialog.isShowing) end.dialog.show() }
            }
        }
    }

    private class EditorState(
        media: Media,
        private val statuses: Array<String>,
        private val statusStrings: Array<String>,
        private val total: Int?,
        private val volumeTotal: Int?,
        private val start: DatePickerFragment,
        private val end: DatePickerFragment,
        removeList: Set<String>,
    ) {
        var status by mutableStateOf(
            if (media.listState == "considering" && CONSIDERING in statuses) statusStrings[statuses.indexOf(CONSIDERING)]
            else initialStatus(media, statuses, statusStrings)
        )
        var progress by mutableStateOf(media.userProgress?.toString() ?: "")
        var volumes by mutableStateOf(media.userProgressVolumes?.toString() ?: "")
        var score by mutableStateOf(initialScore(media))
        var startText by mutableStateOf(media.userStartedAt.toStringOrEmpty())
        var endText by mutableStateOf(media.userCompletedAt.toStringOrEmpty())
        var rewatch by mutableStateOf(media.userRepeat.toString())
        var notes by mutableStateOf(media.notes ?: "")
        var private by mutableStateOf(media.isListPrivate)
        var hide by mutableStateOf(media.id.toString() in removeList)
        var hideChanged by mutableStateOf(false)
        val custom = mutableStateMapOf<String, Boolean>().apply { media.inCustomListsOf?.let { putAll(it) } }
        var priority by mutableStateOf(media.listPriority)
        /** MangaBaka: the list switches as loaded, so a save sends `lists` only when they changed. */
        var listsInitial by mutableStateOf<Map<String, Boolean>?>(null)
        private val maxLimit = total ?: 5000
        private var startBackupDate: FuzzyDate? = null
        private var endBackupDate: FuzzyDate? = null
        private var progressBackup: String? = null

        private fun onComplete() {
            if (total != null) progress = total.toString()
            if (volumeTotal != null) volumes = volumeTotal.toString()
            if (start.date.year == null) {
                start.date = FuzzyDate().getToday()
                startText = start.date.toString()
            }
            end.date = FuzzyDate().getToday()
            endText = end.date.toString()
        }

        fun pickStatus(picked: String) {
            val i = statusStrings.indexOf(picked)
            status = picked
            if (i == 2 && total != null) {
                startBackupDate = start.date
                endBackupDate = end.date
                progressBackup = progress
                onComplete()
            } else {
                restoreBackups()
            }
        }

        private fun restoreBackups() {
            progressBackup?.let { progress = it }
            startBackupDate?.let { startText = it.toStringOrEmpty(); start.date = it }
            endBackupDate?.let { endText = it.toStringOrEmpty(); end.date = it }
        }

        fun plus() {
            if (status == statusStrings[0]) status = statusStrings[1]
            val init = progress.toIntOrNull() ?: 0
            if (init < maxLimit) progress = "${init + 1}"
            if (total != null && init + 1 == total) {
                status = statusStrings[2]
                onComplete()
            }
        }

        fun minus() {
            val init = progress.toIntOrNull() ?: 0
            if (init > 0) progress = "${init - 1}"
        }
    }

    @Composable
    private fun OtherSection(
        media: Media,
        rewatch: String, onRewatch: (String) -> Unit,
        notes: String, onNotes: (String) -> Unit,
        private: Boolean, onPrivate: (Boolean) -> Unit,
        hide: Boolean, onHide: (Boolean) -> Unit,
        custom: MutableMap<String, Boolean>,
        anilistFeatures: Boolean,
        entryDetails: Boolean = true,
        privateSwitch: Boolean = anilistFeatures,
        customLists: Boolean = anilistFeatures,
        listActions: (@Composable () -> Unit)? = null,
    ) {
        if (entryDetails) {
            EditorField(
                value = rewatch,
                onValueChange = { v -> if (v.isEmpty() || v.toIntOrNull() != null) onRewatch(v.take(4)) },
                label = stringResource(R.string.total_repeats),
                icon = R.drawable.ic_round_refresh_24,
                keyboardType = KeyboardType.Number,
                modifier = Modifier.fillMaxWidth(),
            )
            Box(Modifier.height(16.dp))
            EditorField(
                value = notes, onValueChange = onNotes, label = stringResource(R.string.note),
                icon = R.drawable.ic_round_edit_note_24, singleLine = false, modifier = Modifier.fillMaxWidth(),
            )
        }
        if (privateSwitch) { Box(Modifier.height(16.dp)); EditorSwitch(stringResource(R.string.list_private), private) { onPrivate(it); media.isListPrivate = it } }
        Box(Modifier.height(16.dp))
        EditorSwitch(stringResource(R.string.hide_in_home_screen), hide) { onHide(it) }
        if (customLists && (custom.isNotEmpty() || listActions != null)) {
            Text(
                stringResource(R.string.custom_lists),
                color = MaterialTheme.colorScheme.primary,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                modifier = Modifier.fillMaxWidth().height(48.dp).wrapContentHeight(Alignment.CenterVertically),
            )
            custom.keys.toList().forEach { key ->
                EditorSwitch(key, custom[key] == true) {
                    custom[key] = it
                    media.inCustomListsOf?.put(key, it)
                }
            }
            listActions?.invoke()
        }
    }

    /** MangaBaka: make a new list (switched on for this title) or rename / delete one. */
    @Composable
    private fun MangaBakaListActions(ed: EditorState) {
        val scope = rememberCoroutineScope()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            androidx.compose.material3.TextButton({
                askListName(getString(R.string.new_list), "") { name ->
                    scope.launch {
                        val list = withContext(Dispatchers.IO) { MangaBaka.lists.create(name, isPrivate = false) }
                        if (list == null) snackString(getString(R.string.list_change_failed))
                        else {
                            ed.custom[list.name] = true
                            ed.listsInitial = ed.listsInitial.orEmpty() + (list.name to false)
                        }
                    }
                }
            }) { Text(stringResource(R.string.new_list)) }
            if (ed.custom.isNotEmpty()) androidx.compose.material3.TextButton({ manageLists(ed, scope) }) {
                Text(stringResource(R.string.manage_lists))
            }
        }
    }

    private fun askListName(title: String, initial: String, onName: (String) -> Unit) {
        val ctx = requireContext()
        val input = android.widget.EditText(ctx).apply { setText(initial); setSingleLine(); hint = getString(R.string.list_name) }
        val box = android.widget.FrameLayout(ctx).apply {
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        ctx.customAlertDialog().apply {
            setTitle(title)
            setCustomView(box)
            setPosButton(R.string.ok) { input.text.toString().trim().takeIf { it.isNotEmpty() }?.let(onName) }
            setNegButton(R.string.cancel)
            show()
        }
    }

    private fun manageLists(ed: EditorState, scope: kotlinx.coroutines.CoroutineScope) {
        val names = ed.custom.keys.toList()
        val ctx = requireContext()
        ctx.customAlertDialog().apply {
            setTitle(getString(R.string.manage_lists))
            singleChoiceItems(names.toTypedArray(), -1) { i ->
                val name = names[i]
                ctx.customAlertDialog().apply {
                    setTitle(name)
                    setPosButton(R.string.rename) {
                        askListName(getString(R.string.rename), name) { newName ->
                            scope.launch {
                                val id = MangaBaka.lists.idsFor(listOf(name))?.firstOrNull()
                                val ok = id != null && withContext(Dispatchers.IO) { MangaBaka.lists.rename(id, newName) }
                                if (!ok) snackString(getString(R.string.list_change_failed))
                                else {
                                    val on = ed.custom.remove(name) ?: false
                                    ed.custom[newName] = on
                                    ed.listsInitial = ed.listsInitial?.let { it - name + (newName to (it[name] ?: false)) }
                                }
                            }
                        }
                    }
                    setNeutralButton(R.string.delete) {
                        scope.launch {
                            val id = MangaBaka.lists.idsFor(listOf(name))?.firstOrNull()
                            val ok = id != null && withContext(Dispatchers.IO) { MangaBaka.lists.delete(id) }
                            if (!ok) snackString(getString(R.string.list_change_failed))
                            else {
                                ed.custom.remove(name)
                                ed.listsInitial = ed.listsInitial?.minus(name)
                            }
                        }
                    }
                    setNegButton(R.string.cancel)
                    show()
                }
            }
            setNegButton(R.string.cancel)
            show()
        }
    }

    private suspend fun executeSaveMedia(
        media: Media,
        statuses: Array<String>,
        statusStrings: Array<String>,
        f: Form,
        startD: FuzzyDate,
        endD: FuzzyDate
    ): Boolean = withContext(Dispatchers.IO) {
        val progress = f.progress.toIntOrNull()
        val score = f.score.toDoubleOrNull()?.times(10)?.toInt()
        val progressVolumes = f.volumes.toIntOrNull()
        val status = statuses[statusStrings.indexOf(f.status).coerceAtLeast(0)]
        val rewatch = f.rewatch.toIntOrNull()
        val notes = f.notes
        // Worked out before the entry changes below: they compare with what it held.
        val extras = editorExtras(media, f, progressVolumes, rewatch, startD, endD)
        applyToMedia(media, status, progress, score, progressVolumes)
        // The rest of what the editor showed, so reopening it before a reload shows the saved values.
        if (extras.start != null) media.userStartedAt = startD
        if (extras.end != null) media.userCompletedAt = endD
        extras.notes?.let { media.notes = it }
        extras.rereads?.let { media.userRepeat = it }
        ServiceWrites.saveIsolated(media, status, progress, score, extras)?.let { return@withContext it }

        if (PrefManager.getVal<Boolean>(PrefName.RescueMode) && media.id > 0) {
            queueRescueUpdate(media, status, progress, score, rewatch, notes, startD, endD)
        } else if (Anilist.token != null && media.anilistId != null) {
            Anilist.mutation.editList(
                mediaID = media.anilistId!!,
                progress = progress,
                progressVolumes = progressVolumes,
                score = score,
                repeat = rewatch,
                notes = notes,
                status = status,
                private = media.isListPrivate,
                startedAt = startD,
                completedAt = endD,
                customList = media.inCustomListsOf?.mapNotNull { if (it.value) it.key else null }
            )
        }
        val malClears = extras.malClears
        val changedNotes = extras.changedNotes
        MAL.query.editList(
            media.idMAL,
            media.anime != null,
            progress,
            score,
            status,
            rewatch,
            startD,
            endD,
            clear = malClears,
            volumes = progressVolumes,
            comments = changedNotes,
        )
        ServiceWrites.mirrorSave(media, status, progress, score, extras = extras)
        true
    }

    /** The entry as the editor left it. "Considering" (MangaBaka) is Planning for the rest of the app. */
    private fun applyToMedia(media: Media, status: String, progress: Int?, score: Int?, progressVolumes: Int?) {
        media.userStatus = if (status == CONSIDERING) "PLANNING" else status
        if (media.listState != null || status == CONSIDERING) {
            media.listState = if (status == CONSIDERING) "considering" else null
        }
        media.userProgress = progress
        if (score != null) media.userScore = score
        media.userProgressVolumes = progressVolumes ?: media.userProgressVolumes
    }

    /**
     * Only what the editor showed: Comick's editor hides dates, rereads, notes and privacy, and
     * their empty values would otherwise clear them on AniList and MangaBaka. Privacy is shown only
     * where it is saved (AniList, MangaBaka). MAL clears only the dates the user cleared, and gets
     * the notes only when they changed, since the editor shows the active service's values.
     */
    private fun editorExtras(
        media: Media, f: Form, progressVolumes: Int?, rewatch: Int?, startD: FuzzyDate, endD: FuzzyDate,
    ): ServiceWrites.ListExtras {
        val comick = ServiceWrites.isolatedFor(media) == MediaServiceType.COMICK
        val privacyShown = MediaServiceType.anilistFeatures() || ServiceWrites.isolatedFor(media) == MediaServiceType.MANGABAKA
        return ServiceWrites.ListExtras(
            volumes = progressVolumes.takeIf { media.manga != null },
            rereads = if (comick) null else rewatch ?: 0,
            notes = if (comick) null else f.notes,
            isPrivate = media.isListPrivate.takeIf { privacyShown },
            start = if (comick) null else startD,
            end = if (comick) null else endD,
            priority = f.priority,
            lists = f.lists,
            malClears = if (comick) MALQueries.MalClears() else MALQueries.MalClears(
                start = startD.isEmpty() && !media.userStartedAt.isEmpty(),
                end = endD.isEmpty() && !media.userCompletedAt.isEmpty(),
            ),
            changedNotes = f.notes.takeIf { !comick && it != (media.notes ?: "") },
        )
    }

    /** Rescue mode: keeps the change to send to AniList once it is back. */
    private fun queueRescueUpdate(
        media: Media, status: String, progress: Int?, score: Int?, rewatch: Int?, notes: String,
        startD: FuzzyDate, endD: FuzzyDate,
    ) {
        val pending = PendingProgressUpdate(
            mediaId = media.id,
            idMAL = media.idMAL,
            isAnime = media.anime != null,
            progress = progress ?: 0,
            status = status,
            score = score,
            rewatch = rewatch,
            notes = notes,
            isPrivate = media.isListPrivate,
            startDate = startD,
            endDate = endD,
            customLists = media.inCustomListsOf?.mapNotNull { if (it.value) it.key else null },
        )
        val existing: List<PendingProgressUpdate> =
            PrefManager.getVal(PrefName.PendingProgressUpdates, listOf())
        PrefManager.setVal(PrefName.PendingProgressUpdates, existing.filterNot { it.mediaId == media.id } + pending)
    }
}
