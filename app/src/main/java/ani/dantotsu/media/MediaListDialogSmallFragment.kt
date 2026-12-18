package ani.dantotsu.media

import ani.dantotsu.connections.ServiceWrites
import ani.dantotsu.connections.MediaServiceType
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.MaterialTheme
import ani.dantotsu.ui.theme.padding
import android.os.Bundle
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.PendingProgressUpdate
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.FuzzyDate
import ani.dantotsu.connections.comick.Comick
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.others.getSerialized
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.tryWith
import java.io.Serializable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.DropdownLine
import ani.dantotsu.ui.components.LabeledField
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.components.SwitchLine

/** Compact list editor: status, progress, score, privacy and delete/save. */
class MediaListDialogSmallFragment : ComposeBottomSheetFragment() {

    private lateinit var media: Media

    companion object {
        fun newInstance(m: Media): MediaListDialogSmallFragment =
            MediaListDialogSmallFragment().apply {
                arguments = Bundle().apply {
                    putSerializable("media", m as Serializable)
                }
            }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {
            media = it.getSerialized("media")!!
        }
    }

    @Composable
    override fun Content() {
        val statuses = remember { resources.getStringArray(R.array.status) }
        val statusStrings = remember { statusLabels(resources, media) }
        val total = remember { media.anime?.totalEpisodes ?: media.manga?.totalChapters }
        val rescue = remember { PrefManager.getVal<Boolean>(PrefName.RescueMode) }
        val removeList = remember { PrefManager.getCustomVal<Set<String>>("removeList", emptySet()) }
        var status by remember { mutableStateOf(initialStatus(media, statuses, statusStrings)) }
        var progress by remember { mutableStateOf(media.userProgress?.toString() ?: "") }
        var score by remember { mutableStateOf(initialScore(media)) }
        var private by remember { mutableStateOf(media.isListPrivate) }
        var hide by remember { mutableStateOf(media.id.toString() in removeList) }
        var hideChanged by rememberSaveable { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val maxLimit = total ?: 5000

        SheetSurface(handle = false) {
          Box(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(MaterialTheme.padding.extraLarge),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                EditorTitle()
                EditorDropdown(stringResource(R.string.status), R.drawable.ic_round_playlist_play_24, statusStrings.toList(), status) { status = it }
                ProgressRow(
                    progress, total, { progress = it },
                    onPlus = {
                        if (status == statusStrings[0]) status = statusStrings[1]
                        val init = progress.toIntOrNull() ?: 0
                        if (init < maxLimit) progress = "${init + 1}"
                        if (init + 1 == maxLimit) status = statusStrings[2]
                    },
                    onMinus = {
                        val init = progress.toIntOrNull() ?: 0
                        if (init > 0) progress = "${init - 1}"
                    },
                )
                // no gap between the score and the first switch
                Column {
                    ScoreField(score) { score = it }
                    if (!rescue && MediaServiceType.anilistFeatures()) {
                        EditorSwitch(stringResource(R.string.list_private), private) { private = it; media.isListPrivate = it }
                    }
                }
                EditorSwitch(stringResource(R.string.hide_in_home_screen), hide) { hide = it; hideChanged = true }
                DeleteSaveRow(
                    onDelete = { scope.launch { deleteListEntry(media, scope) { dismissAllowingStateLoss() } } },
                    onSave = {
                        scope.launch {
                            val saved = executeSave(statuses, statusStrings, progress, score, status)
                            if (hideChanged) {
                                PrefManager.setCustomVal(
                                    "removeList",
                                    if (hide) removeList.plus(media.id.toString()) else removeList.minus(media.id.toString())
                                )
                            }
                            Refresh.all()
                            // A failed MangaBaka or Comick write says so instead of claiming the list was updated.
                            snackString(getString(if (saved) R.string.list_updated else R.string.list_change_failed))
                            dismissAllowingStateLoss()
                        }
                    },
                )
            }
            // the old layout drew the grab handle over the content, 14dp from the top
            Box(
                Modifier.align(Alignment.TopCenter).padding(top = 14.dp).size(width = 32.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.primary),
            )
          }
        }
    }

    private suspend fun executeSave(statuses: Array<String>, statusStrings: Array<String>, p: String, sc: String, st: String): Boolean =
        withContext(Dispatchers.IO) {
            val progress = p.toIntOrNull()
            val progressVolumes = media.userProgressVolumes
            val score = sc.toDoubleOrNull()?.times(10)?.toInt()
            val statusText = st
            val status = statuses[statusStrings.indexOf(statusText).coerceAtLeast(0)]
            val startD = media.userStartedAt
            val endD = media.userCompletedAt
            ServiceWrites.saveIsolated(media, status, progress, score)?.let { return@withContext it }
            val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
            val alId = media.anilistId
            if (rescueMode) {
                val pending = PendingProgressUpdate(
                    mediaId = media.id,
                    idMAL = media.idMAL,
                    isAnime = media.anime != null,
                    progress = progress ?: 0,
                    status = status,
                    score = score,
                    isPrivate = media.isListPrivate,
                )
                val existing: List<PendingProgressUpdate> =
                    PrefManager.getVal(PrefName.PendingProgressUpdates, listOf())
                val updated = existing.filterNot { it.mediaId == media.id } + pending
                PrefManager.setVal(PrefName.PendingProgressUpdates, updated)
            } else if (alId != null) {
                Anilist.mutation.editList(
                    mediaID = alId,
                    progress = progress,
                    progressVolumes = progressVolumes,
                    score = score,
                    status = status,
                    private = media.isListPrivate
                )
            }
            MAL.query.editList(
                media.idMAL,
                media.anime != null,
                progress,
                score,
                status,
                start = startD,
                end = endD
            )
            ServiceWrites.mirrorSave(media, status, progress, score)
            true
        }
}
