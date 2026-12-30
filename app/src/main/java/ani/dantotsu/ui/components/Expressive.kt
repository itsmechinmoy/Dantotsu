package ani.dantotsu.ui.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.SegmentedButton
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.alpha
import kotlinx.coroutines.delay
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LoadingIndicatorDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.ui.theme.LocalExpressive
import ani.dantotsu.ui.theme.PoppinsFamily

/**
 * The app's indeterminate spinner: the classic ring, or the shape-morphing M3 Expressive
 * loading indicator when that setting is on.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ProgressSpinner(
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    strokeWidth: Dp = ProgressIndicatorDefaults.CircularStrokeWidth,
    strokeCap: StrokeCap = ProgressIndicatorDefaults.CircularIndeterminateStrokeCap,
) {
    if (LocalExpressive.current) {
        LoadingIndicator(modifier, color = color.takeOrElse { LoadingIndicatorDefaults.indicatorColor })
    } else {
        CircularProgressIndicator(
            modifier,
            color = color.takeOrElse { ProgressIndicatorDefaults.circularColor },
            strokeWidth = strokeWidth,
            strokeCap = strokeCap,
        )
    }
}

@Composable
private inline fun Color.takeOrElse(block: @Composable () -> Color): Color = if (this != Color.Unspecified) this else block()

/** The app's switch; with M3 Expressive on, the checked thumb carries a check mark. */
@Composable
fun AppSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: SwitchColors = SwitchDefaults.colors(),
) {
    val thumb: (@Composable () -> Unit)? = if (LocalExpressive.current && checked) {
        { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(SwitchDefaults.IconSize)) }
    } else null
    Switch(checked, onCheckedChange, modifier, thumbContent = thumb, enabled = enabled, colors = colors)
}

/** Colours of an [ExpressiveButtonGroup]; the defaults match the app's outlined chips. */
data class GroupColors(
    val container: Color,
    val content: Color,
    val border: Color?,
    val selectedContainer: Color,
    val selectedContent: Color,
)

object ExpressiveGroupDefaults {
    /** The old season chips: surface fill, primaryContainer outline; the pick gets a tint of it. */
    @Composable
    fun outlined() = MaterialTheme.colorScheme.let {
        GroupColors(
            container = it.surface, content = it.onSurfaceVariant, border = it.primaryContainer,
            selectedContainer = it.primaryContainer.copy(alpha = 0.28f), selectedContent = it.primary,
        )
    }

    /** Like Material's segmented buttons: outline, and a secondaryContainer fill on the pick. */
    @Composable
    fun segmented() = MaterialTheme.colorScheme.let {
        GroupColors(
            container = it.surface, content = it.onSurface, border = it.outline,
            selectedContainer = it.secondaryContainer, selectedContent = it.onSecondaryContainer,
        )
    }
}

