package ani.dantotsu.media

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import ani.dantotsu.R
import ani.dantotsu.getThemeColor
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.components.BottomNavBar
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.CollapsingToolbarLayout
import com.google.android.material.button.MaterialButton

/**
 * The details screen for TVs and tablets: the art as a backdrop with the title block and its
 * buttons over it, and the tabs across the top of the pages instead of a side bar. The phone tree
 * is built first and its views are moved here, so the ids and listeners the activity sets on
 * [MediaDetailsViews] keep working.
 */
internal class MediaDetailsBigLayout(
    private val context: Context,
    private val v: MediaDetailsViews,
    private val tv: Boolean
) {
    private val density = context.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).toInt()
    private val match = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
    private val background = context.getThemeColor(android.R.attr.colorBackground)
    private val onBackground = context.getThemeColor(com.google.android.material.R.attr.colorOnBackground)
    private val primary = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
    private val onPrimary = context.getThemeColor(com.google.android.material.R.attr.colorOnPrimary)
    private val safeStart = dp(if (tv) 48 else 32)

    /** Opens the Watch or Read page; the activity sets its text and click. */
    val watchButton = MaterialButton(context).apply {
        id = R.id.mediaBigWatch
        typeface = ResourcesCompat.getFont(context, R.font.poppins_bold)
        insetTop = 0
        insetBottom = 0
        isAllCaps = false
        textSize = 14f
        cornerRadius = dp(22)
        setPadding(dp(20), 0, dp(20), 0)
        backgroundTintList = ColorStateList.valueOf(primary)
        setTextColor(onPrimary)
        iconTint = ColorStateList.valueOf(onPrimary)
        setIconResource(R.drawable.ic_round_play_arrow_24)
    }

    /** Format, year, score and genres, under the title. */
    val facts = TextView(context).apply {
        typeface = ResourcesCompat.getFont(context, R.font.poppins_semi_bold)
        setTextColor(ColorUtils.setAlphaComponent(onBackground, 0xCC))
        textSize = 14f
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
    }

    fun build(): ViewGroup {
        arrangeHeader()
        arrangeTabs()
        return CoordinatorLayout(context).apply {
            layoutParams = ViewGroup.LayoutParams(match, match)
            addView(detach(v.mediaAppBar), CoordinatorLayout.LayoutParams(match, wrap))
            addView(
                detach(v.mediaViewPagerContainer),
                CoordinatorLayout.LayoutParams(match, match).apply { behavior = AppBarLayout.ScrollingViewBehavior() }
            )
            addView(
                detach(v.commentMessageContainer),
                CoordinatorLayout.LayoutParams(match, wrap).apply { gravity = Gravity.BOTTOM or Gravity.END }
            )
            addFloatingButtons(this)
            addView(detach(v.fragmentExtensionsContainer), CoordinatorLayout.LayoutParams(match, match))
        }
    }

    private fun addFloatingButtons(parent: CoordinatorLayout) {
        fun corner(gravity: Int, start: Int = 0) = CoordinatorLayout.LayoutParams(dp(32), dp(32)).apply {
            this.gravity = gravity
            topMargin = dp(if (tv) 27 else 16)
            marginStart = start
            marginEnd = safeStart
        }
        parent.addView(detach(v.mediaHome), corner(Gravity.START, safeStart))
        parent.addView(detach(v.incognito), corner(Gravity.START, safeStart + dp(40)))
        parent.addView(detach(v.mediaClose), corner(Gravity.END))
    }

    /** The collapsing header becomes a backdrop with the title block at its bottom start. */
    private fun arrangeHeader() {
        val screen = context.resources.displayMetrics
        val heroHeight = (screen.heightPixels * if (tv) 0.7f else 0.6f).toInt()
        val collapsing = v.mediaCollapsing
        collapsing.removeAllViews()
        listOf(v.mediaBanner, v.mediaBannerNoKen, v.mediaTrailerWebView).forEach {
            collapsing.addView(it, collapsingParams(heroHeight, CollapsingToolbarLayout.LayoutParams.COLLAPSE_MODE_PARALLAX))
        }
        // the art grows by the status bar's height later, so the fades fill the header rather than a set height
        collapsing.addView(scrim(horizontalScrim(), GradientDrawable.Orientation.LEFT_RIGHT), collapsingParams(match))
        collapsing.addView(scrim(verticalScrim(), GradientDrawable.Orientation.TOP_BOTTOM), collapsingParams(match))
        collapsing.addView(
            v.mediaTrailerControls,
            CollapsingToolbarLayout.LayoutParams(wrap, dp(36)).apply {
                gravity = Gravity.END or Gravity.BOTTOM
                marginEnd = safeStart
                bottomMargin = dp(24)
            }
        )
        collapsing.addView(
            v.compactPlayerContainer,
            collapsingParams(wrap, CollapsingToolbarLayout.LayoutParams.COLLAPSE_MODE_PIN).apply { width = match }
        )
        v.mediaCollapseContainer.removeAllViews()
        v.mediaCollapseContainer.orientation = LinearLayout.HORIZONTAL
        v.mediaCollapseContainer.gravity = Gravity.BOTTOM
        v.mediaCollapseContainer.addView(detach(v.mediaCover), LinearLayout.LayoutParams(wrap, wrap))
        v.mediaCollapseContainer.addView(titleBlock(), LinearLayout.LayoutParams(dp(if (tv) 480 else 560), wrap).apply {
            marginStart = dp(24)
        })
        collapsing.addView(v.mediaCollapseContainer, collapsingParams(wrap).apply {
            width = match
            gravity = Gravity.BOTTOM or Gravity.START
            marginStart = safeStart
            marginEnd = safeStart
            bottomMargin = dp(24)
        })
    }

    private fun collapsingParams(height: Int, mode: Int? = null) =
        CollapsingToolbarLayout.LayoutParams(match, height).apply { mode?.let { collapseMode = it } }

    private fun scrim(colors: IntArray, orientation: GradientDrawable.Orientation) = View(context).apply {
        isClickable = false
        isFocusable = false
        background = GradientDrawable(orientation, colors)
    }

    // Saikou Neo's backdrop fade: dark behind the text at the start, clear on the art at the end.
    private fun horizontalScrim() = intArrayOf(
        shade(0.88f), shade(0.7f), shade(0.42f), shade(0f), shade(0f)
    )

    // Light at the top for the corner buttons, solid at the bottom so the tabs sit on the page colour.
    private fun verticalScrim() = intArrayOf(shade(0.65f), shade(0f), shade(0f), shade(0.85f), shade(1f))

    private fun shade(alpha: Float) = ColorUtils.setAlphaComponent(background, (alpha * 255).toInt())

    private fun titleBlock() = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        v.mediaTitleCollapseContainer.removeAllViews()
        v.mediaTitleCollapseContainer.setPadding(0, 0, 0, 0)
        v.mediaTitleCollapse.apply {
            textSize = if (tv) 30f else 28f
            maxLines = 2
            // the hero's buttons take focus, so the title doesn't grab it first
            isFocusable = false
            isFocusableInTouchMode = false
        }
        v.mediaTitleCollapseContainer.addView(v.mediaStatus, LinearLayout.LayoutParams(wrap, wrap))
        v.mediaTitleCollapseContainer.addView(v.mediaTitleCollapse, LinearLayout.LayoutParams(match, wrap))
        addView(detach(v.mediaTitleCollapseContainer), LinearLayout.LayoutParams(match, wrap))
        addView(facts, LinearLayout.LayoutParams(match, wrap).apply { topMargin = dp(4) })
        v.mediaTotal.textSize = 14f
        addView(detach(v.mediaTotal), LinearLayout.LayoutParams(match, wrap).apply { topMargin = dp(2) })
        addView(buttonRow(), LinearLayout.LayoutParams(wrap, wrap).apply { topMargin = dp(16) })
    }

    private fun buttonRow() = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        clipChildren = false
        addView(watchButton, LinearLayout.LayoutParams(wrap, dp(44)))
        v.mediaAddToList.apply {
            cornerRadius = dp(22)
            setPadding(dp(20), 0, dp(20), 0)
            isAllCaps = false
        }
        addView(detach(v.mediaAddToList), LinearLayout.LayoutParams(wrap, dp(44)).apply { marginStart = dp(12) })
        listOf(v.mediaFav, v.mediaNotify, v.mediaMapping).forEach { icon ->
            roundIcon(icon)
            addView(detach(icon), LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginStart = dp(12) })
        }
    }

    // A round surface gives the focus outline the button's shape.
    private fun roundIcon(icon: ImageView) {
        icon.setPadding(dp(10), dp(10), dp(10), dp(10))
        icon.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(ColorUtils.setAlphaComponent(onBackground, 0x26))
        }
        icon.isFocusable = true
        icon.clipToOutline = true
    }

    /** The tabs go in a centred row under the header, pinned when the header scrolls away. */
    private fun arrangeTabs() {
        val bar = v.mediaBottomBar
        bar.isVerticalBar = false
        bar.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        bar.indicatorAppearance = BottomNavBar.IndicatorAppearance.ROUND
        bar.indicatorLocation = BottomNavBar.IndicatorLocation.BOTTOM
        val container = v.mediaBottomBarContainer
        container.removeAllViews()
        container.orientation = LinearLayout.HORIZONTAL
        // centred, so the row never runs under the Home and close buttons when the header has scrolled away
        container.gravity = Gravity.CENTER_HORIZONTAL
        container.setBackgroundColor(background)
        container.setPadding(safeStart, 0, safeStart, 0)
        container.addView(detach(bar), LinearLayout.LayoutParams(tabCount() * dp(140), dp(56)))
        val appBar = v.mediaAppBar
        while (appBar.childCount > 1) appBar.removeViewAt(1)
        appBar.addView(detach(container), AppBarLayout.LayoutParams(match, wrap))
    }

    // Same rule as the pager adapter: the Comments page exists only with comments on and rescue mode off.
    private fun tabCount(): Int {
        val comments = PrefManager.getVal<Int>(PrefName.CommentsEnabled) == 1 &&
            !PrefManager.getVal<Boolean>(PrefName.RescueMode)
        return if (comments) 3 else 2
    }

    private fun <T : View> detach(view: T): T {
        (view.parent as? ViewGroup)?.removeView(view)
        return view
    }
}
