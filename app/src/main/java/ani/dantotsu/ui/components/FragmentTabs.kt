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
import nl.joery.animatedbottombar.AnimatedBottomBar

/**
 * A bottom tab bar styled like the app's navigation bar (round indicator on top, selected tab shows
 * its label), created in code so no layout is needed.
 */
fun Context.createAppBottomBar(): AnimatedBottomBar = AnimatedBottomBar(this).apply {
    setBackgroundColor(getThemeColor(com.google.android.material.R.attr.colorSurface))
    setPadding(0, 0, 0, 0)
    indicatorAppearance = AnimatedBottomBar.IndicatorAppearance.ROUND
    indicatorLocation = AnimatedBottomBar.IndicatorLocation.TOP
    indicatorMargin = 28f.px
    selectedTabType = AnimatedBottomBar.TabType.TEXT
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
    create: (Int) -> Fragment,
) {
    AndroidView(
        factory = { ctx -> FragmentContainerView(ctx).apply { id = R.id.tabsFragmentContainer } },
        update = { view ->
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
