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

import androidx.core.graphics.ColorUtils
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Parcelable
import android.view.animation.AnimationUtils
import android.view.animation.Interpolator
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.annotation.StyleRes
import androidx.core.content.ContextCompat
import androidx.core.os.BundleCompat
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import ani.dantotsu.getThemeColor
import kotlin.math.roundToInt
import kotlin.properties.Delegates

/**
 * The app's tab bar: a tab shows its icon, or its label once selected, and an indicator slides to the
 * selected one. Used for the floating navigation bar and the tab bars at the bottom of screens.
 */
class BottomNavBar(context: Context) : LinearLayout(context) {

    class Badge(val text: String)

    /** [badge] is read when the tab is first measured; later changes need the bar rebuilt. */
    class Tab(val icon: Drawable, val title: String, val id: Int) {
        var badge: Badge? = null
        internal lateinit var view: BottomNavTab
        internal var badgeBound = false
    }

    interface OnTabSelectListener {
        fun onTabSelected(lastIndex: Int, lastTab: Tab?, newIndex: Int, newTab: Tab)
        fun onTabReselected(index: Int, tab: Tab) {}
    }

    enum class IndicatorAppearance { SQUARE, ROUND }
    enum class IndicatorLocation { TOP, BOTTOM }

    private val tabs = mutableListOf<Tab>()
    private var listener: OnTabSelectListener? = null

    var selectedIndex = NONE
        private set
    val tabCount: Int get() = tabs.size

    var tabColor: Int by restyle(defaultTextColor())
    var tabColorSelected: Int by restyle(context.getThemeColor(android.R.attr.colorPrimary))
    var textAppearance: Int by restyle(NONE)
    var badgeBackgroundColor: Int = Color.rgb(255, 12, 16)

    var animationDuration = 400
    var animationInterpolator: Interpolator = FastOutSlowInInterpolator()
    var animationInterpolatorRes: Int
        get() = 0
        set(value) {
            animationInterpolator = AnimationUtils.loadInterpolator(context, value)
        }

    var indicatorColor: Int by redraw(context.getThemeColor(android.R.attr.colorPrimary))
    var indicatorMargin: Int by redraw(0)
    var indicatorAppearance: IndicatorAppearance by redraw(IndicatorAppearance.SQUARE)
    var indicatorLocation: IndicatorLocation by redraw(IndicatorLocation.TOP)
    private val indicatorHeight = 3.navDp.toFloat()
    private val expressiveUi = ani.dantotsu.ui.theme.Expressive.enabled

    /**
     * Whether M3 Expressive draws its pill behind the selected tab. Off, the bar keeps its classic
     * indicator even with Expressive on (the main floating bar does).
     */
    var pillIndicator = true
        set(value) {
            field = value
            invalidate()
        }
    private val expressive get() = expressiveUi && pillIndicator

