package ani.dantotsu.media

import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.DropdownMenu
import android.content.res.Resources
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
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

internal val EditorShape = RoundedCornerShape(16.dp)
internal val EditorTextStyle = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)

/** `text_input_stroke_color`: the container colour until the field has focus. */
@Composable
private fun editorColors() = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.primaryContainer)

/** Outlined, 16dp-rounded field with a start icon: the old list editor's TextInputLayout. */
@Composable
internal fun EditorField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    icon: Int,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    suffix: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        singleLine = singleLine,
        label = { Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(painterResource(icon), null) },
        suffix = suffix?.let { { Text(it) } },
        shape = EditorShape,
        colors = editorColors(),
        textStyle = EditorTextStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
    )
}

/** Read-only field that opens [onClick] (the date pickers). */
@Composable
internal fun EditorPickerField(label: String, value: String, icon: Int?, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier) {
        OutlinedTextField(
            value = value, onValueChange = {}, readOnly = true, singleLine = true,
            label = { Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, fontSize = 13.sp) },
            leadingIcon = icon?.let { { Icon(painterResource(it), null) } },
            shape = EditorShape,
            colors = editorColors(),
            textStyle = EditorTextStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
            modifier = Modifier.fillMaxWidth(),
        )
        Box(Modifier.matchParentSize().clickable(onClick = onClick))
    }
}

/** Exposed dropdown with the old editor's rounded outline and start icon. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditorDropdown(label: String, icon: Int, options: List<String>, selected: String, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var anchorWidth by remember { mutableStateOf(0) }
    ExposedDropdownMenuBox(open, { open = it }) {
        OutlinedTextField(
            value = selected.uppercase(), onValueChange = {}, readOnly = true, singleLine = true,
            label = { Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(painterResource(icon), null) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            shape = EditorShape,
            colors = editorColors(),
            textStyle = EditorTextStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
            modifier = Modifier.fillMaxWidth().onSizeChanged { anchorWidth = it.width }.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        // Follows the theme (black on OLED), with the field's outline so it does not blend into the sheet.
        DropdownMenu(
            open, { open = false },
            modifier = Modifier.width(with(LocalDensity.current) { anchorWidth.toDp() }),
            // a small gap so the menu's outline does not touch the field's
            offset = androidx.compose.ui.unit.DpOffset(0.dp, 4.dp),
            shape = EditorShape,
            containerColor = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primaryContainer),
        ) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(option, style = EditorTextStyle) }, onClick = { open = false; onSelect(option) })
            }
        }
    }
}

@Composable
internal fun EditorTitle() {
    Text(
        stringResource(R.string.list_editor),
        color = MaterialTheme.colorScheme.onSurface,
        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
        modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 16.dp).wrapContentHeight(Alignment.CenterVertically),
    )
}

@Composable
private fun StepButton(text: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.padding(top = 8.dp).height(56.dp),
        shape = EditorShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primaryContainer),
        contentPadding = PaddingValues(horizontal = 12.dp),
    ) { Text(text, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp)) }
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
    Row(verticalAlignment = Alignment.CenterVertically) {
        EditorField(
            value = progress,
            onValueChange = { v -> if (acceptsCount(v, total)) onProgress(v) },
            label = stringResource(R.string.progress),
            icon = R.drawable.ic_round_add_circle_outline_24,
            keyboardType = KeyboardType.Number,
            suffix = "/ ${total ?: '?'}",
            modifier = Modifier.weight(1f),
        )
        Box(Modifier.width(8.dp))
        StepButton("+1\u0020", onPlus)
        Box(Modifier.width(8.dp))
        StepButton("-1\u0020", onMinus)
    }
}

@Composable
internal fun ScoreField(score: String, onScore: (String) -> Unit) {
    EditorField(
        value = score,
        onValueChange = { v -> if (acceptsScore(v)) onScore(v) },
        label = stringResource(R.string.score),
        icon = R.drawable.ic_round_star_24,
        keyboardType = KeyboardType.Decimal,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** The "Other" header: secondary-coloured, 48dp, with the drop-down arrow at the end. */
@Composable
internal fun OtherHeader(open: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(48.dp).clickable(onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.other),
            color = MaterialTheme.colorScheme.secondary,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
            modifier = Modifier.weight(1f),
        )
        Icon(
            painterResource(R.drawable.ic_round_arrow_drop_down_24), null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.then(if (open) Modifier.rotate(180f) else Modifier),
        )
    }
}

@Composable
internal fun DeleteSaveRow(onDelete: () -> Unit, onSave: () -> Unit, deleteLabel: String? = null) {
    val stroke = BorderStroke(1.dp, MaterialTheme.colorScheme.primaryContainer)
    val label = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    Row(Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = onDelete, shape = EditorShape, border = stroke,
            contentPadding = PaddingValues(8.dp),
            modifier = Modifier.width(128.dp).height(56.dp),
        ) { Text(deleteLabel ?: stringResource(R.string.delete), style = label) }
        OutlinedButton(
            onClick = onSave, shape = EditorShape, border = stroke,
            contentPadding = PaddingValues(8.dp),
            modifier = Modifier.padding(start = 16.dp).weight(1f).height(56.dp),
        ) { Text(stringResource(R.string.save), style = label) }
    }
}

@Composable
internal fun EditorSwitch(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    // MaterialSwitch kept a 48dp touch target
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f),
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
        )
        ani.dantotsu.ui.components.AppSwitch(checked = checked, onCheckedChange = null)
    }
}
