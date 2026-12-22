package ani.dantotsu.ui.components

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.os.SystemClock
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import com.google.android.material.color.MaterialColors
import android.view.View
import androidx.compose.animation.graphics.ExperimentalAnimationGraphicsApi
import androidx.compose.animation.graphics.res.animatedVectorResource
import androidx.compose.animation.graphics.res.rememberAnimatedVectorPainter
import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.runtime.key
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.ui.theme.PoppinsFamily

/** Whether the handle takes up space; `View.GONE` drops it from the layout like before. */
val ViewHandle.shown: Boolean get() = visibility != View.GONE

/** Applies the handle's alpha, translation, scale and rotation, and tracks its focus. */
fun Modifier.handleLayer(h: ViewHandle): Modifier = this
    .graphicsLayer {
        alpha = if (h.visibility == View.INVISIBLE) 0f else h.alpha
        translationX = h.translationX
        translationY = h.translationY
        scaleX = h.scaleX
        scaleY = h.scaleY
        rotationZ = h.rotation
    }
    .onSizeChanged {
        h.width = it.width
        h.height = it.height
    }
    .focusRequester(h.focusRequester)
    .onFocusChanged { h.hasFocusState = it.hasFocus }

/**
 * Presses look as they did on the old views: the theme's `colorControlHighlight`, the colour of
 * `selectableItemBackground` ripples, instead of Compose's content colour (black over the video).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewHighlightRipple(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val highlight = remember(context) {
        Color(MaterialColors.getColor(context, android.R.attr.colorControlHighlight, 0x33FFFFFF))
    }
    CompositionLocalProvider(LocalRippleConfiguration provides rippleOf(highlight), content = content)
}

/** A ripple of [color] at the colour's own alpha, as a view's `rippleColor` draws it. */
@OptIn(ExperimentalMaterial3Api::class)
fun rippleOf(color: Color): RippleConfiguration {
    val a = color.alpha
    return RippleConfiguration(color.copy(alpha = 1f), RippleAlpha(a, a, a, a))
}

/** Click and long click from the handle, with an unbounded ripple like `selectableItemBackgroundBorderless`. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.handleClicks(h: ViewHandle, rippleRadius: Dp = Dp.Unspecified, bounded: Boolean = false): Modifier =
    this.then(
        if (h.onClick == null && h.onLongClick == null) Modifier
        else Modifier.combinedClickable(
            interactionSource = null,
            indication = ripple(bounded = bounded, radius = rippleRadius),
            enabled = h.isEnabled && h.isClickable,
            onLongClick = h.onLongClick?.let { longClick -> { longClick().let { } } },
            onClick = { h.onClick?.invoke() },
        )
    )

/**
 * An `ImageButton`: [size] square, its icon at its own size ([iconSize] null, `scaleType=center`)
 * or fitted to [iconSize]. [tint] null draws the drawable's own colours.
 */
@Composable
fun HandleIconButton(
    h: IconHandle,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    width: Dp = size,
    iconSize: Dp? = null,
    tint: Color? = Color.White,
    rippleRadius: Dp = Dp.Unspecified,
    buttonBackground: Boolean = false,
) {
    if (!h.shown) return
    if (buttonBackground) {
        ImageButtonBox(h, modifier.size(width, size)) {
            HandleIcon(h, if (iconSize != null) Modifier.size(iconSize) else Modifier, tint)
        }
        return
    }
    Box(
        modifier
            .size(width, size)
            .handleLayer(h)
            .handleClicks(h, rippleRadius),
        contentAlignment = Alignment.Center,
    ) {
        HandleIcon(h, if (iconSize != null) Modifier.size(iconSize) else Modifier, tint)
    }
}

/**
 * An `ImageButton` on its default background (`abc_btn_default_mtrl_shape`) tinted clear: the whole
 * button takes the touch, and a press lights a 2dp-rounded box inset 4dp at the sides and 6dp at
 * the top and bottom.
 */
@Composable
private fun ImageButtonBox(h: IconHandle, modifier: Modifier, icon: @Composable () -> Unit) {
    ImageButtonFrame(
        modifier.handleLayer(h),
        enabled = h.isEnabled && h.isClickable,
        onClick = if (h.onClick == null && h.onLongClick == null) null else fun() { h.onClick?.invoke() },
        onLongClick = h.onLongClick?.let { longClick -> { longClick().let { } } },
        content = icon,
    )
}

