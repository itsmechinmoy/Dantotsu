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
import ani.dantotsu.ui.components.SheetSurface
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
        val statuses = remember { resources.getStringArray(R.array.status) }
        val statusStrings = remember { statusLabels(resources, media) }
        val total = remember { listTotal(media) }
        val volumeTotal = remember { media.manga?.totalVolumes }
        val rescue = remember { PrefManager.getVal<Boolean>(PrefName.RescueMode) }
        val nonAnilist = remember { MediaServiceType.current() != MediaServiceType.ANILIST }
        // Comick saves status, progress, the volume and score, so its editor hides the rest.
        // MangaBaka also saves dates, rereads, notes and the private flag.
        val isolated = remember { ServiceWrites.isolatedService() == MediaServiceType.COMICK }
        val mangaBaka = remember { ServiceWrites.isolatedService() == MediaServiceType.MANGABAKA }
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

        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(32.dp)) {
            EditorTitle()
            Box(Modifier.height(16.dp))
            EditorDropdown(stringResource(R.string.status), R.drawable.ic_round_playlist_play_24, statusStrings.toList(), ed.status) { ed.pickStatus(it) }
            Box(Modifier.height(16.dp))
            ProgressRow(ed.progress, total, { ed.progress = it }, onPlus = { ed.plus() }, onMinus = { ed.minus() })
            if (media.manga != null) {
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
            Box(Modifier.height(16.dp))
            ScoreField(ed.score) { ed.score = it }
            if (!isolated) Box(Modifier.height(16.dp))
            if (!isolated) Row {
                EditorPickerField(stringResource(R.string.started_at), ed.startText, R.drawable.ic_round_date_range_24, Modifier.weight(1f)) {
                    tryWith(false) { if (!start.dialog.isShowing) start.dialog.show() }
                }
                Box(Modifier.width(16.dp))
                EditorPickerField(stringResource(R.string.completed_at), ed.endText, null, Modifier.weight(1f)) {
                    tryWith(false) { if (!end.dialog.isShowing) end.dialog.show() }
                }
            }
            Box(Modifier.height(16.dp))
            OtherHeader(otherOpen) { otherOpen = !otherOpen }
            if (otherOpen) {
                OtherSection(
                    media, ed.rewatch, { ed.rewatch = it }, ed.notes, { ed.notes = it }, ed.private, { ed.private = it },
                    ed.hide, { ed.hide = it; ed.hideChanged = true }, ed.custom, !rescue && !nonAnilist,
                    entryDetails = !isolated,
                    privateSwitch = (!rescue && !nonAnilist) || mangaBaka,
                )
            }
            Box(Modifier.height(16.dp))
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
        entryDetails: Boolean = true,
        privateSwitch: Boolean = anilistFeatures,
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
        if (anilistFeatures && custom.isNotEmpty()) {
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

        media.userProgressVolumes = progressVolumes ?: media.userProgressVolumes
        // Only what the editor showed: Comick's editor hides dates, rereads, notes and privacy, and
        // their empty values would otherwise clear them on AniList and MangaBaka. Privacy is shown
        // only where it is saved (AniList, MangaBaka).
        val comick = ServiceWrites.isolatedService() == MediaServiceType.COMICK
        val privacyShown = MediaServiceType.anilistFeatures() || ServiceWrites.isolatedService() == MediaServiceType.MANGABAKA
        val extras = ServiceWrites.ListExtras(
            volumes = progressVolumes.takeIf { media.manga != null },
            rereads = if (comick) null else rewatch ?: 0,
            notes = if (comick) null else notes,
            isPrivate = media.isListPrivate.takeIf { privacyShown },
            start = if (comick) null else startD,
            end = if (comick) null else endD,
        )
        if (ServiceWrites.saveIsolated(media, status, progress, score, extras) != null) return@withContext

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
        ServiceWrites.mirrorSave(media, status, progress, score, extras = extras)
    }
}
