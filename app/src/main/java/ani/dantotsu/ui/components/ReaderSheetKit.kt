package ani.dantotsu.ui.components

import ani.dantotsu.ui.theme.LocalExpressive
import ani.dantotsu.settings.pullUp
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.interaction.MutableInteractionSource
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

/** Building blocks of the in-reader settings sheets (manga and novel), laid out as their old XML was. */

/** The side margin of the sheet's rows: 20dp in the manga sheet, 32dp in the novel one. */
val LocalSheetInset = compositionLocalOf { 20.dp }

private fun poppins(size: Int, weight: FontWeight = FontWeight.Bold) =
    TextStyle(fontFamily = PoppinsFamily, fontWeight = weight, fontSize = size.sp)

/** The 36x4 drag handle of the tabbed reader sheet. */
@Composable
fun SheetHandle() {
    Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(width = 36.dp, height = 4.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.outline))
    }
}

@Composable
fun SheetTabs(titles: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    if (LocalExpressive.current && titles.size in 2..4) {
        // M3 Expressive: the tabs as one connected button group; the open one grows and fills.
        ExpressiveButtonGroup(
            count = titles.size, selected = selected, onSelect = onSelect,
            selectedWeight = 1.4f,
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, top = 2.dp, end = 14.dp, bottom = 8.dp),
        ) { i, on ->
            Text(
                titles[i], color = androidx.compose.material3.LocalContentColor.current,
                style = poppins(12, if (on) FontWeight.Bold else FontWeight.SemiBold), maxLines = 1,
                textAlign = TextAlign.Center,
            )
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 14.dp, top = 2.dp, end = 14.dp, bottom = 8.dp).clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp),
    ) {
        titles.forEachIndexed { index, title ->
            val on = index == selected
            Box(
                Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    // plain clickable TextViews: a press showed nothing
                    .clickable(interactionSource = null, indication = null) { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    title,
                    color = if (on) MaterialTheme.colorScheme.primary else colorResource(R.color.grey_60),
                    style = poppins(12, FontWeight.SemiBold),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
fun SheetTitleBar(title: String, subtitle: String, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 6.dp, end = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_round_menu_book_24), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, style = poppins(17))
            Text(
                subtitle, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = poppins(11, FontWeight.SemiBold), modifier = Modifier.padding(top = 1.dp),
            )
        }
        Box(Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_round_close_24), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun SectionLabel(text: String, icon: Int? = null, top: Int = 0) {
    Row(
        Modifier.fillMaxWidth().padding(start = LocalSheetInset.current, end = LocalSheetInset.current, top = top.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Icon(painterResource(it), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 12.dp).size(24.dp)) }
        Text(text, color = MaterialTheme.colorScheme.onSurface, style = poppins(14))
    }
}

@Composable
fun InfoText(text: String, size: Int = 12, pull: Int = 0) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurface,
        style = poppins(size, FontWeight.Normal),
        modifier = Modifier.fillMaxWidth().pullUp(pull)
            .padding(start = LocalSheetInset.current, end = LocalSheetInset.current, bottom = 8.dp).alpha(0.58f),
    )
}

@Composable
fun SwitchLine(text: String, icon: Int?, checked: Boolean, enabled: Boolean = true, height: Int = 56, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = height.dp)
            .clickable(enabled = enabled) { onChange(!checked) }
            .padding(horizontal = LocalSheetInset.current)
            .alpha(if (enabled) 1f else 0.5f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Icon(painterResource(it), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 16.dp).size(24.dp)) }
        Text(text, color = MaterialTheme.colorScheme.onSurface, style = poppins(14), modifier = Modifier.weight(1f))
        AppSwitch(checked = checked, onCheckedChange = null, enabled = enabled, colors = switchColors())
    }
}

/** `button_switch_track`: the old switches had a background-coloured thumb when on and an accent one when off. */
@Composable
fun switchColors() = SwitchDefaults.colors(
    checkedThumbColor = MaterialTheme.colorScheme.background,
    uncheckedThumbColor = MaterialTheme.colorScheme.primary,
)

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
    labelStyle: TextStyle = poppins(14),
    top: Int = 8,
    labelAlpha: Float = 1f,
) {
    val steps = if (step > 0f) ((to - from) / step).toInt() - 1 else 0
    Column(Modifier.fillMaxWidth().padding(horizontal = LocalSheetInset.current)) {
        Row(Modifier.padding(top = top.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = MaterialTheme.colorScheme.onSurface, style = labelStyle, modifier = Modifier.weight(1f).alpha(labelAlpha))
            Text(valueText, color = MaterialTheme.colorScheme.primary, style = poppins(13))
        }
        ani.dantotsu.ui.components.AppSlider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onFinished,
            valueRange = from..to,
            steps = steps.coerceAtLeast(0),
        )
    }
}

