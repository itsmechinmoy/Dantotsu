package ani.dantotsu.settings.rows

import ani.dantotsu.ui.components.fadingEdges
import ani.dantotsu.ui.components.switchColors
import androidx.compose.runtime.saveable.rememberSaveable
import ani.dantotsu.ui.theme.padding
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import ani.dantotsu.ui.components.AppSwitch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.R
import ani.dantotsu.ui.theme.PoppinsFamily
import com.google.android.material.card.MaterialCardView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// Measurements below are the ones of the XML layouts they replace (item_setting_row, item_setting_header,
// item_setting_more, item_setting_screen_title) and of SettingsCards.
private val OuterCorner = 20.dp
private val InnerCorner = 4.dp
private val CardSide = 16.dp
private val CardGap = 2.dp
private const val DisabledAlpha = 0.38f

// Android TextViews pad the first and last line by the font's tallest glyphs; without it the two lines
// of a row sit closer together than they did in the XML layout
@Suppress("DEPRECATION")
private val XmlTextPadding = PlatformTextStyle(includeFontPadding = true)

internal val SemiBold14 = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)

/** One settings screen: the title block, then the section headers and cards. */
@Composable
fun SettingsScreenContent(
    @androidx.annotation.StringRes title: Int,
    @androidx.annotation.DrawableRes icon: Int,
    items: List<ScreenItem>,
    /** Changes whenever the screen refreshes, so every row reads its value again. */
    tick: Int,
    host: SettingsHost,
    listState: LazyListState,
    topInset: Dp,
    bottomInset: Dp,
    iconSlot: Boolean = true,
    highlightId: String? = null,
    onToggleSection: (Int) -> Unit,
    onBack: () -> Unit,
) {
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(top = topInset, bottom = bottomInset + 24.dp),
        modifier = Modifier
            .fillMaxSize()
            .fadingEdges(listState),
    ) {
        item(key = "screen-title") { ScreenTitle(title, icon, onBack) }
        settingsItems(items, host, tick, iconSlot, highlightId, onToggleSection)
    }
}

/** The section headers, cards and rows of [items]; shared by the group screens and the settings home. */
internal fun LazyListScope.settingsItems(
    items: List<ScreenItem>,
    host: SettingsHost,
    tick: Int,
    iconSlot: Boolean,
    highlightId: String?,
    onToggleSection: (Int) -> Unit,
) {
    itemsIndexed(items, key = { _, item -> item.key }) { index, item ->
        val prev = items.getOrNull(index - 1)
        val next = items.getOrNull(index + 1)
        val first = !isCardItem(prev)
        val last = !isCardItem(next)
        val top = if (isStandaloneCard(prev)) 8.dp else 0.dp
        when (item) {
            is ScreenItem.Header -> SectionHeader(item)
            is ScreenItem.More -> SectionCard(first, last, top) {
                MoreRow(item) { onToggleSection(item.section) }
            }
            is ScreenItem.RowItem -> SettingRow(
                row = item.row, host = host, tick = tick, iconSlot = iconSlot,
                first = first, last = last, topMargin = top,
                flash = item.row.id == highlightId,
            )
        }
    }
}

/** True when [item] is drawn inside a section card (it decides rounded corners). */
internal fun isCardItem(item: ScreenItem?) = item is ScreenItem.More ||
    item is ScreenItem.RowItem && (item.row.kind as? Kind.Custom)?.inSection != false

/** True when [item] is a custom row that is a card of its own (accounts). */
internal fun isStandaloneCard(item: ScreenItem?) =
    item is ScreenItem.RowItem && (item.row.kind as? Kind.Custom)?.inSection == false

@Composable
private fun ScreenTitle(title: Int, icon: Int, onBack: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .padding(start = 16.dp, top = 32.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(androidx.compose.ui.res.colorResource(R.color.nav_bg_inv))
                .clickable(role = Role.Button, onClick = onBack)
                .size(64.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_round_arrow_back_ios_new_24),
                contentDescription = stringResource(R.string.back),
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(24.dp),
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(title),
                color = MaterialTheme.colorScheme.onBackground,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 28.sp),
                modifier = Modifier
                    .weight(1f)
                    .padding(MaterialTheme.padding.extraLarge)
                    .semantics { heading() },
            )
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .padding(end = 20.dp)
                    .size(96.dp)
                    .padding(MaterialTheme.padding.large),
            )
        }
    }
}