/**
 * The M3 Expressive connected button group with one pick: the picked button fills, rounds into a
 * pill and widens on the expressive spring while the others shrink, and a pressed button stretches
 * a little before it settles. [onLongClick] gives each button a long press too.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveButtonGroup(
    count: Int,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 40.dp,
    selectedWeight: Float = 1.7f,
    colors: GroupColors = ExpressiveGroupDefaults.outlined(),
    onLongClick: ((Int) -> Unit)? = null,
    content: @Composable (index: Int, selected: Boolean) -> Unit,
) {
    Row(
        modifier.height(height).alpha(if (enabled) 1f else 0.38f),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        repeat(count) { i ->
            GroupButton(
                index = i, count = count, picked = i == selected, enabled = enabled,
                selectedWeight = selectedWeight, colors = colors,
                onClick = { onSelect(i) },
                onLongClick = onLongClick?.let { { it(i) } },
            ) { content(i, i == selected) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun androidx.compose.foundation.layout.RowScope.GroupButton(
    index: Int,
    count: Int,
    picked: Boolean,
    enabled: Boolean,
    selectedWeight: Float,
    colors: GroupColors,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motion = MaterialTheme.motionScheme
    val baseWeight = if (picked) selectedWeight else 1f
    val pressBoost = if (pressed) 0.15f else 0f
    val weight by animateFloatAsState(
        baseWeight + pressBoost,
        motion.defaultSpatialSpec(), label = "weight",
    )
    // Inner corners: tight where buttons meet, rounder while pressed; the pick is a full pill.
    val inner by animateFloatAsState(
        when {
            picked -> 50f
            pressed -> 30f
            else -> 18f
        },
        motion.fastSpatialSpec(), label = "inner",
    )
    val fill by animateColorAsState(
        if (picked) colors.selectedContainer else colors.container, motion.defaultEffectsSpec(), label = "fill",
    )
    val tint by animateColorAsState(
        if (picked) colors.selectedContent else colors.content, motion.defaultEffectsSpec(), label = "tint",
    )
    val start = if (index == 0) 50f else inner
    val end = if (index == count - 1) 50f else inner
    val shape = RoundedCornerShape(
        topStartPercent = start.toInt(), topEndPercent = end.toInt(),
        bottomEndPercent = end.toInt(), bottomStartPercent = start.toInt(),
    )
    Box(
        Modifier.weight(weight).fillMaxHeight()
            .clip(shape)
            .background(fill)
            .then(if (colors.border != null) Modifier.border(1.dp, colors.border, shape) else Modifier)
            .combinedClickable(
                interactionSource = interaction, indication = androidx.compose.material3.ripple(),
                enabled = enabled, role = Role.RadioButton,
                onClick = onClick, onLongClick = onLongClick,
            )
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides tint) {
            content()
        }
    }
}

/**
 * The season picker in the M3 Expressive style: Previous / This / Next as one connected group.
 * Tapping a season picks it (it grows and fills, the others shrink) and opens it; a long press keeps
 * its own action. The pick shows the full name, the others a short one, so all three fit a phone.
 */
@Composable
fun SeasonSwitcher(
    labels: List<String>,
    shortLabels: List<String>,
    modifier: Modifier = Modifier,
    initial: Int = 1,
    onOpen: (Int) -> Unit,
    onLongClick: (Int) -> Boolean = { false },
) {
    var picked by rememberSaveable { mutableIntStateOf(initial.coerceIn(labels.indices)) }
    ExpressiveButtonGroup(
        count = labels.size, selected = picked,
        onSelect = { picked = it; onOpen(it) },
        onLongClick = { onLongClick(it) },
        modifier = modifier,
    ) { i, isPicked ->
        Text(
            if (isPicked) labels[i] else shortLabels[i],
            color = androidx.compose.material3.LocalContentColor.current,
            textAlign = TextAlign.Center, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
        )
    }
}

