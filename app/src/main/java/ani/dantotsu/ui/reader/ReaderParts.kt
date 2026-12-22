package ani.dantotsu.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import ani.dantotsu.ui.components.HandleIconButton
import ani.dantotsu.ui.components.HandleSlider
import ani.dantotsu.ui.components.HandleText
import ani.dantotsu.ui.components.IconHandle
import ani.dantotsu.ui.components.SliderHandle
import ani.dantotsu.ui.components.TextHandle
import ani.dantotsu.ui.components.ViewHandle
import ani.dantotsu.ui.components.handleLayer
import ani.dantotsu.ui.components.shown
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import ani.dantotsu.ui.theme.PoppinsFamily

/**
 * Layout margins, negative ones included, as the old layouts used them: a negative margin lets the
 * element spill over its neighbours by that much.
 */
fun Modifier.margins(top: Dp = 0.dp, bottom: Dp = 0.dp, start: Dp = 0.dp, end: Dp = 0.dp): Modifier =
    layout { measurable, constraints ->
        val t = top.roundToPx()
        val b = bottom.roundToPx()
        val s = start.roundToPx()
        val e = end.roundToPx()
        val placeable = measurable.measure(constraints.offset(-(s + e), -(t + b)))
        val width = (placeable.width + s + e).coerceIn(constraints.minWidth, constraints.maxWidth)
        val height = (placeable.height + t + b).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, height) { placeable.place(s, t) }
    }

/** `linear_gradient_black`: #80000000 fading to clear, dark at the [top] or at the bottom. */
@Composable
fun ReaderGradient(top: Boolean, modifier: Modifier = Modifier) {
    val dark = Color(0x80000000)
    val colors = if (top) listOf(dark, Color.Transparent) else listOf(Color.Transparent, dark)
    Box(modifier.background(Brush.verticalGradient(colors)))
}

/**
 * A previous/next chapter button: a 48dp `ExoMediaButton` drawn at 1.5x, in a clear 16dp card that
 * clips its press highlight to a rounded square.
 */
@Composable
fun ReaderChapterButton(h: IconHandle, modifier: Modifier = Modifier) {
    HandleIconButton(h, modifier.clip(RoundedCornerShape(16.dp)).graphicsLayer { scaleX = 1.5f; scaleY = 1.5f })
}

/** The chapter name beside a chapter button, centred in its own 8dp-margined column. */
@Composable
fun ReaderChapterLabel(h: TextHandle, end: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxHeight().padding(8.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        HandleText(
            h,
            TextStyle(
                fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                color = Color.White, textAlign = if (end) TextAlign.End else TextAlign.Start,
            ),
            Modifier.fillMaxWidth(),
            maxLines = 1,
        )
    }
}

/** The page panel above the bottom bar: the page text over the page slider, on `rounded_top_nav`. */
@Composable
fun ReaderSliderPanel(
    pageNumber: TextHandle,
    slider: SliderHandle,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {
        HandleSlider(slider, Modifier.fillMaxWidth().padding(horizontal = 8.dp))
    },
) {
    Column(
        modifier
            .fillMaxWidth()
            // M3 Expressive: the panel's corners round out to a floating toolbar's.
            .background(Color(0xA8000000), RoundedCornerShape(if (ani.dantotsu.ui.theme.LocalExpressive.current) 28.dp else 16.dp))
            .padding(top = 6.dp, bottom = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HandleText(
            pageNumber,
            TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White),
        )
        content()
    }
}

/** The auto-scroll card: faster, play/pause and slower, in the theme colour on a 24dp surface card. */
@Composable
fun ReaderAutoScrollBar(
    bar: ViewHandle,
    speedUp: IconHandle,
    playPause: IconHandle,
    speedDown: IconHandle,
    modifier: Modifier = Modifier,
) {
    if (!bar.shown) return
    Surface(
        modifier = modifier.wrapContentSize().handleLayer(bar),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary),
        shadowElevation = 6.dp,
    ) {
        Column(Modifier.padding(8.dp)) {
            val tint = MaterialTheme.colorScheme.primary
            // a padding-free ripple background with fitCenter: the icons fill the 40dp buttons
            HandleIconButton(speedUp, size = 40.dp, iconSize = 40.dp, tint = tint)
            HandleIconButton(playPause, size = 40.dp, iconSize = 40.dp, tint = tint, modifier = Modifier.padding(vertical = 8.dp))
            HandleIconButton(speedDown, size = 40.dp, iconSize = 40.dp, tint = tint)
        }
    }
}