@Composable
private fun SectionHeader(item: ScreenItem.Header) {
    Text(
        text = item.label?.toString() ?: stringResource(item.title),
        color = MaterialTheme.colorScheme.primary,
        style = ani.dantotsu.ui.components.emphasized(SemiBold14),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 32.dp, top = 24.dp, end = 32.dp, bottom = 8.dp)
            .semantics { heading() },
    )
}

/** The rounded card background for one row at its place in the section. */
@Composable
internal fun SectionCard(
    first: Boolean,
    last: Boolean,
    topMargin: Dp,
    modifier: Modifier = Modifier,
    flash: Boolean = false,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(
        topStart = if (first) OuterCorner else InnerCorner,
        topEnd = if (first) OuterCorner else InnerCorner,
        bottomStart = if (last) OuterCorner else InnerCorner,
        bottomEnd = if (last) OuterCorner else InnerCorner,
    )
    // Search result: dim the row and fade it back, once.
    val flashAlpha = remember { Animatable(1f) }
    LaunchedEffect(flash) {
        if (flash) {
            flashAlpha.snapTo(0.3f)
            flashAlpha.animateTo(1f, tween(600))
        }
    }
    Box(
        modifier
            .fillMaxWidth()
            .padding(start = CardSide, end = CardSide, top = if (first) topMargin else CardGap)
            .graphicsLayer { alpha = flashAlpha.value }
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) { content() }
}

@Composable
private fun MoreRow(item: ScreenItem.More, onToggle: () -> Unit) {
    val label = if (item.expanded) {
        stringResource(R.string.settings_fewer)
    } else {
        pluralStringResource(R.plurals.settings_more, item.count, item.count)
    }
    val state = stringResource(if (item.expanded) R.string.expanded else R.string.collapsed)
    val rotation by animateFloatAsState(if (item.expanded) 180f else 0f, tween(200), label = "more-chevron")
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                stateDescription = state
            }
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(R.drawable.ic_round_expand_more_24),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(end = 16.dp)
                .size(24.dp)
                .rotate(rotation),
        )
        Text(label, color = MaterialTheme.colorScheme.primary, style = SemiBold14, modifier = Modifier.weight(1f))
    }
}

