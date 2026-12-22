package ani.dantotsu.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TabIndicatorScope
import androidx.compose.material3.TabRowDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.toPath
import ani.dantotsu.ui.theme.LocalExpressive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A solid shape that slowly morphs between two of Material's expressive shapes and turns, the
 * M3 Expressive way to give an empty or waiting screen some life. No blur, no glass.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MorphingShape(color: Color, modifier: Modifier = Modifier) {
    val morph = remember { Morph(MaterialShapes.Cookie9Sided, MaterialShapes.Pill) }
    val path = remember { android.graphics.Path() }
    val transition = rememberInfiniteTransition(label = "morph")
    val progress by transition.animateFloat(
        0f, 1f, infiniteRepeatable(tween(2600), RepeatMode.Reverse), label = "progress",
    )
    val turn by transition.animateFloat(
        0f, 360f, infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "turn",
    )
    Canvas(modifier) {
        path.rewind()
        morph.toPath(progress, path)
        val side = minOf(size.width, size.height)
        val matrix = android.graphics.Matrix().apply { setScale(side, side) }
        path.transform(matrix)
        translate((size.width - side) / 2f, (size.height - side) / 2f) {
            rotate(turn, androidx.compose.ui.geometry.Offset(side / 2f, side / 2f)) {
                drawPath(path.asComposePath(), color)
            }
        }
    }
}

/**
 * The icon of an empty state. With M3 Expressive on it sits on a morphing tinted shape; off, it is
 * the plain icon at [size].
 */
@Composable
fun EmptyStateIcon(icon: Int, tint: Color, modifier: Modifier = Modifier, size: Dp = 32.dp, alpha: Float = 1f) {
    if (!LocalExpressive.current) {
        Icon(painterResource(icon), null, tint = tint, modifier = modifier.size(size).graphicsLayer { this.alpha = alpha })
        return
    }
    Box(modifier.size(size * 2.75f), contentAlignment = Alignment.Center) {
        MorphingShape(tint.copy(alpha = 0.16f), Modifier.matchParentSize())
        Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(size * 1.1f))
    }
}

/**
 * With M3 Expressive on, the element springs up into place the first time it shows, the rows of a
 * list one after another ([order]). Shown once: coming back to it does not replay.
 */
@Composable
fun Modifier.springEntrance(order: Int = 0): Modifier {
    if (!LocalExpressive.current) return this
    var done by rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val alpha = remember { Animatable(if (done) 1f else 0f) }
    val shift = remember { Animatable(if (done) 0f else 1f) }
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    LaunchedEffect(Unit) {
        if (done) return@LaunchedEffect
        try {
            delay(order.coerceAtMost(10) * 35L)
            launch { alpha.animateTo(1f, fade) }
            shift.animateTo(0f, spec)
        } finally {
            alpha.snapTo(1f)
            shift.snapTo(0f)
            done = true
        }
    }
    return this.graphicsLayer {
        this.alpha = alpha.value
        translationY = shift.value * 28.dp.toPx()
    }
}

/**
 * A tab row's indicator. Classic: Material's line under the label. M3 Expressive: a tinted pill
 * behind the selected tab, as on the media page tabs.
 */
@Composable
fun TabIndicatorScope.AppTabIndicator(selected: Int) {
    if (!LocalExpressive.current) {
        TabRowDefaults.PrimaryIndicator(Modifier.tabIndicatorOffset(selected, matchContentSize = true), width = Dp.Unspecified)
        return
    }
    Box(
        Modifier.tabIndicatorOffset(selected, matchContentSize = false)
            .fillMaxHeight()
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
    )
}
