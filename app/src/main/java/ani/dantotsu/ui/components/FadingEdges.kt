package ani.dantotsu.ui.components

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.recyclerview.widget.RecyclerView

/** `android:requiresFadingEdge` for Compose scroll containers: a side fades only while more can be scrolled to. */
fun Modifier.fadingEdges(state: ScrollableState, horizontal: Boolean = false, length: Dp = 12.dp): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        val px = length.toPx()
        val total = if (horizontal) size.width else size.height
        val strip = if (horizontal) Size(px, size.height) else Size(size.width, px)
        fun fade(from: Float, colors: List<Color>) = drawRect(
            brush = if (horizontal) Brush.horizontalGradient(colors, from, from + px)
            else Brush.verticalGradient(colors, from, from + px),
            topLeft = if (horizontal) Offset(from, 0f) else Offset(0f, from),
            size = strip,
            blendMode = BlendMode.DstIn,
        )
        if (state.canScrollBackward) fade(0f, listOf(Color.Transparent, Color.Black))
        if (state.canScrollForward) fade(total - px, listOf(Color.Black, Color.Transparent))
    }

/** The same for a RecyclerView built in code, where the XML attribute is not available. */
fun RecyclerView.fadeEdges(horizontal: Boolean = false) {
    if (horizontal) isHorizontalFadingEdgeEnabled = true else isVerticalFadingEdgeEnabled = true
    setFadingEdgeLength((12 * resources.displayMetrics.density).toInt())
}