/** Summary shown by [RowView.setValue]; null means "not set by an action". */
private class SummaryOverride(val text: CharSequence?)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SettingRow(
    row: Row,
    host: SettingsHost,
    tick: Int,
    iconSlot: Boolean,
    first: Boolean,
    last: Boolean,
    topMargin: Dp,
    flash: Boolean,
) {
    val kind = row.kind
    if (kind is Kind.Custom) {
        CustomRow(row, kind, host, tick, first, last, topMargin, flash)
        return
    }
    val context = host.activity
    // Local changes (a choice was picked, an action set its summary) redraw just this row.
    var version by rememberSaveable { mutableIntStateOf(0) }
    @Suppress("UNUSED_VARIABLE") val reread = version + tick
    var override by remember(tick, version) { mutableStateOf<SummaryOverride?>(null) }
    val enabled = row.enabled()
    val contentAlpha = if (enabled) 1f else DisabledAlpha

    val extraHolder = remember(row.id) { LinearLayout(context).apply { orientation = LinearLayout.VERTICAL } }
    val rowView = remember(row.id) {
        object : RowView {
            override fun setValue(text: CharSequence?) {
                override = SummaryOverride(text)
            }
            override val extra: ViewGroup get() = extraHolder
        }
    }

    // Switch rows toggle on a tap anywhere; the others click or only show a value.
    var checked by remember(tick) { mutableStateOf((kind as? Kind.Switch)?.get() ?: false) }
    val click: (() -> Unit)? = when (kind) {
        is Kind.Switch -> { { checked = !checked; kind.set(host, checked) } }
        is Kind.Choice -> {
            {
                val labels = kind.labels(context)
                val details = kind.details?.invoke(context)
                ChoiceSheet.single(
                    context, row.titleText(context),
                    labels.mapIndexed { i, label -> ChoiceOption(label, details?.getOrNull(i)) },
                    kind.get(),
                ) { which -> kind.set(host, which); version++ }
            }
        }
        is Kind.Action -> kind.onClick?.let { action -> { action(host, rowView) } }
        else -> null
    }
    val longClick = row.onLongClick?.let { action -> { action(host) } }

    val interaction = when {
        !enabled -> Modifier
        kind is Kind.Switch -> Modifier.toggleable(
            value = checked, role = Role.Switch, onValueChange = { click?.invoke() },
        )
        click != null || longClick != null ->
            Modifier.combinedClickable(onClick = { click?.invoke() }, onLongClick = longClick)
        else -> Modifier
    }

    SectionCard(first, last, topMargin, flash = flash) {
        Column(
            Modifier
                .fillMaxWidth()
                .then(interaction)
                .heightIn(min = 64.dp)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            // Slider and stepper values change while the row is being used.
            var sliderValue by remember(tick) {
                mutableFloatStateOf((kind as? Kind.Slider)?.let { RowSnap.snap(it.get(), it.from, it.to, it.step) } ?: 0f)
            }
            var stepValue by remember(tick) { mutableFloatStateOf((kind as? Kind.Stepper)?.get() ?: 0f) }

            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 36.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RowIcon(row, iconSlot, contentAlpha)
                RowTitle(row, kind, context, override, contentAlpha, Modifier.weight(1f))

                when (kind) {
                    is Kind.Stepper -> StepperControls(kind, host, enabled, stepValue) { stepValue = it }
                    is Kind.Slider -> ValueText(kind.format(context, sliderValue), contentAlpha)
                    else -> Unit
                }
                if (row.trailing != null) {
                    ViewSlot(
                        key = row.id + "#trailing", host = host, tick = tick, bind = row.trailing,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                RowAccessory(kind, checked, enabled, contentAlpha)
            }

            when (kind) {
                is Kind.Slider -> SliderControl(
                    kind, host, enabled, iconSlot, sliderValue, row.titleText(context).toString(),
                ) { sliderValue = it }
                is Kind.Segmented -> SegmentedControl(kind, host, enabled) { version++ }
                else -> Unit
            }

            // Action rows always have an extra slot: the action may fill it through RowView.extra.
            if (row.extra != null || kind is Kind.Action) {
                ViewSlot(
                    key = row.id + "#extra", host = host, tick = tick, bind = row.extra,
                    holder = extraHolder,
                    modifier = Modifier.padding(start = 40.dp, top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun RowIcon(row: Row, iconSlot: Boolean, contentAlpha: Float) {
    if (ani.dantotsu.ui.theme.LocalExpressive.current) {
        // M3 Expressive: the icon on a tonal rounded-square tile.
        if (row.icon != null) {
            Box(
                Modifier.padding(end = 14.dp).size(40.dp).alpha(contentAlpha)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(row.icon), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            }
        } else if (iconSlot) {
            Spacer(Modifier.width(40.dp + 14.dp))
        }
        return
    }
    if (row.icon != null) {
        Icon(
            painterResource(row.icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(end = 16.dp)
                .size(24.dp)
                .alpha(contentAlpha),
        )
    } else if (iconSlot) {
        Spacer(Modifier.width(24.dp + 16.dp))
    }
}

@Composable
private fun RowTitle(row: Row, kind: Kind, context: android.content.Context, override: SummaryOverride?, contentAlpha: Float, modifier: Modifier) {
    Column(modifier) {
        Text(
            row.titleText(context).toString(),
            color = MaterialTheme.colorScheme.onSurface,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, platformStyle = XmlTextPadding),
            modifier = Modifier.alpha(contentAlpha),
        )
        val summary = rowSummary(row, kind, context, override)
        if (!summary.isNullOrBlank()) {
            Text(
                summary.toString(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp, platformStyle = XmlTextPadding),
                modifier = Modifier
                    .padding(top = 2.dp)
                    .alpha(contentAlpha),
            )
        }
    }
}

private fun rowSummary(row: Row, kind: Kind, context: android.content.Context, override: SummaryOverride?): CharSequence? {
    if (override != null) return override.text
    // Sliders and steppers show their value on the right; the second line keeps the summary.
    val value = when (kind) {
        is Kind.Slider, is Kind.Stepper -> null
        else -> kind.value(context)
    }
    return value ?: row.summaryText?.invoke() ?: row.summary?.let(context::getString)
}

@Composable
private fun RowAccessory(kind: Kind, checked: Boolean, enabled: Boolean, contentAlpha: Float) {
    when (kind) {
        is Kind.Switch -> AppSwitch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = switchColors(),
            modifier = Modifier.padding(start = 16.dp),
        )
        is Kind.Action -> if (kind.opensScreen) {
            Icon(
                painterResource(R.drawable.ic_round_arrow_back_ios_new_24),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(start = 16.dp)
                    .size(24.dp)
                    .rotate(180f)
                    .alpha(contentAlpha),
            )
        }
        else -> Unit
    }
}

@Composable
private fun ValueText(text: String, alpha: Float) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurface,
        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .sizeIn(minWidth = 36.dp, maxWidth = 104.dp)
            .alpha(alpha),
    )
}

@Composable
private fun StepperControls(
    kind: Kind.Stepper,
    host: SettingsHost,
    enabled: Boolean,
    value: Float,
    onValue: (Float) -> Unit,
) {
    val context = host.activity
    val canMinus = enabled && value > kind.from
    val canPlus = enabled && value < kind.to
    fun step(by: Float) {
        val next = RowSnap.snap(kind.get() + by, kind.from, kind.to, kind.step)
        kind.set(host, next)
        onValue(kind.get())
    }
    StepButton(R.drawable.ic_minus, R.string.decrease, canMinus) { step(-kind.step) }
    ValueText(kind.format(context, value), if (enabled) 1f else DisabledAlpha)
    StepButton(R.drawable.ic_add, R.string.increase, canPlus) { step(kind.step) }
}

/** Click steps once; holding repeats, faster after the first second, until the finger lifts or the end is reached. */
@Composable
private fun StepButton(icon: Int, description: Int, enabled: Boolean, action: () -> Unit) {
    val latest by rememberUpdatedState(action)
    val scope = rememberCoroutineScope()
    val longPress = LocalViewConfiguration.current.longPressTimeoutMillis
    Box(
        Modifier
            .size(width = 44.dp, height = 48.dp)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        val repeat = scope.launch {
                            delay(longPress)
                            var count = 0
                            while (true) {
                                latest()
                                count++
                                delay(if (count < 8) 150L else 60L)
                            }
                        }
                        try {
                            tryAwaitRelease()
                        } finally {
                            repeat.cancel()
                        }
                    },
                    onTap = { latest() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = stringResource(description),
            tint = MaterialTheme.colorScheme.onBackground,
        )
    }
}

@Composable
private fun SliderControl(
    kind: Kind.Slider,
    host: SettingsHost,
    enabled: Boolean,
    iconSlot: Boolean,
    value: Float,
    description: String,
    onValue: (Float) -> Unit,
) {
    val steps = if (kind.step > 0f) ((kind.to - kind.from) / kind.step).roundToInt() - 1 else 0
    // Track the snapped value synchronously so a tap or quick release never sees a pre-recomposition value.
    val latestValue = remember { mutableFloatStateOf(value) }
    val currentKind by rememberUpdatedState(kind)
    val currentHost by rememberUpdatedState(host)
    val currentOnValue by rememberUpdatedState(onValue)
    if (latestValue.floatValue != value) latestValue.floatValue = value
    ani.dantotsu.ui.components.AppSlider(
        value = value,
        onValueChange = { raw ->
            val snapped = RowSnap.snap(raw, currentKind.from, currentKind.to, currentKind.step)
            latestValue.floatValue = snapped
            currentOnValue(snapped)
        },
        // A drag saves once, on release (some sliders restart the app).
        onValueChangeFinished = {
            val v = latestValue.floatValue
            if (v != currentKind.get()) currentKind.set(currentHost, v)
        },
        valueRange = kind.from..kind.to,
        steps = steps.coerceAtLeast(0),
        enabled = enabled,
        colors = SliderDefaults.colors(
            thumbColor = MaterialTheme.colorScheme.secondary,
            activeTrackColor = MaterialTheme.colorScheme.secondary,
            activeTickColor = MaterialTheme.colorScheme.secondary,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (iconSlot) 28.dp else 0.dp)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .semantics { contentDescription = description },
    )
}

@Composable
private fun SegmentedControl(kind: Kind.Segmented, host: SettingsHost, enabled: Boolean, onPicked: () -> Unit) {
    val context = host.activity
    var selected by remember { mutableIntStateOf(kind.get()) }
    if (ani.dantotsu.ui.theme.LocalExpressive.current) {
        ani.dantotsu.ui.components.ExpressiveButtonGroup(
            count = kind.options.size, selected = selected, enabled = enabled,
            colors = ani.dantotsu.ui.components.ExpressiveGroupDefaults.segmented(),
            onSelect = { i ->
                if (i != kind.get()) {
                    kind.set(host, i)
                    selected = i
                    onPicked()
                }
            },
            modifier = Modifier.fillMaxWidth().padding(start = 40.dp, top = 8.dp),
        ) { i, _ ->
            val option = kind.options[i]
            if (option.icon != null) {
                Icon(painterResource(option.icon), contentDescription = option.text(context), modifier = Modifier.size(18.dp))
            } else {
                Text(option.text(context), maxLines = 1)
            }
        }
        return
    }
    SingleChoiceSegmentedButtonRow(
        Modifier
            .fillMaxWidth()
            .padding(start = 40.dp, top = 8.dp)
            .alpha(if (enabled) 1f else DisabledAlpha),
    ) {
        kind.options.forEachIndexed { i, option ->
            val active = i == selected
            SegmentedButton(
                selected = active,
                onClick = {
                    if (i != kind.get()) {
                        kind.set(host, i)
                        selected = i
                        onPicked()
                    }
                },
                shape = SegmentedButtonDefaults.itemShape(i, kind.options.size),
                enabled = enabled,
                // An icon segment keeps its icon when selected (the fill marks the choice); a text segment gains a check.
                // The icon goes in the label slot: with no label the button lays nothing out.
                icon = { if (option.icon == null) SegmentedButtonDefaults.Icon(active) },
                label = {
                    if (option.icon != null) {
                        Icon(painterResource(option.icon), contentDescription = option.text(context), modifier = Modifier.size(18.dp))
                    } else {
                        Text(option.text(context), maxLines = 1)
                    }
                },
            )
        }
    }
}

/** A row drawn by its own layout (account cards, storage). The layout is inflated and bound as before. */
@Composable
private fun CustomRow(
    row: Row,
    kind: Kind.Custom,
    host: SettingsHost,
    tick: Int,
    first: Boolean,
    last: Boolean,
    topMargin: Dp,
    flash: Boolean,
) {
    val context = host.activity
    val composed = kind.content
    val view: @Composable () -> Unit = if (composed != null) { { composed(host, tick) } } else { {
        AndroidView(
            factory = { ctx -> LayoutInflater.from(ctx).inflate(kind.layout, FrameLayout(ctx), false) },
            update = { v ->
                @Suppress("UNUSED_EXPRESSION") tick
                kind.bind(host, v)
                (v as? MaterialCardView)?.let { card ->
                    card.setCardBackgroundColor(
                        com.google.android.material.color.MaterialColors.getColor(
                            card, com.google.android.material.R.attr.colorSurfaceVariant,
                        ),
                    )
                    card.radius = OuterCorner.value * card.resources.displayMetrics.density
                    card.strokeWidth = 0
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    } }
    if (kind.inSection) {
        SectionCard(first, last, topMargin, flash = flash) { view() }
    } else if (composed != null) {
        // the account logins are not a card: they keep only their own 32dp padding, as before
        view()
    } else {
        Box(Modifier.padding(start = CardSide, end = CardSide, top = 8.dp)) { view() }
    }
}

/** Hosts the View content some rows still build (extras, trailing buttons) inside Compose. */
@Composable
private fun ViewSlot(
    key: String,
    host: SettingsHost,
    tick: Int,
    bind: ((SettingsHost, ViewGroup) -> Unit)?,
    modifier: Modifier = Modifier,
    holder: LinearLayout? = null,
) {
    val context = host.activity
    val group = holder ?: remember(key) { LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL } }
    AndroidView(
        factory = { (group.parent as? ViewGroup)?.removeView(group); group },
        update = {
            @Suppress("UNUSED_EXPRESSION") tick
            if (bind != null) {
                it.removeAllViews()
                bind(host, it)
            }
        },
        modifier = modifier,
    )
}

/** Clamp to the range and to a whole step. */
internal object RowSnap {
    fun snap(value: Float, from: Float, to: Float, step: Float): Float {
        if (step <= 0f) return value.coerceIn(from, to)
        val steps = ((value - from) / step).roundToInt()
        return (from + steps * step).coerceIn(from, to)
    }
}
