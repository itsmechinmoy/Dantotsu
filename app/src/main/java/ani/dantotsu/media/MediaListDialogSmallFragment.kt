package ani.dantotsu.media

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
        val statusStrings = remember {
            if (media.manga == null) resources.getStringArray(R.array.status_anime)
            else resources.getStringArray(R.array.status_manga)
        }
        val total = remember { media.anime?.totalEpisodes ?: media.manga?.totalChapters }
        val rescue = remember { PrefManager.getVal<Boolean>(PrefName.RescueMode) }
        val removeList = remember { PrefManager.getCustomVal<Set<String>>("removeList", emptySet()) }
        var status by remember {
            mutableStateOf(
                if (media.userStatus != null) statusStrings[statuses.indexOf(media.userStatus).coerceAtLeast(0)]
                else statusStrings[0]
            )
        }
        var progress by remember { mutableStateOf(media.userProgress?.toString() ?: "") }
        var score by remember { mutableStateOf(if (media.userScore != 0) (media.userScore / 10.0).toString() else "") }
        var private by remember { mutableStateOf(media.isListPrivate) }
        var hide by remember { mutableStateOf(media.id.toString() in removeList) }
        var hideChanged by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val maxLimit = total ?: 5000

        SheetSurface {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    stringResource(R.string.list_editor),
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = androidx.compose.ui.text.TextStyle(fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 20.sp),
                    modifier = Modifier.fillMaxWidth(),
                )
                DropdownLine(stringResource(R.string.status), statusStrings.toList(), status) { status = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LabeledField(
                        value = progress,
                        onValueChange = { v ->
                            val n = v.toIntOrNull()
                            if (v.isEmpty() || (n != null && n in 0..(total ?: Int.MAX_VALUE) && v.length <= (total ?: 99999).toString().length)) progress = v
                        },
                        label = stringResource(R.string.progress) + " / ${total ?: '?'}",
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(onClick = {
                        if (status == statusStrings[0]) status = statusStrings[1]
                        val init = progress.toIntOrNull() ?: 0
                        if (init < maxLimit) progress = "${init + 1}"
                        if (init + 1 == maxLimit) status = statusStrings[2]
                    }) { Text("+1") }
                    OutlinedButton(onClick = {
                        val init = progress.toIntOrNull() ?: 0
                        if (init > 0) progress = "${init - 1}"
                    }) { Text("-1") }
                }
                LabeledField(
                    value = score,
                    onValueChange = { v ->
                        val n = v.toDoubleOrNull()
                        if (v.isEmpty() || (n != null && n in 0.0..10.0 && v.length <= 4)) score = v
                    },
                    label = stringResource(R.string.score),
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!rescue) {
                    SwitchLine(stringResource(R.string.list_private), null, private) { private = it; media.isListPrivate = it }
                }
                SwitchLine(stringResource(R.string.hide_in_home_screen), null, hide) { hide = it; hideChanged = true }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                media.deleteFromList(scope, onSuccess = {
                                    Refresh.all()
                                    snackString(getString(R.string.deleted_from_list))
                                    dismissAllowingStateLoss()
                                }, onError = { e ->
                                    withContext(Dispatchers.Main) {
                                        snackString(getString(R.string.delete_fail_reason, e.message))
                                    }
                                }, onNotFound = {
                                    snackString(getString(R.string.no_list_id))
                                })
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.delete)) }
                    Button(
                        onClick = {
                            scope.launch {
                                executeSave(statuses, statusStrings, progress, score, status)
                                if (hideChanged) {
                                    PrefManager.setCustomVal(
                                        "removeList",
                                        if (hide) removeList.plus(media.id.toString()) else removeList.minus(media.id.toString())
                                    )
                                }
                                Refresh.all()
                                snackString(getString(R.string.list_updated))
                                dismissAllowingStateLoss()
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.save)) }
                }
            }
        }
    }

    private suspend fun executeSave(statuses: Array<String>, statusStrings: Array<String>, p: String, sc: String, st: String) =
        withContext(Dispatchers.IO) {
            val progress = p.toIntOrNull()
            val progressVolumes = media.userProgressVolumes
            val score = sc.toDoubleOrNull()?.times(10)?.toInt()
            val statusText = st
            val status = statuses[statusStrings.indexOf(statusText).coerceAtLeast(0)]
            val startD = media.userStartedAt
            val endD = media.userCompletedAt
            val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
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
            } else {
                Anilist.mutation.editList(
                    mediaID = media.id,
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
            if (media.anime == null) {
                MangaBaka.query.editList(
                    media,
                    status,
                    progress,
                    score?.toDouble()
                )
                Comick.query.editList(
                    media,
                    status,
                    progress,
                    score?.toDouble()
                )
            }
        }
}