/**
 * The frame of a default `ImageButton`: the whole frame takes the touch, and a press lights the
 * theme's highlight in a 2dp-rounded box inset 4dp at the sides and 6dp at the top and bottom.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ImageButtonFrame(
    modifier: Modifier,
    enabled: Boolean = true,
    onClick: (() -> Unit)?,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) = ViewHighlightRipple {
    val interaction = remember { MutableInteractionSource() }
    val clicks = if (onClick == null) Modifier else Modifier.combinedClickable(
        interactionSource = interaction,
        indication = null,
        enabled = enabled,
        onLongClick = onLongClick,
        onClick = onClick,
    )
    Box(modifier.then(clicks), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .matchParentSize()
                .padding(horizontal = 4.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(2.dp))
                .indication(interaction, ripple()),
        )
        content()
    }
}

/** The handle's icon: a plain drawable, or an `animated-vector` that plays on [IconHandle.startIconAnimation]. */
@Composable
fun HandleIcon(h: IconHandle, modifier: Modifier = Modifier, tint: Color? = Color.White) {
    val description = h.contentDescription?.toString()
    val painter = if (h.animated) animatedIconPainter(h) else painterResource(h.icon)
    if (tint != null) {
        Icon(painter, description, modifier, tint = tint)
    } else {
        Image(painter, description, modifier)
    }
}

/**
 * The animated icon at its first frame, playing to its last on each start. A start that finished
 * while the icon was off screen draws the last frame straight away, as the drawable would.
 */
@OptIn(ExperimentalAnimationGraphicsApi::class)
@Composable
private fun animatedIconPainter(h: IconHandle): Painter {
    val image = AnimatedImageVector.animatedVectorResource(h.icon)
    h.animationDurationMs = image.totalDuration.toLong()
    return key(h.icon, h.animationRun) {
        val started = h.animationStartedAt
        val finished = started > 0L && SystemClock.uptimeMillis() - started >= image.totalDuration
        var atEnd by remember { mutableStateOf(finished) }
        LaunchedEffect(Unit) { if (started > 0L) atEnd = true }
        rememberAnimatedVectorPainter(image, atEnd)
    }
}

/** A `TextView` showing [TextHandle.text]. */
@Composable
fun HandleText(
    h: TextHandle,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Ellipsis,
) {
    if (!h.shown) return
    Text(
        h.text.toString(),
        style = style,
        maxLines = maxLines,
        overflow = overflow,
        modifier = modifier.handleLayer(h).handleClicks(h, bounded = true),
    )
}

/**
 * The reader's Material slider: a 16dp round thumb, a 2dp track, no ticks, and a floating label
 * (the `fontTooltip` style) while it is dragged.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HandleSlider(
    h: SliderHandle,
    modifier: Modifier = Modifier,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = colorResource(R.color.grey_60),
    thumbColor: Color = activeColor,
    trackHeight: Dp = 2.dp,
    thumbRadius: Dp = 8.dp,
    showLabel: Boolean = true,
) {
    if (!h.shown) return
    // M3 Expressive: a 12dp rounded track split around a tall, thin handle.
    val expressive = ani.dantotsu.ui.theme.LocalExpressive.current
    val from = h.valueFrom
    val to = if (h.valueTo > h.valueFrom) h.valueTo else h.valueFrom + 1f
    val steps = if (h.stepSize > 0f) (((to - from) / h.stepSize).toInt() - 1).coerceAtLeast(0) else 0
    val interaction = remember { MutableInteractionSource() }
    val state = remember(from, to, steps) { SliderState(h.value.coerceIn(from, to), steps, from..to) }
    // the activity moves the value while nobody drags it
    if (!state.isDragging && !h.dragging && state.value != h.value.coerceIn(from, to)) {
        state.value = h.value.coerceIn(from, to)
    }
    Slider(
        state = state,
        modifier = modifier
            .handleLayer(h)
            .then(h.contentDescription?.let { d -> Modifier.semantics { contentDescription = d.toString() } } ?: Modifier),
        enabled = h.isEnabled,
        onValueChange = { v: Float ->
            state.value = v
            h.startTouch()
            h.setValue(v, fromUser = true)
        },
        onValueChangeFinished = { h.stopTouch() },
        interactionSource = interaction,
        thumb = { _: SliderState -> SliderThumb(h, expressive, thumbColor, thumbRadius, showLabel) },
        track = { state: SliderState ->
            SliderDefaults.Track(
                sliderState = state,
                modifier = Modifier.height(if (expressive) 12.dp else trackHeight),
                enabled = h.isEnabled,
                colors = SliderDefaults.colors(
                    activeTrackColor = activeColor,
                    inactiveTrackColor = inactiveColor,
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent,
                ),
                drawStopIndicator = null,
                drawTick = { _, _ -> },
                thumbTrackGapSize = if (expressive) 6.dp else 0.dp,
                trackInsideCornerSize = if (expressive) 2.dp else 0.dp,
            )
        },
    )
}

/** The slider handle: a dot, or a tall bar in M3 Expressive, with the value bubble while dragging. */
@Composable
private fun SliderThumb(h: SliderHandle, expressive: Boolean, thumbColor: Color, thumbRadius: Dp, showLabel: Boolean) {
    Box(Modifier.size(thumbRadius * 2), contentAlignment = Alignment.Center) {
        if (expressive) Box(Modifier.size(4.dp, 28.dp).clip(RoundedCornerShape(50)).background(thumbColor))
        else Box(Modifier.size(thumbRadius * 2).clip(CircleShape).background(thumbColor))
        if (showLabel && h.dragging) {
            val label = h.formatter?.invoke(h.value) ?: formatSliderValue(h.value)
            Text(
                label,
                color = MaterialTheme.colorScheme.inverseOnSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .wrapContentSize(unbounded = true)
                    .offset(y = -(thumbRadius * 2 + 12.dp))
                    .background(MaterialTheme.colorScheme.inverseSurface, RoundedCornerShape(4.dp))
                    .padding(8.dp),
            )
        }
    }
}