/** Icon buttons, the picked one at full strength and the others dimmed, with the picked option's name beside them. */
@Composable
fun IconChoiceLine(
    title: String,
    valueText: String,
    icons: List<Int>,
    selected: Int,
    onSelect: (Int) -> Unit,
    descriptions: List<String> = emptyList(),
    size: Int = 44,
    spacing: Int = 6,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    valueStyle: TextStyle = poppins(14),
    valueColor: Color = MaterialTheme.colorScheme.secondary,
    iconRotation: Float = 0f,
    top: Int = 8,
    bottom: Int = 8,
    end: Int = 0,
    card: Color? = colorResource(R.color.nav_bg_inv),
    corner: Int = 14,
    iconSize: Int? = null,
    titleOnTop: Boolean = false,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = LocalSheetInset.current).padding(top = top.dp, end = end.dp, bottom = bottom.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // the novel sheet's text column was match_parent, so its lines sat at the row's top
        Column(Modifier.weight(1f).then(if (titleOnTop) Modifier.align(Alignment.Top) else Modifier)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, style = poppins(14), modifier = Modifier.alpha(0.58f))
            Text(valueText, color = valueColor, style = valueStyle)
        }
        icons.forEachIndexed { index, icon ->
            Box(
                Modifier
                    .padding(start = if (index == 0) 0.dp else spacing.dp)
                    .size(size.dp)
                    .clip(RoundedCornerShape(corner.dp))
                    // each ImageButton sat on a nav_bg_inv CardView
                    .then(if (card != null) Modifier.background(card) else Modifier)
                    .clickable { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(icon), descriptions.getOrNull(index),
                    tint = tint,
                    modifier = Modifier
                        // an ImageButton draws its icon at its own size (scaleType center), not stretched to the button
                        .then(if (iconSize != null) Modifier.size(iconSize.dp) else Modifier)
                        .graphicsLayer(scaleX = if (icon == R.drawable.ic_round_amp_stories_24) -1f else 1f, rotationZ = iconRotation)
                        .alpha(if (icons.size == 1 || index == selected) 1f else 0.33f),
                )
            }
        }
    }
}

/** Single-select filter chips, with an optional heading. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipChoiceLine(
    title: String,
    labels: List<String>,
    selected: Int,
    bottom: Int = 12,
    labelStyle: TextStyle = poppins(12, FontWeight.SemiBold),
    onSelect: (Int) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(start = LocalSheetInset.current, end = LocalSheetInset.current, bottom = bottom.dp)) {
        if (title.isNotEmpty()) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, style = poppins(14), modifier = Modifier.padding(bottom = 6.dp))
        }
        if (LocalExpressive.current && labels.size in 2..4) {
            ExpressiveButtonGroup(labels.size, selected, onSelect, Modifier.fillMaxWidth()) { i, _ ->
                Text(labels[i], style = labelStyle, maxLines = 1, color = androidx.compose.material3.LocalContentColor.current)
            }
            return@Column
        }
        // Material 3 ChipGroup: 8dp between chips and between rows
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            labels.forEachIndexed { index, label ->
                val on = index == selected
                FilterChip(
                    selected = on,
                    onClick = { onSelect(index) },
                    label = { Text(label, style = labelStyle) },
                    leadingIcon = if (on) {
                        { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(18.dp)) }
                    } else null,
                    shape = chipShape(on),
                )
            }
        }
    }
}

/** The novel sheet's `Spinner` row: a 170x48 drop-down beside its label. */
@Composable
fun SpinnerLine(label: String, options: List<String>, selected: String, top: Int = 0, onSelect: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    // a baseline-aligned LinearLayout: the label lines up with the selected item, which item_dropdown
    // lays 16dp from the spinner's top
    Row(
        Modifier.fillMaxWidth().padding(horizontal = LocalSheetInset.current).padding(top = top.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurface, style = poppins(14), modifier = Modifier.weight(1f).padding(top = 16.dp))
        Box {
            Row(
                Modifier.size(width = 170.dp, height = 48.dp).clickable { open = true }.padding(start = 8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                // item_dropdown as the selected view: poppins_bold, clipped rather than ellipsized
                Text(
                    selected, color = MaterialTheme.colorScheme.onSurface, style = poppins(14),
                    maxLines = 1, softWrap = false, overflow = TextOverflow.Clip, modifier = Modifier.weight(1f).padding(top = 16.dp),
                )
                Icon(
                    painterResource(R.drawable.ic_round_arrow_drop_down_24), null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = RoundedCornerShape(16.dp)) {
                options.forEach { option ->
                    DropdownMenuItem(text = { DropdownLabel(option) }, onClick = { open = false; onSelect(option) })
                }
            }
        }
    }
}

/** A number between minus and plus buttons; typing a value commits when the field loses focus. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StepperLine(
    label: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    onCommit: (String) -> Unit,
    top: Int = 10,
) {
    var text by remember(value) { mutableStateOf(value) }
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = LocalSheetInset.current).padding(top = top.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurface, style = poppins(14), modifier = Modifier.weight(1f))
        StepButton(R.drawable.ic_minus, onMinus)
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            interactionSource = interaction,
            textStyle = TextStyle(fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier
                .padding(horizontal = 8.dp)
                .size(width = 64.dp, height = 40.dp)
                .onFocusChanged { if (!it.isFocused && text != value) onCommit(text) },
        ) { field ->
            OutlinedTextFieldDefaults.DecorationBox(
                value = text, innerTextField = field, enabled = true, singleLine = true,
                visualTransformation = VisualTransformation.None, interactionSource = interaction,
                contentPadding = PaddingValues(horizontal = 12.dp),
                container = {
                    OutlinedTextFieldDefaults.Container(
                        enabled = true, isError = false, interactionSource = interaction, shape = RoundedCornerShape(4.dp),
                    )
                },
            )
        }
        StepButton(R.drawable.ic_add, onPlus)
    }
}

@Composable
private fun StepButton(icon: Int, onClick: () -> Unit) {
    // a padding-free 48dp ImageButton on a nav_bg_inv CardView; scaleType center keeps the icon at its own size
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(colorResource(R.color.nav_bg_inv))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.onSurface)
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
            ani.dantotsu.ui.components.AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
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
