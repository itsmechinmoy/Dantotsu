package ani.dantotsu.ui.tv

import android.graphics.Rect
import android.view.View
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.layout.ModifierInfo
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

/** Where a composable draws its shape, in the window, and the radius of each corner. */
internal class FocusShape(val bounds: Rect, val radii: FloatArray)

/**
 * The shape the focused composable clips or paints itself with. A button's touch area is often
 * larger than what it draws, so the bounds come from the shape too. Null when it draws none.
 */
internal fun composeFocusShape(view: View, focused: Rect): FocusShape? {
    val root = view as? RootForTest ?: return null
    val node = focusedNode(root.semanticsOwner.unmergedRootSemanticsNode) ?: return null
    val density = view.resources.displayMetrics.density
    shapeOf(node.layoutInfo, focused, OWN_SLACK_DP * density)?.let { return it }
    // a card or row may wrap the thing that takes focus without being any bigger
    return generateSequence(node.layoutInfo.parentInfo) { it.parentInfo }
        .take(PARENTS)
        .firstNotNullOfOrNull { shapeOf(it, focused, PARENT_SLACK_DP * density) }
}

private fun focusedNode(node: SemanticsNode): SemanticsNode? =
    if (node.config.getOrNull(SemanticsProperties.Focused) == true) {
        node
    } else {
        node.children.firstNotNullOfOrNull(::focusedNode)
    }

private fun shapeOf(info: LayoutInfo, focused: Rect, slack: Float): FocusShape? =
    info.getModifierInfo().firstNotNullOfOrNull { outlineOf(info, it, focused, slack) }

private fun outlineOf(info: LayoutInfo, modifier: ModifierInfo, focused: Rect, slack: Float): FocusShape? {
    val shape = (modifier.modifier as? InspectableValue)?.inspectableElements
        ?.firstOrNull { it.name == "shape" }?.value as? Shape
    if (shape == null || shape === RectangleShape || !modifier.coordinates.isAttached) return null
    val drawn = modifier.coordinates.boundsInWindow()
    val bounds = Rect(drawn.left.roundToInt(), drawn.top.roundToInt(), drawn.right.roundToInt(), drawn.bottom.roundToInt())
    val apart = maxOf(
        abs(bounds.left - focused.left), abs(bounds.top - focused.top),
        abs(bounds.right - focused.right), abs(bounds.bottom - focused.bottom),
    )
    if (apart > slack) return null
    val outline = shape.createOutline(Size(drawn.width, drawn.height), info.layoutDirection, info.density)
    val round = (outline as? Outline.Rounded)?.roundRect ?: return null
    return FocusShape(
        bounds,
        floatArrayOf(
            round.topLeftCornerRadius.x, round.topLeftCornerRadius.y,
            round.topRightCornerRadius.x, round.topRightCornerRadius.y,
            round.bottomRightCornerRadius.x, round.bottomRightCornerRadius.y,
            round.bottomLeftCornerRadius.x, round.bottomLeftCornerRadius.y,
        ),
    )
}

private const val OWN_SLACK_DP = 16
private const val PARENT_SLACK_DP = 4
private const val PARENTS = 3