/**
 * A chip's shape: Material's 8dp corners, or with M3 Expressive on, a selected chip that rounds
 * into a pill on the spring (AniSequel's state chips do the same).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun chipShape(selected: Boolean): androidx.compose.ui.graphics.Shape {
    if (!LocalExpressive.current) return androidx.compose.material3.FilterChipDefaults.shape
    val corner by animateFloatAsState(
        if (selected) 50f else 25f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "chip",
    )
    return RoundedCornerShape(percent = corner.toInt())
}

/**
 * A single-choice segmented row: Material's segmented buttons, or the expressive button group when
 * that setting is on. [label] draws one option.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AppSegmentedRow(
    count: Int,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    checkIcon: Boolean = false,
    label: @Composable (Int) -> Unit,
) {
    if (LocalExpressive.current) {
        ExpressiveButtonGroup(
            count, selected, onSelect, modifier, colors = ExpressiveGroupDefaults.segmented(),
        ) { i, _ -> label(i) }
        return
    }
    androidx.compose.material3.SingleChoiceSegmentedButtonRow(modifier) {
        repeat(count) { i ->
            SegmentedButton(
                selected = i == selected,
                onClick = { onSelect(i) },
                shape = androidx.compose.material3.SegmentedButtonDefaults.itemShape(i, count),
                icon = { if (checkIcon) androidx.compose.material3.SegmentedButtonDefaults.Icon(i == selected) },
                label = { label(i) },
            )
        }
    }
}

/**
 * A linear progress bar for work in progress: Material's line, or with M3 Expressive on, the wavy
 * indicator. [progress] null means indeterminate.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppLinearProgress(
    modifier: Modifier = Modifier,
    progress: (() -> Float)? = null,
    color: Color = Color.Unspecified,
    trackColor: Color = Color.Unspecified,
    strokeCap: StrokeCap = ProgressIndicatorDefaults.LinearStrokeCap,
) {
    if (LocalExpressive.current) {
        val c = color.takeOrElse { androidx.compose.material3.WavyProgressIndicatorDefaults.indicatorColor }
        val t = trackColor.takeOrElse { androidx.compose.material3.WavyProgressIndicatorDefaults.trackColor }
        // The wave needs room to swing, so the bar is at least 10dp tall here.
        val tall = Modifier.heightIn(min = 10.dp).then(modifier)
        if (progress != null) androidx.compose.material3.LinearWavyProgressIndicator(progress, tall, c, t)
        else androidx.compose.material3.LinearWavyProgressIndicator(tall, c, t)
        return
    }
    val c = color.takeOrElse { ProgressIndicatorDefaults.linearColor }
    val t = trackColor.takeOrElse { ProgressIndicatorDefaults.linearTrackColor }
    if (progress != null) androidx.compose.material3.LinearProgressIndicator(progress, modifier, c, t, strokeCap)
    else androidx.compose.material3.LinearProgressIndicator(modifier, c, t, strokeCap)
}

/**
 * Pull to refresh: Material's spinner, or with M3 Expressive on, the shape-morphing loading
 * indicator in its tonal container.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    val state = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
    val expressive = LocalExpressive.current
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = isRefreshing, onRefresh = onRefresh, modifier = modifier, state = state, enabled = enabled,
        indicator = {
            if (expressive) {
                androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.LoadingIndicator(
                    state, isRefreshing, Modifier.align(Alignment.TopCenter),
                )
            } else {
                androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                    state = state, isRefreshing = isRefreshing, modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        },
        content = content,
    )
}

/** A FAB: Material's, or with M3 Expressive on, the medium FAB with its larger rounded square. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = androidx.compose.material3.FloatingActionButtonDefaults.containerColor,
    contentColor: Color = androidx.compose.material3.contentColorFor(containerColor),
    content: @Composable () -> Unit,
) {
    if (LocalExpressive.current) {
        androidx.compose.material3.MediumFloatingActionButton(
            onClick, modifier, containerColor = containerColor, contentColor = contentColor, content = content,
        )
    } else {
        androidx.compose.material3.FloatingActionButton(
            onClick, modifier, containerColor = containerColor, contentColor = contentColor, content = content,
        )
    }
}

/**
 * An extended FAB; with M3 Expressive on, the medium size, which is taller with rounder corners
 * and larger text.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppExtendedFab(
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    text: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = androidx.compose.material3.FloatingActionButtonDefaults.containerColor,
    contentColor: Color = androidx.compose.material3.contentColorFor(containerColor),
) {
    if (LocalExpressive.current) {
        androidx.compose.material3.MediumExtendedFloatingActionButton(
            text = text, icon = icon, onClick = onClick, modifier = modifier,
            containerColor = containerColor, contentColor = contentColor,
        )
    } else {
        androidx.compose.material3.ExtendedFloatingActionButton(
            text = text, icon = icon, onClick = onClick, modifier = modifier,
            containerColor = containerColor, contentColor = contentColor,
        )
    }
}

/**
 * Text whose digits roll to their new value, one column each, as M3 Expressive counters do; off,
 * plain text. Characters that are not digits change in place.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RollingText(text: String, style: androidx.compose.ui.text.TextStyle, color: Color, modifier: Modifier = Modifier) {
    if (!LocalExpressive.current) {
        Text(text, color = color, style = style, modifier = modifier)
        return
    }
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>()
    Row(modifier) {
        // Columns are counted from the end, so a number that gains a digit keeps its units in place.
        text.forEachIndexed { i, ch ->
            androidx.compose.runtime.key(text.length - i) {
                androidx.compose.animation.AnimatedContent(
                    ch,
                    transitionSpec = {
                        val up = targetState.isDigit() && initialState.isDigit() && targetState > initialState
                        val enter = androidx.compose.animation.slideInVertically(spec) { if (up) it else -it } +
                            androidx.compose.animation.fadeIn()
                        val exit = androidx.compose.animation.slideOutVertically(spec) { if (up) -it else it } +
                            androidx.compose.animation.fadeOut()
                        enter togetherWith exit
                    },
                    label = "digit",
                ) { Text(it.toString(), color = color, style = style) }
            }
        }
    }
}

/** With M3 Expressive on, the element squashes a little while pressed and springs back. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Modifier.bouncyPress(interaction: androidx.compose.foundation.interaction.InteractionSource): Modifier {
    if (!LocalExpressive.current) return this
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (pressed) 0.94f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "press",
    )
    return this.graphicsLayer { scaleX = scale; scaleY = scale }
}

/**
 * M3 Expressive's emphasized type for headers: bold, a size up and slightly tighter. Poppins ships
 * no weight past bold, so the emphasis comes from size. Off, the style is unchanged.
 */