    var isVerticalBar = false
        set(value) {
            field = value
            orientation = if (value) VERTICAL else HORIZONTAL
            tabs.forEach { it.view.layoutParams = tabParams() }
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val indicatorRect = RectF()
    private var indicatorStart = 0f
    private var lastSelectedIndex = NONE
    private var animator: ValueAnimator? = null

    fun setOnTabSelectListener(listener: OnTabSelectListener) {
        this.listener = listener
    }

    fun createTab(icon: Drawable, title: String, id: Int = NONE) = Tab(icon, title, id)

    fun createTab(@DrawableRes iconRes: Int, title: String, id: Int = NONE) =
        createTab(ContextCompat.getDrawable(context, iconRes)!!, title, id)

    fun createTab(@DrawableRes iconRes: Int, @StringRes titleRes: Int, id: Int = NONE) =
        createTab(iconRes, context.getString(titleRes), id)

    fun addTab(tab: Tab) {
        tab.view = BottomNavTab(context, tab.icon, tab.title).also { view ->
            view.style(tabColor, tabColorSelected, textAppearance)
            view.setOnClickListener { selectTabAt(tabs.indexOf(tab)) }
        }
        tab.badgeBound = false
        tabs.add(tab)
        addView(tab.view, tabParams())
    }

    fun addTabs(values: List<Tab>) = values.forEach(::addTab)

    fun removeTabAt(index: Int) {
        animator?.cancel()
        tabs.removeAt(index)
        removeViewAt(index)
        if (tabs.isEmpty()) selectedIndex = NONE
        invalidate()
    }

    fun selectTabAt(index: Int, animate: Boolean = true) {
        val tab = tabs[index]
        if (index == selectedIndex) {
            listener?.onTabReselected(index, tab)
            return
        }
        val lastIndex = selectedIndex
        val lastTab = tabs.getOrNull(lastIndex)
        // a tab added a moment ago has no size to slide over yet, so it is shown as it is
        val animateViews = animate && tab.view.isLaidOut
        lastTab?.view?.show(selected = false, animateViews, animationDuration, animationInterpolator)
        tab.view.show(selected = true, animateViews, animationDuration, animationInterpolator)
        selectedIndex = index
        moveIndicator(lastIndex, tab, animateViews)
        listener?.onTabSelected(lastIndex, lastTab, index, tab)
    }

    private fun moveIndicator(lastIndex: Int, tab: Tab, animate: Boolean) {
        animator?.cancel()
        if (!animate || lastIndex == NONE) {
            invalidate()
            return
        }
        lastSelectedIndex = lastIndex
        animator = ValueAnimator.ofFloat(indicatorStart, startOf(tab.view)).apply {
            duration = animationDuration.toLong()
            interpolator = animationInterpolator
            addUpdateListener {
                indicatorStart = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        tabs.filterNot { it.badgeBound }.forEach {
            it.badgeBound = true
            it.view.badge(it.badge?.text, badgeBackgroundColor)
        }
        val heightSpec = if (layoutParams.height == LayoutParams.WRAP_CONTENT) {
            MeasureSpec.makeMeasureSpec(64.navDp, MeasureSpec.EXACTLY)
        } else {
            heightMeasureSpec
        }
        if (isVerticalBar) {
            shareLength(MeasureSpec.getSize(heightSpec) - paddingTop - paddingBottom)
        } else {
            shareLength(MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight)
        }
        super.onMeasure(widthMeasureSpec, heightSpec)
    }

    // The tabs are equal, and the pixels that do not divide go where the library's Flexbox put them.
    private fun shareLength(total: Int) {
        val count = tabs.size
        val cut = (total * count - total) / count.toFloat()
        var error = 0f
        tabs.forEachIndexed { index, tab ->
            var exact = total - cut
            if (index == count - 1) {
                exact += error
                error = 0f
            }
            var size = exact.roundToInt()
            error += exact - size
            if (error > 1f) {
                size++
                error--
            } else if (error < -1f) {
                size--
                error++
            }
            val params = tab.view.layoutParams as LayoutParams
            if (isVerticalBar) params.height = size else params.width = size
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        // The expressive pill sits behind the selected tab, so it is drawn before the tabs.
        if (!expressive) super.dispatchDraw(canvas)
        val view = tabs.getOrNull(selectedIndex)?.view
        if (view != null) {
            val innerWidth = width - paddingLeft - paddingRight
            val innerHeight = height - paddingTop - paddingBottom
            val save = canvas.save()
            canvas.clipRect(paddingLeft, paddingTop, paddingLeft + innerWidth, paddingTop + innerHeight)
            canvas.translate(paddingLeft.toFloat(), paddingTop.toFloat())
            drawIndicator(canvas, view, innerWidth.toFloat(), innerHeight.toFloat())
            canvas.restoreToCount(save)
        }
        if (expressive) super.dispatchDraw(canvas)
    }

    private fun drawIndicator(canvas: Canvas, view: BottomNavTab, innerWidth: Float, innerHeight: Float) {
        val newLength = lengthOf(view)
        var length = newLength
        val running = animator?.takeIf { it.isRunning }
        val lastView = tabs.getOrNull(lastSelectedIndex)?.view
        if (running != null && lastView != null) {
            length = lengthOf(lastView) + (newLength - lengthOf(lastView)) * running.animatedFraction
        } else {
            indicatorStart = startOf(view)
        }
        if (expressive) {
            drawPill(canvas, length, innerWidth, innerHeight)
            return
        }
        paint.color = indicatorColor
        val round = indicatorAppearance == IndicatorAppearance.ROUND
        if (isVerticalBar) {
            verticalRect(length, innerWidth, round)
        } else {
            horizontalRect(length, innerHeight, round)
        }
        if (round) {
            canvas.drawRoundRect(indicatorRect, indicatorHeight, indicatorHeight, paint)
        } else {
            canvas.drawRect(indicatorRect, paint)
        }
    }

    // M3 Expressive: a tinted pill around the selected tab, like the navigation bar's active indicator.
    private fun drawPill(canvas: Canvas, length: Float, innerWidth: Float, innerHeight: Float) {
        paint.color = ColorUtils.setAlphaComponent(indicatorColor, PILL_ALPHA)
        val inset = 6.navDp.toFloat()
        if (isVerticalBar) {
            indicatorRect.set(inset, indicatorStart + inset, innerWidth - inset, indicatorStart + length - inset)
        } else {
            indicatorRect.set(indicatorStart + inset, inset, indicatorStart + length - inset, innerHeight - inset)
        }
        val radius = minOf(indicatorRect.width(), indicatorRect.height()) / 2f
        canvas.drawRoundRect(indicatorRect, radius, radius, paint)
    }

    // A round indicator reaches past the edge by its height, so only its inner corners show.
    private fun horizontalRect(length: Float, innerHeight: Float, round: Boolean) {
        val overhang = if (round) indicatorHeight else 0f
        val top = if (indicatorLocation == IndicatorLocation.TOP) -overhang else innerHeight - indicatorHeight
        indicatorRect.set(
            indicatorStart + indicatorMargin, top,
            indicatorStart + length - indicatorMargin, top + indicatorHeight + overhang,
        )
    }

    private fun verticalRect(length: Float, innerWidth: Float, round: Boolean) {
        val overhang = if (round) indicatorHeight else 0f
        val margin = if (round) 0 else indicatorMargin
        val left = if (indicatorLocation == IndicatorLocation.TOP) -overhang else innerWidth - indicatorHeight
        val top = indicatorStart + margin
        val bottom = if (round) indicatorStart + length else top + length - margin
        indicatorRect.set(left, top, left + indicatorHeight + overhang, bottom)
    }

    private fun startOf(view: BottomNavTab): Float =
        if (isVerticalBar) (view.top - paddingTop).toFloat() else (view.left - paddingLeft).toFloat()

    private fun lengthOf(view: BottomNavTab): Float =
        if (isVerticalBar) view.height.toFloat() else view.width.toFloat()

    private fun tabParams() =
        if (isVerticalBar) {
            LayoutParams(LayoutParams.MATCH_PARENT, 0)
        } else {
            LayoutParams(0, LayoutParams.MATCH_PARENT)
        }

    override fun onSaveInstanceState(): Parcelable = Bundle().apply {
        putParcelable(STATE_SUPER, super.onSaveInstanceState())
        putInt(STATE_SELECTED, selectedIndex)
    }

    override fun onRestoreInstanceState(state: Parcelable?) {
        if (state !is Bundle) {
            super.onRestoreInstanceState(state)
            return
        }
        super.onRestoreInstanceState(BundleCompat.getParcelable(state, STATE_SUPER, Parcelable::class.java))
        val index = state.getInt(STATE_SELECTED, NONE)
        if (index in tabs.indices) selectTabAt(index, false)
    }

    private fun defaultTextColor(): Int {
        val attributes = context.obtainStyledAttributes(intArrayOf(android.R.attr.textColorPrimary))
        return attributes.getColor(0, Color.BLACK).also { attributes.recycle() }
    }

    private fun restyle(initial: Int) = Delegates.observable(initial) { _, _, _ ->
        tabs.forEach { it.view.style(tabColor, tabColorSelected, textAppearance) }
    }

    private fun <T> redraw(initial: T) = Delegates.observable(initial) { _, _, _ -> invalidate() }

    private companion object {
        const val NONE = -1
        const val PILL_ALPHA = 0x3D
        const val STATE_SUPER = "super"
        const val STATE_SELECTED = "selected"
    }
}
