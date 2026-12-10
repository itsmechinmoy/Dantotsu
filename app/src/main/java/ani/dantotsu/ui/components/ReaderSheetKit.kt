package ani.dantotsu.ui.components

import androidx.compose.runtime.saveable.rememberSaveable
import ani.dantotsu.ui.theme.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.ui.theme.PoppinsFamily

/** Building blocks of the in-reader settings sheets (manga and novel), shared so both look the same. */

@Composable
fun SheetTabs(titles: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        titles.forEachIndexed { index, title ->
            val on = index == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    title,
                    color = if (on) MaterialTheme.colorScheme.primary else colorResource(R.color.grey_60),
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun SheetTitleBar(title: String, subtitle: String, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, top = 16.dp, end = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_round_menu_book_24), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp))
            Text(subtitle, color = MaterialTheme.colorScheme.primary, maxLines = 1, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp))
        }
        Icon(
            painterResource(R.drawable.ic_round_close_24), null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onClose).padding(MaterialTheme.padding.small),
        )
    }
}

@Composable
fun SectionLabel(text: String, icon: Int? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        icon?.let { Icon(painterResource(it), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 12.dp).size(20.dp)) }
        Text(text, color = MaterialTheme.colorScheme.onSurface, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp))
    }
}

@Composable
fun InfoText(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurface,
        style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp),
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 4.dp).alpha(0.6f),
    )
}

@Composable
fun SwitchLine(text: String, icon: Int?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled) { onChange(!checked) }
            .padding(horizontal = 24.dp)
            .alpha(if (enabled) 1f else 0.5f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Icon(painterResource(it), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 16.dp).size(24.dp)) }
        Text(text, color = MaterialTheme.colorScheme.onSurface, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp), modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** A labelled value (shown on the right) over a slider; [onChange] fires while dragging, [onFinished] on release. */
@Composable
fun SliderLine(
    label: String,
    valueText: String,
    value: Float,
    from: Float,
    to: Float,
    step: Float,
    onChange: (Float) -> Unit,
    onFinished: (() -> Unit)? = null,
) {
    val steps = if (step > 0f) ((to - from) / step).toInt() - 1 else 0
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = MaterialTheme.colorScheme.onSurface, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp), modifier = Modifier.weight(1f))
            Text(valueText, color = MaterialTheme.colorScheme.primary, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp))
        }
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onFinished,
            valueRange = from..to,
            steps = steps.coerceAtLeast(0),
        )
    }
}

/** Icon buttons, the picked one at full strength and the others dimmed, with the picked option's name above. */
@Composable
fun IconChoiceLine(title: String, valueText: String, icons: List<Int>, selected: Int, onSelect: (Int) -> Unit, descriptions: List<String> = emptyList()) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = MaterialTheme.colorScheme.onSurface, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp))
                Text(valueText, color = MaterialTheme.colorScheme.onSurface, style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp), modifier = Modifier.alpha(0.6f))
            }
            icons.forEachIndexed { index, icon ->
                Icon(
                    painterResource(icon), descriptions.getOrNull(index),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .clickable { onSelect(index) }
                        .padding(10.dp)
                        .alpha(if (index == selected) 1f else 0.33f),
                )
            }
        }
    }
}

/** Single-select chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipChoiceLine(title: String, labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp)) {
        Text(title, color = MaterialTheme.colorScheme.onSurface, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp), modifier = Modifier.padding(bottom = 6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            labels.forEachIndexed { index, label ->
                FilterChip(selected = index == selected, onClick = { onSelect(index) }, label = { Text(label) })
            }
        }
    }
}

/** A number with minus and plus buttons; typing a value commits when the field loses focus. */
@Composable
fun StepperLine(
    label: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    onCommit: (String) -> Unit,
) {
    var text by remember(value) { mutableStateOf(value) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = MaterialTheme.colorScheme.onSurface, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp), modifier = Modifier.weight(1f))
        Icon(
            painterResource(R.drawable.ic_minus), null, tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onMinus).padding(10.dp),
        )
        androidx.compose.foundation.text.BasicTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            textStyle = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
            modifier = Modifier
                .width(72.dp)
                .onFocusChanged { if (!it.isFocused && text != value) onCommit(text) }
                .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(8.dp))
                .padding(vertical = 8.dp),
        )
        Icon(
            painterResource(R.drawable.ic_add), null, tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onPlus).padding(10.dp),
        )
    }
}

/** A label with the current choice; tapping opens a menu of [options]. */
@Composable
fun DropdownLine(label: String, options: List<String>, selected: String, onSelect: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = MaterialTheme.colorScheme.onSurface, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp), modifier = Modifier.weight(1f))
        Box {
            Text(
                selected,
                color = MaterialTheme.colorScheme.primary,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .clickable { open = true }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
            androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { option ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(option) },
                        onClick = { open = false; onSelect(option) },
                    )
                }
            }
        }
    }
}