@Composable
fun emphasized(style: androidx.compose.ui.text.TextStyle): androidx.compose.ui.text.TextStyle =
    if (!LocalExpressive.current) style
    else style.copy(
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        fontSize = style.fontSize * 1.15f,
        letterSpacing = (-0.2).sp,
    )

/** A drop-down menu; with M3 Expressive on, in the rounder 16dp container of the expressive menus. */
@Composable
fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: androidx.compose.ui.unit.DpOffset = androidx.compose.ui.unit.DpOffset(0.dp, 0.dp),
    containerColor: Color = androidx.compose.material3.MenuDefaults.containerColor,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    androidx.compose.material3.DropdownMenu(
        expanded = expanded, onDismissRequest = onDismissRequest, modifier = modifier, offset = offset,
        shape = if (LocalExpressive.current) RoundedCornerShape(16.dp) else androidx.compose.material3.MenuDefaults.shape,
        containerColor = containerColor, content = content,
    )
}

/**
 * A slider; with M3 Expressive on, the expressive one: a 16dp rounded track and a tall, thin
 * handle with a gap either side.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    colors: androidx.compose.material3.SliderColors = androidx.compose.material3.SliderDefaults.colors(),
) {
    if (!LocalExpressive.current) {
        androidx.compose.material3.Slider(value, onValueChange, modifier, enabled, valueRange, steps, onValueChangeFinished, colors)
        return
    }
    val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val currentOnValueChange = androidx.compose.runtime.rememberUpdatedState(onValueChange)
    val currentOnValueChangeFinished = androidx.compose.runtime.rememberUpdatedState(onValueChangeFinished)
    val state = androidx.compose.runtime.remember(valueRange, steps) {
        androidx.compose.material3.SliderState(value.coerceIn(valueRange), steps, valueRange)
    }
    // Keep SliderState callbacks current and mirror state cleanly when not actively dragging.
    if (!state.isDragging && state.value != value.coerceIn(valueRange)) state.value = value.coerceIn(valueRange)
    androidx.compose.material3.Slider(
        state = state, modifier = modifier, enabled = enabled,
        onValueChange = { v: Float -> state.value = v; currentOnValueChange.value(v) },
        onValueChangeFinished = { currentOnValueChangeFinished.value?.invoke() },
        colors = colors, interactionSource = interaction,
        thumb = { _: androidx.compose.material3.SliderState ->
            androidx.compose.material3.SliderDefaults.Thumb(
                interactionSource = interaction, colors = colors, enabled = enabled,
                thumbSize = androidx.compose.ui.unit.DpSize(4.dp, 36.dp),
            )
        },
        track = { st: androidx.compose.material3.SliderState ->
            androidx.compose.material3.SliderDefaults.Track(
                sliderState = st, modifier = Modifier.height(16.dp), enabled = enabled, colors = colors,
            )
        },
    )
}

/**
 * The shape of row [index] of [count] in an M3 Expressive grouped list: [outer] corners at the
 * group's top and bottom, [inner] ones between rows. Null when grouping does not apply (Expressive
 * off, or no position known), so the caller keeps its own shape.
 */
@Composable
fun groupedRowShape(index: Int, count: Int, outer: Dp = 24.dp, inner: Dp = 6.dp): androidx.compose.ui.graphics.Shape? {
    if (!LocalExpressive.current || index !in 0 until count) return null
    val top = if (index == 0) outer else inner
    val bottom = if (index == count - 1) outer else inner
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/** The outer padding of a grouped row: the group's own margin at its ends, a 2dp gap between rows. */
fun groupedRowPadding(index: Int, count: Int, margin: Dp = 8.dp, gap: Dp = 1.dp) =
    androidx.compose.foundation.layout.PaddingValues(
        start = margin, end = margin,
        top = if (index == 0) margin else gap,
        bottom = if (index == count - 1) margin else gap,
    )
