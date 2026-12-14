/*
 * The behaviour and drawing follow AnimatedBottomBar, https://github.com/Droppers/AnimatedBottomBar
 *
 * MIT License
 *
 * Copyright (c) 2020 Joery Droppers
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package ani.dantotsu.ui.components

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.Animation
import android.view.animation.Interpolator
import android.view.animation.Transformation
import android.view.animation.TranslateAnimation
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.appcompat.widget.AppCompatImageView
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.widget.ImageViewCompat
import androidx.core.widget.TextViewCompat
import kotlin.math.max
import kotlin.math.roundToInt

private const val WRAP = FrameLayout.LayoutParams.WRAP_CONTENT
private const val MATCH = FrameLayout.LayoutParams.MATCH_PARENT

/** Dp to pixels, rounded: the sizes of the bar were always rounded rather than cut off. */
internal val Int.navDp: Int get() = (this * Resources.getSystem().displayMetrics.density).roundToInt()

/** One tab of [BottomNavBar]: the icon and the label swap places by sliding. */
internal class BottomNavTab(context: Context, icon: Drawable, title: String) : FrameLayout(context) {

    private val label = AppCompatTextView(context).apply {
        text = title
        ellipsize = TextUtils.TruncateAt.END
        isSingleLine = true
        typeface = Typeface.DEFAULT
        setTextSize(TypedValue.COMPLEX_UNIT_PX, sp(14).toFloat())
    }
    private val image = AppCompatImageView(context).apply {
        setImageDrawable(icon.constantState?.newDrawable() ?: icon)
        scaleType = ImageView.ScaleType.FIT_CENTER
    }
    private val labelBadge = BottomNavBadge(context, growsLayout = true).apply { setPadding(4.navDp, 0, 0, 0) }
    private val iconBadge = BottomNavBadge(context, growsLayout = false).apply {
        translationX = (-8).navDp.toFloat()
        translationY = (-8).navDp.toFloat()
    }
    private val labelLayout = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        addView(label, LinearLayout.LayoutParams(WRAP, WRAP))
        addView(labelBadge, LinearLayout.LayoutParams(WRAP, WRAP))
        visibility = View.INVISIBLE
    }
    private val iconLayout = LinearLayout(context).apply {
        setPadding(0, 8.navDp, 0, 8.navDp)
        clipToPadding = false
        addView(image, LinearLayout.LayoutParams(24.navDp, 24.navDp).apply { gravity = Gravity.CENTER })
        addView(iconBadge, LinearLayout.LayoutParams(WRAP, WRAP))
    }
    init {
        clipChildren = false
        clipToPadding = false
        contentDescription = title
        addView(iconLayout, LayoutParams(WRAP, WRAP, Gravity.CENTER))
        addView(labelLayout, LayoutParams(MATCH, WRAP, Gravity.CENTER))
    }

    fun style(iconColor: Int, labelColor: Int, textAppearance: Int) {
        ImageViewCompat.setImageTintList(image, ColorStateList.valueOf(iconColor))
        // the colour goes on after the text style, which would otherwise bring in the theme's text colour
        if (textAppearance != -1) TextViewCompat.setTextAppearance(label, textAppearance)
        label.setTextColor(labelColor)
    }

    fun badge(text: String?, color: Int) {
        labelBadge.show(text, color)
        iconBadge.show(text, color)
    }

    fun show(selected: Boolean, animate: Boolean, duration: Int, interpolator: Interpolator) {
        // the label comes up from below, the icon leaves through the top
        slide(labelLayout, selected, height.toFloat(), animate, duration, interpolator)
        slide(iconLayout, !selected, -height.toFloat(), animate, duration, interpolator)
    }

    private fun slide(view: View, show: Boolean, outside: Float, animate: Boolean, duration: Int, interpolator: Interpolator) {
        if (!animate) {
            // a slide still running would otherwise hide the view again when it ends
            view.clearAnimation()
            view.visibility = if (show) View.VISIBLE else View.INVISIBLE
            return
        }
        val from = currentTranslation(view) ?: if (show) outside else 0f
        val animation = TranslateAnimation(0f, 0f, from, if (show) 0f else outside)
        animation.duration = duration.toLong()
        animation.interpolator = interpolator
        animation.setAnimationListener(object : Animation.AnimationListener {
            override fun onAnimationStart(animation: Animation?) {
                if (show) view.visibility = View.VISIBLE
            }

            override fun onAnimationEnd(animation: Animation?) {
                if (!show) view.visibility = View.INVISIBLE
            }

            override fun onAnimationRepeat(animation: Animation?) = Unit
        })
        view.startAnimation(animation)
    }

    /** Where a slide that is still running has got to, so the next one carries on from there. */
    private fun currentTranslation(view: View): Float? {
        val running = view.animation?.takeIf { it.hasStarted() } ?: return null
        val transformation = Transformation()
        running.getTransformation(view.drawingTime, transformation)
        val values = FloatArray(9).also { transformation.matrix.getValues(it) }
        return values[android.graphics.Matrix.MTRANS_Y]
    }

    private fun sp(value: Int) = (value * resources.displayMetrics.scaledDensity).roundToInt()
}

