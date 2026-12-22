package ani.dantotsu.ui.components

import android.content.Context
import android.view.animation.AnimationUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.FragmentManager
import ani.dantotsu.R
import ani.dantotsu.getThemeColor
import ani.dantotsu.px

/**
 * A bottom tab bar styled like the app's navigation bar (round indicator on top, selected tab shows
 * its label), created in code so no layout is needed.
 */
fun Context.createAppBottomBar(): BottomNavBar = BottomNavBar(this).apply {
    setBackgroundColor(getThemeColor(com.google.android.material.R.attr.colorSurface))
    setPadding(0, 0, 0, 0)
    indicatorAppearance = BottomNavBar.IndicatorAppearance.ROUND
    indicatorLocation = BottomNavBar.IndicatorLocation.TOP
    indicatorMargin = 28f.px
    animationInterpolatorRes = R.anim.over_shoot
    textAppearance = R.style.NavBarText
    tabColorSelected = getThemeColor(androidx.appcompat.R.attr.colorPrimary)
    tabColor = getThemeColor(com.google.android.material.R.attr.colorOutline)
    indicatorColor = getThemeColor(androidx.appcompat.R.attr.colorPrimary)
}

/** Hosts one fragment per tab inside a FragmentContainerView, showing only the selected one. */
@Composable
fun FragmentTabsHost(
    fragmentManager: FragmentManager,
    tabCount: Int,
    selected: Int,
    modifier: Modifier = Modifier,
    onShown: (Int, Fragment) -> Unit = { _, _ -> },
    visible: Boolean = true,
    create: (Int) -> Fragment,
) {
    AndroidView(
        // Compose drops the children's nested scroll unless the hosted view has it enabled, which
        // left collapsing headers (profile) stuck in place.
        factory = { ctx -> FragmentContainerView(ctx).apply { id = R.id.tabsFragmentContainer; isNestedScrollingEnabled = true } },
        update = { view ->
            view.visibility = if (visible) android.view.View.VISIBLE else android.view.View.GONE
            view.post {
                val tx = fragmentManager.beginTransaction().setReorderingAllowed(true)
                var shown: Fragment? = null
                for (i in 0 until tabCount) {
                    var fragment = fragmentManager.findFragmentByTag("tab$i")
                    if (fragment == null) {
                        fragment = create(i)
                        tx.add(view.id, fragment, "tab$i")
                    }
                    if (i == selected) { tx.show(fragment); shown = fragment } else tx.hide(fragment)
                }
                tx.commitNowAllowingStateLoss()
                shown?.let { onShown(selected, it) }
            }
        },
        modifier = modifier,
    )
}

/**
 * The floating pill navigation bar used by the main and offline shells, with tabs taken from a
 * menu resource (icons and titles only).
 */
fun Context.createFloatingBottomBar(menuRes: Int, widthDp: Int): BottomNavBar {
    val bar = BottomNavBar(this).apply {
        layoutParams = android.widget.FrameLayout.LayoutParams(widthDp.toFloat().px, 56f.px).apply {
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            topMargin = 16f.px
            bottomMargin = 32f.px
        }
        setBackgroundResource(R.drawable.bottom_nav)
        elevation = 8f.px.toFloat()
        // The Home, Anime and Manga bar keeps its classic indicator; the pill is for in-page tabs.
        pillIndicator = false
        setPadding(6f.px, 6f.px, 6f.px, 6f.px)
        animationDuration = 300
        animationInterpolatorRes = R.anim.over_shoot
        badgeBackgroundColor = android.graphics.Color.parseColor("#F44336")
        indicatorColor = getThemeColor(com.google.android.material.R.attr.colorTertiary)
        indicatorLocation = BottomNavBar.IndicatorLocation.BOTTOM
        indicatorMargin = 28f.px
        tabColor = getThemeColor(com.google.android.material.R.attr.colorOutline)
        tabColorSelected = getThemeColor(androidx.appcompat.R.attr.colorPrimary)
        textAppearance = R.style.NavBarText
    }
    val menu = android.widget.PopupMenu(this, android.view.View(this)).menu
    android.view.MenuInflater(this).inflate(menuRes, menu)
    for (i in 0 until menu.size()) {
        val item = menu.getItem(i)
        bar.addTab(bar.createTab(item.icon!!, item.title.toString(), item.itemId))
    }
    return bar
}
