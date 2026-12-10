package ani.dantotsu.media

import androidx.compose.runtime.saveable.rememberSaveable
import ani.dantotsu.ui.theme.padding
import android.os.Bundle
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.DatePickerFragment
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.connections.PendingProgressUpdate
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.FuzzyDate
import ani.dantotsu.connections.comick.Comick
import ani.dantotsu.connections.mal.MAL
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
import ani.dantotsu.ui.components.DropdownLine
import ani.dantotsu.ui.components.LabeledField
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.components.SwitchLine
import ani.dantotsu.ui.theme.PoppinsFamily

/** Full list editor: status, progress, volumes, score, dates, repeats, notes, privacy and custom lists. */
class MediaListDialogFragment : ComposeBottomSheetFragment() {

    private val model: MediaDetailsViewModel by activityViewModels()

    /** What the user typed, handed to the save routine. */
    private class Form(
        val status: String, val progress: String, val volumes: String, val score: String,
        val rewatch: String, val notes: String,
    )

    @Composable
    override fun Content() {
        var media by remember { mutableStateOf(model.getMedia().value) }
        DisposableEffect(Unit) {
            val observer = Observer<Media?> { media = it }
            model.getMedia().observe(this@MediaListDialogFragment, observer)
            onDispose { model.getMedia().removeObserver(observer) }
        }
        SheetSurface {
            val m = media
            if (m == null) {
                Box(Modifier.fillMaxWidth().padding(MaterialTheme.padding.extraLarge), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else {
                Editor(m)
            }
        }
    }

    @Composable
    private fun Editor(media: Media) {
        val statuses = remember { resources.getStringArray(R.array.status) }
        val statusStrings = remember { statusLabels(resources, media) }
        val total = remember { listTotal(media) }
        val volumeTotal = remember { media.manga?.totalVolumes }
        val rescue = remember { PrefManager.getVal<Boolean>(PrefName.RescueMode) }
        val nonAnilist = remember { MediaServiceType.current() != MediaServiceType.ANILIST }
        val removeList = remember { PrefManager.getCustomVal<Set<String>>("removeList", emptySet()) }
        val start = remember { DatePickerFragment(requireActivity(), media.userStartedAt) }
        val end = remember { DatePickerFragment(requireActivity(), media.userCompletedAt) }
        val ed = remember { EditorState(media, statuses, statusStrings, total, volumeTotal, start, end, removeList) }
        var otherOpen by rememberSaveable { mutableStateOf(false) }
        val scope = rememberCoroutineScope()

        DisposableEffect(Unit) {
            start.dialog.setOnDismissListener { ed.startText = start.date.toStringOrEmpty() }
            end.dialog.setOnDismissListener { ed.endText = end.date.toStringOrEmpty() }
            onDispose {}
        }

        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(MaterialTheme.padding.extraLarge),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            EditorTitle()
            DropdownLine(stringResource(R.string.status), statusStrings.toList(), ed.status) { ed.pickStatus(it) }
            ProgressRow(ed.progress, total, { ed.progress = it }, onPlus = { ed.plus() }, onMinus = { ed.minus() })
            if (media.manga != null) {
                LabeledField(
                    value = ed.volumes,
                    onValueChange = { v -> if (acceptsCount(v, volumeTotal)) ed.volumes = v },
                    label = stringResource(R.string.volume_progress) + " / ${volumeTotal ?: '?'}",
                    keyboardType = KeyboardType.Number,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            ScoreField(ed.score) { ed.score = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField(stringResource(R.string.started_at), ed.startText, Modifier.weight(1f)) {
                    tryWith(false) { if (!start.dialog.isShowing) start.dialog.show() }
                }
                DateField(stringResource(R.string.completed_at), ed.endText, Modifier.weight(1f)) {
                    tryWith(false) { if (!end.dialog.isShowing) end.dialog.show() }
                }
            }
            Text(
                stringResource(R.string.other),
                color = MaterialTheme.colorScheme.primary,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                modifier = Modifier.fillMaxWidth().clickable { otherOpen = !otherOpen }.padding(vertical = 4.dp),
            )
            if (otherOpen) {
                OtherSection(
                    media, ed.rewatch, { ed.rewatch = it }, ed.notes, { ed.notes = it }, ed.private, { ed.private = it },
                    ed.hide, { ed.hide = it; ed.hideChanged = true }, ed.custom, !rescue && !nonAnilist,
                )
            }
            DeleteSaveRow(
                onDelete = { scope.launch { deleteListEntry(media, scope) { dismissAllowingStateLoss() } } },
                onSave = {
                    scope.launch {
                        executeSaveMedia(media, statuses, statusStrings, Form(ed.status, ed.progress, ed.volumes, ed.score, ed.rewatch, ed.notes), start.date, end.date)
                        if (ed.hideChanged) {
                            PrefManager.setCustomVal(
                                "removeList",
                                if (ed.hide) removeList.plus(media.id.toString()) else removeList.minus(media.id.toString())
                            )
                        }
                        Refresh.all()
                        snackString(getString(R.string.list_updated))
                        dismissAllowingStateLoss()
                    }
                },
            )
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
        var status by mutableStateOf(initialStatus(media, statuses, statusStrings))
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
    ) {
        LabeledField(
            value = rewatch,
            onValueChange = { v -> if (v.isEmpty() || v.toIntOrNull() != null) onRewatch(v) },
            label = stringResource(R.string.total_repeats),
            keyboardType = KeyboardType.Number,
            modifier = Modifier.fillMaxWidth(),
        )
        LabeledField(value = notes, onValueChange = onNotes, label = stringResource(R.string.note), modifier = Modifier.fillMaxWidth())
        if (anilistFeatures) SwitchLine(stringResource(R.string.list_private), null, private) { onPrivate(it); media.isListPrivate = it }
        SwitchLine(stringResource(R.string.hide_in_home_screen), null, hide) { onHide(it) }
        if (anilistFeatures && custom.isNotEmpty()) {
            Text(
                stringResource(R.string.custom_lists),
                color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
            )
            custom.keys.toList().forEach { key ->
                SwitchLine(key, null, custom[key] == true) {
                    custom[key] = it
                    media.inCustomListsOf?.put(key, it)
                }
            }
        }
    }

    @Composable
    private fun DateField(label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
        Box(modifier) {
            OutlinedTextField(
                value = value, onValueChange = {}, readOnly = true, singleLine = true,
                label = { Text(label) }, modifier = Modifier.fillMaxWidth(),
            )
            Box(Modifier.matchParentSize().clickable(onClick = onClick))
        }
    }

    private suspend fun executeSaveMedia(
        media: Media,
        statuses: Array<String>,
        statusStrings: Array<String>,
        f: Form,
        startD: FuzzyDate,
        endD: FuzzyDate
    ) = withContext(Dispatchers.IO) {
        val progress = f.progress.toIntOrNull()
        val score = f.score.toDoubleOrNull()?.times(10)?.toInt()
        val progressVolumes = f.volumes.toIntOrNull()
        val statusText = f.status
        val status = statuses[statusStrings.indexOf(statusText).coerceAtLeast(0)]
        val rewatch = f.rewatch.toIntOrNull()
        val notes = f.notes
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        media.userStatus = status
        media.userProgress = progress
        if (score != null) media.userScore = score

        if (rescueMode && media.id > 0) {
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
            val updated = existing.filterNot { it.mediaId == media.id } + pending
            PrefManager.setVal(PrefName.PendingProgressUpdates, updated)
        } else if (Anilist.token != null && media.id > 0) {
            Anilist.mutation.editList(
                mediaID = media.id,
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
        MAL.query.editList(
            media.idMAL,
            media.anime != null,
            progress,
            score,
            status,
            rewatch,
            startD,
            endD
        )
        if (media.anime == null) {
            val scoreOutOfTen = score?.div(10.0)
            if (MangaBaka.token != null) {
                MangaBaka.query.editList(media, status, progress, scoreOutOfTen)
            }
            if (Comick.token != null) {
                Comick.query.editList(media, status, progress, scoreOutOfTen)
            }
        }
    }
}