/** The count bubble on a tab. The one beside the label [growsLayout] as it appears. */
internal class BottomNavBadge(context: Context, private val growsLayout: Boolean) : View(context) {

    private val background = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        color = Color.WHITE
        textSize = (9 * resources.displayMetrics.scaledDensity).roundToInt().toFloat()
    }
    private val textBounds = Rect()
    private val bounds = RectF()
    private var text: String? = null

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 150
        addUpdateListener {
            if (!growsLayout) {
                scaleX = it.animatedValue as Float
                scaleY = it.animatedValue as Float
            }
            requestLayout()
            postInvalidate()
        }
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationStart(animation: Animator) {
                visibility = VISIBLE
            }

            override fun onAnimationEnd(animation: Animator) {
                if (text == null) visibility = GONE
                scaleX = 1f
                scaleY = 1f
            }
        })
    }

    init {
        visibility = GONE
    }

    fun show(value: String?, color: Int) {
        if (value == null) {
            if (text != null) {
                text = null
                animator.reverse()
            }
            return
        }
        val appearing = text == null
        text = value
        background.color = color
        textPaint.getTextBounds(value, 0, value.length, textBounds)
        if (appearing) animator.start()
        invalidate()
    }

    private val fraction: Float
        get() = when {
            !growsLayout -> 1f
            animator.isRunning -> animator.animatedValue as Float
            else -> if (text != null) 1f else 0f
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val textWidth = text?.let { textPaint.measureText(it) } ?: 0f
        val fullWidth = max(textWidth.toInt() + 6.navDp, 16.navDp) + paddingLeft + paddingRight
        val fullHeight = 16.navDp + paddingTop + paddingBottom
        setMeasuredDimension((fullWidth * fraction).toInt(), (fullHeight * fraction).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val value = text ?: return
        val radius = 8.navDp.toFloat()
        bounds.set(
            paddingLeft.toFloat(), paddingTop.toFloat(),
            (measuredWidth - paddingRight).toFloat(), (measuredHeight - paddingBottom).toFloat(),
        )
        canvas.drawRoundRect(bounds, radius, radius, background)
        val middleX = (measuredWidth + paddingLeft) / 2f
        val middleY = (measuredHeight + paddingTop) / 2f
        val save = canvas.save()
        canvas.scale(fraction, fraction, middleX, middleY)
        val x = middleX - textBounds.width() / 2 - textBounds.left
        val y = middleY + textBounds.height() / 2 - textBounds.bottom
        canvas.drawText(value, x, y, textPaint)
        canvas.restoreToCount(save)
    }
}
