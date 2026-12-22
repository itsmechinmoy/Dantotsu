package ani.dantotsu.ui.components

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.toPath

/**
 * One of Material's expressive shapes (a [RoundedPolygon] from [MaterialShapes]) as a View
 * background, filled with [color] and fitted to the view's bounds. Shapes are authored on a
 * square, so the drawable keeps them square and centred rather than stretching them.
 */
class PolygonDrawable(polygon: RoundedPolygon, color: Int) : Drawable() {
    private val source: Path = polygon.toPath()
    private val path = Path()
    private val matrix = Matrix()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        val side = minOf(bounds.width(), bounds.height()).toFloat()
        // MaterialShapes are normalised to a unit square.
        matrix.reset()
        matrix.setScale(side, side)
        matrix.postTranslate(bounds.exactCenterX() - side / 2f, bounds.exactCenterY() - side / 2f)
        source.transform(matrix, path)
    }

    override fun draw(canvas: Canvas) = canvas.drawPath(path, paint)
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** The shapes the app uses for its expressive touches. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
object AppShapes {
    /** Behind a toggled-on icon (favourite, subscribed). */
    val toggled: RoundedPolygon get() = MaterialShapes.Cookie9Sided

    /** Avatars and profile pictures. */
    val avatar: RoundedPolygon get() = MaterialShapes.Cookie12Sided
}

/** An avatar's clip: a circle, or with M3 Expressive on, Material's 12-sided cookie. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@androidx.compose.runtime.Composable
fun avatarShape(): androidx.compose.ui.graphics.Shape =
    if (ani.dantotsu.ui.theme.LocalExpressive.current) AppShapes.avatar.toShape()
    else androidx.compose.foundation.shape.CircleShape

/**
 * One button of a connected M3 Expressive group as a View background: [outer] corners on the
 * group's ends, [inner] ones where it meets its neighbours. [setOn] fills it with a highlight.
 */
class GroupSegmentDrawable(
    private val base: Int,
    outer: Float,
    inner: Float,
    first: Boolean = false,
    last: Boolean = false,
) : android.graphics.drawable.GradientDrawable() {
    init {
        val s = if (first) outer else inner
        val e = if (last) outer else inner
        val rtl = false
        // GradientDrawable radii run top-left, top-right, bottom-right, bottom-left.
        val l = if (rtl) e else s
        val r = if (rtl) s else e
        cornerRadii = floatArrayOf(l, l, r, r, r, r, l, l)
        setColor(base)
    }

    fun setOn(on: Boolean, highlight: Int) = setColor(if (on) highlight else base)
}
