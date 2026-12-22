package ani.dantotsu.settings

import androidx.compose.ui.layout.layout
import android.content.res.ColorStateList
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.R
import ani.dantotsu.navBarHeight
import ani.dantotsu.statusBarHeight
import ani.dantotsu.ui.components.LocalSheetInset
import ani.dantotsu.ui.theme.PoppinsFamily
import com.google.android.material.slider.LabelFormatter
import com.google.android.material.slider.Slider

/*
 * The reader and interface settings screens keep their own layouts
 * (activity_reader_settings, activity_user_interface_settings) rather than the settings row list.
 */

private fun bold(size: Int = 14) = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = size.sp)

/** The scrolling page: round back button, 28sp title beside the screen's 96dp logo, then [content]. */
@Composable
fun BespokeSettingsPage(
    title: Int,
    info: Int?,
    logo: Int,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val top = with(density) { statusBarHeight.toDp() }
    val bottom = with(density) { navBarHeight.toDp() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().padding(top = top, bottom = bottom).verticalScroll(rememberScrollState())) {
            Box(
                Modifier.padding(start = 16.dp, top = 32.dp).size(64.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_round_arrow_back_ios_new_24), null, Modifier.size(24.dp))
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(32.dp)) {
                    Text(
                        androidx.compose.ui.res.stringResource(title), style = bold(28),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    info?.let { InfoLine(it, Modifier.padding(bottom = 8.dp), inset = 0) }
                }
                Icon(
                    painterResource(logo), null, tint = Color.Unspecified,
                    modifier = Modifier.padding(end = 20.dp).size(96.dp).padding(24.dp),
                )
            }
            CompositionLocalProvider(LocalSheetInset provides 32.dp) {
                Column(Modifier.fillMaxWidth().padding(bottom = 64.dp), content = content)
            }
        }
    }
}

@Composable
fun SectionTitle(text: String, top: Int = 8) {
    Text(
        text, style = ani.dantotsu.ui.components.emphasized(bold()), color = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = top.dp),
    )
}

/** The old layouts' negative top margin: draws [dp] higher and takes that much less room. */
fun Modifier.pullUp(dp: Int) = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val pull = dp.dp.roundToPx()
    layout(placeable.width, (placeable.height - pull).coerceAtLeast(0)) { placeable.place(0, -pull) }
}

/** The faded explanation under a row. */
@Composable
fun InfoLine(text: Int, modifier: Modifier = Modifier, inset: Int = 32) {
    Text(
        androidx.compose.ui.res.stringResource(text),
        style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
        color = MaterialTheme.colorScheme.onBackground,
        modifier = modifier.fillMaxWidth().padding(horizontal = inset.dp).alpha(0.58f),
    )
}

/** A heading with its icon, above a slider. */
@Composable
fun IconLabel(text: String, icon: Int) {
    Row(Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 16.dp).size(24.dp))
        Text(text, style = bold(), color = MaterialTheme.colorScheme.onBackground)
    }
}

/** `Xpandable`: a section that starts closed and opens from its 64dp header. */
@Composable
fun ExpandableSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp).height(64.dp).clickable { expanded = !expanded }.padding(horizontal = 32.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = bold(), color = MaterialTheme.colorScheme.secondary, modifier = Modifier.weight(1f))
            Icon(painterResource(R.drawable.ic_round_arrow_drop_down_24), null, tint = MaterialTheme.colorScheme.onBackground)
        }
        AnimatedVisibility(expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}

/** The settings screens' Material slider, accent coloured and with the floating value label. */
@Composable
fun SettingsSlider(
    value: Float, from: Float, to: Float, step: Float,
    modifier: Modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
    onStop: () -> Unit = {},
    onChange: (Float) -> Unit,
) {
    val secondary = ColorStateList.valueOf(MaterialTheme.colorScheme.secondary.toArgb())
    val latest by rememberUpdatedState(onChange)
    val latestStop by rememberUpdatedState(onStop)
    AndroidView(
        modifier = modifier,
        factory = { context ->
            Slider(android.view.ContextThemeWrapper(context, R.style.ThemeOverlay_Dantotsu_ReaderSlider)).apply {
                valueFrom = from
                valueTo = to
                stepSize = step
                labelBehavior = LabelFormatter.LABEL_FLOATING
                thumbTintList = secondary
                trackActiveTintList = secondary
                tickInactiveTintList = secondary
                this.value = value.coerceIn(from, to)
                addOnChangeListener { _, changed, fromUser -> if (fromUser) latest(changed) }
                addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
                    override fun onStartTrackingTouch(slider: Slider) {}
                    override fun onStopTrackingTouch(slider: Slider) = latestStop()
                })
            }
        },
    )
}