private fun formatSliderValue(value: Float): String =
    if (value == value.toInt().toFloat()) value.toInt().toString() else "%.2f".format(value)

/**
 * The chapter/episode `SpinnerNoSwipe`: the picked item in white `poppins_bold` with the bookmark
 * icon at the end (`spinner_icon_manga`), opening a 16dp-rounded drop-down on the theme surface, 56dp rows the width
 * of the spinner. [item] draws a drop-down row; the default is the app's `dropdownItemView`.
 */
@Composable
fun HandleSpinner(
    h: SpinnerHandle,
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
    icon: Int = R.drawable.ic_round_collections_bookmark_24,
    textColor: Color = Color.White,
    item: @Composable (position: Int, text: String, selected: Boolean) -> Unit = { _, text, _ ->
        // dropdownItemView's ?android:textColorSecondary, which Material 3 maps to colorOnSurfaceVariant
        DropdownRowText(text, MaterialTheme.colorScheme.onSurfaceVariant)
    },
) {
    if (!h.shown) return
    @Suppress("UNUSED_VARIABLE")
    val version = h.dataVersion
    var widthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .onSizeChanged { widthPx = it.width }
            .handleLayer(h)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = h.isEnabled,
                onClick = { h.performClickToOpen() },
            ),
    ) {
        val label = h.selectedItem?.toString().orEmpty()
        // item_dropdown as the selected view: 56dp tall with 16dp padding, laid from the spinner's top
        Text(
            label,
            color = textColor,
            style = TextStyle(
                fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            ),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = Modifier.align(Alignment.TopStart).padding(top = 16.dp, end = 48.dp),
        )
        // the background's control_background_40dp: a 20dp colorPrimary ripple over the end 48dp. Only a
        // tap on the icon lights it, so opening the list from the title does not look like the icon was pressed
        CompositionLocalProvider(LocalRippleConfiguration provides rippleOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))) {
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .width(48.dp)
                    .height(height)
                    .combinedClickable(
                        interactionSource = interaction,
                        indication = ripple(bounded = false, radius = 20.dp),
                        enabled = h.isEnabled,
                        onClick = { h.performClickToOpen() },
                    ),
            )
        }
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .width(48.dp)
                .height(height),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Icon(
                painterResource(icon), null, tint = textColor,
                modifier = Modifier.padding(end = 12.dp).size(24.dp),
            )
        }
        val scroll = rememberScrollState()
        LaunchedEffect(h.expanded) {
            if (h.expanded) scroll.scrollTo(with(density) { (56.dp * h.selectedItemPosition.coerceAtLeast(0)).roundToPx() })
        }
        DropdownMenu(
            expanded = h.expanded,
            onDismissRequest = { h.expanded = false },
            scrollState = scroll,
            shape = RoundedCornerShape(16.dp),
            // the theme's surface, like the other sheets (the XML drop-down used the fixed nav_bg)
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            offset = DpOffset(0.dp, 0.dp),
            modifier = Modifier.width(with(density) { widthPx.toDp() }),
        ) {
            for (position in 0 until h.count) {
                val text = h.getItemAtPosition(position)?.toString().orEmpty()
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .combinedClickable(
                            interactionSource = null,
                            indication = ripple(),
                            onClick = { h.pick(position) },
                        ),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    item(position, text, position == h.selectedItemPosition)
                }
            }
        }
    }
}

/** The text of a `dropdownItemView` row: `poppins_bold`, one marquee line, 16dp padding. */
@Composable
fun DropdownRowText(text: String, color: Color, modifier: Modifier = Modifier, bold: Boolean = true) {
    Text(
        text,
        color = color,
        style = TextStyle(
            fontFamily = PoppinsFamily,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            fontSize = 14.sp,
        ),
        maxLines = 1,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp).basicMarquee(),
    )
}
