package ani.dantotsu.media

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.ui.components.LabeledField
import ani.dantotsu.ui.theme.PoppinsFamily

/** Status labels for the media's type (anime or manga wording). */
internal fun statusLabels(resources: Resources, media: Media): Array<String> =
    if (media.manga == null) resources.getStringArray(R.array.status_anime)
    else resources.getStringArray(R.array.status_manga)

/** The status label the entry currently has, or the first one. */
internal fun initialStatus(media: Media, statuses: Array<String>, labels: Array<String>): String =
    if (media.userStatus != null) labels[statuses.indexOf(media.userStatus).coerceAtLeast(0)] else labels[0]

/** The score field text for the entry (empty when unscored). */
internal fun initialScore(media: Media): String =
    if (media.userScore != 0) (media.userScore / 10.0).toString() else ""

@Composable
internal fun EditorTitle() {
    Text(
        stringResource(R.string.list_editor),
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Progress field with the +1 / -1 buttons. */
@Composable
internal fun ProgressRow(
    progress: String,
    total: Int?,
    onProgress: (String) -> Unit,
    onPlus: () -> Unit,
    onMinus: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        LabeledField(
            value = progress,
            onValueChange = { v -> if (acceptsCount(v, total)) onProgress(v) },
            label = stringResource(R.string.progress) + " / ${total ?: '?'}",
            keyboardType = KeyboardType.Number,
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(onClick = onPlus) { Text("+1") }
        OutlinedButton(onClick = onMinus) { Text("-1") }
    }
}

@Composable
internal fun ScoreField(score: String, onScore: (String) -> Unit) {
    LabeledField(
        value = score,
        onValueChange = { v -> if (acceptsScore(v)) onScore(v) },
        label = stringResource(R.string.score),
        keyboardType = KeyboardType.Decimal,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun DeleteSaveRow(onDelete: () -> Unit, onSave: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        OutlinedButton(onClick = onDelete, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.delete)) }
        Button(onClick = onSave, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.save)) }
    }
}
