package ani.dantotsu

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.MutableLiveData
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import nl.joery.animatedbottombar.AnimatedBottomBar
import uy.kohesive.injekt.api.get
import kotlin.collections.set
import kotlin.math.min
import androidx.core.view.isVisible

private var _bottomBarRef: java.lang.ref.WeakReference<AnimatedBottomBar>? = null

val bottomBarOrNull: AnimatedBottomBar?
    get() = _bottomBarRef?.get()

var bottomBar: AnimatedBottomBar
    get() = _bottomBarRef?.get() ?: throw IllegalStateException("bottomBar is not attached or has been destroyed")
    set(value) {
        _bottomBarRef = java.lang.ref.WeakReference(value)
    }

fun clearBottomBar() {
    _bottomBarRef = null
}

var selectedOption = 1

object Refresh {
    fun all() {
        for (i in activity) {
            activity[i.key]!!.postValue(true)
        }
    }

    val activity = mutableMapOf<Int, MutableLiveData<Boolean>>()
}

fun currContext(): Context? {
    return App.currentContext()
}

fun currActivity(): Activity? {
    return App.currentActivity()
}

var loadMedia: Int? = null

var loadIsMAL = false

fun initActivity(a: Activity) {
    val window = a.window
    WindowCompat.setDecorFitsSystemWindows(window, false)
    val darkMode = PrefManager.getVal<Int>(PrefName.DarkMode)
    val immersiveMode: Boolean = PrefManager.getVal(PrefName.ImmersiveMode)
    darkMode.apply {
        AppCompatDelegate.setDefaultNightMode(
            when (this) {
                2 -> AppCompatDelegate.MODE_NIGHT_YES
                1 -> AppCompatDelegate.MODE_NIGHT_NO
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
        )
    }
    if (immersiveMode) {
        if (navBarHeight == 0) {
            ViewCompat.getRootWindowInsets(window.decorView.findViewById(android.R.id.content))
                ?.apply {
                    navBarHeight = this.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) navBarHeight += 48.toPx
                }
        }
        WindowInsetsControllerCompat(
            window,
            window.decorView
        ).hide(WindowInsetsCompat.Type.statusBars())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && statusBarHeight == 0
            && a.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        ) {
            window.decorView.rootWindowInsets?.displayCutout?.apply {
                if (boundingRects.isNotEmpty()) {
                    statusBarHeight = min(boundingRects[0].width(), boundingRects[0].height())
                }
            }
        }
    } else
        if (statusBarHeight == 0) {
            val windowInsets =
                ViewCompat.getRootWindowInsets(window.decorView.findViewById(android.R.id.content))
            if (windowInsets != null) {
                statusBarHeight = windowInsets.getInsets(WindowInsetsCompat.Type.statusBars()).top
                navBarHeight =
                    windowInsets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) navBarHeight += 48.toPx
            }
        }
    if (a !is MainActivity) a.setNavigationTheme()
    applySystemFont(a)
}

fun Activity.hideSystemBars() {
    WindowInsetsControllerCompat(window, window.decorView).let { controller ->
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}

fun Activity.hideSystemBarsExtendView() {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    hideSystemBars()
}

fun Activity.showSystemBars() {
    WindowInsetsControllerCompat(window, window.decorView).let { controller ->
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        controller.show(WindowInsetsCompat.Type.systemBars())
    }
}

fun Activity.showSystemBarsRetractView() {
    WindowCompat.setDecorFitsSystemWindows(window, true)
    showSystemBars()
}

fun Activity.setNavigationTheme() {
    val tv = TypedValue()
    theme.resolveAttribute(android.R.attr.colorBackground, tv, true)

    val color = tv.data

    if (Build.VERSION.SDK_INT < 35) {
        @Suppress("DEPRECATION")
        window.navigationBarColor = color
    }
}

/**
 * Sets clipToPadding false and sets the combined height of navigation bars as bottom padding.
 *
 * When nesting multiple scrolling views, only call this method on the innermost scrolling view.
 */
fun ViewGroup.setBaseline(view: View, includeSystemNavBar: Boolean = true) {
    fun updateLayout() {
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        // In landscape, sidebars are vertical. We shouldn't use their height as bottom padding.
        val isVerticalSidebar = view.height > view.width && isLandscape
        val baselineHeight = if (view.isVisible && !isVerticalSidebar) view.measuredHeight else 0

        clipToPadding = false

        setPadding(
            paddingLeft,
            paddingTop,
            paddingRight,
            (if (includeSystemNavBar) navBarHeight else 0) + baselineHeight
        )
        (layoutParams as? ViewGroup.MarginLayoutParams)?.let {
            it.bottomMargin = 0
            layoutParams = it
        }
    }

    post { updateLayout() }
    view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> post { updateLayout() } }
    rootView.viewTreeObserver.addOnGlobalLayoutListener { post { updateLayout() } }
}

fun ViewGroup.setBaseline(navBar: AnimatedBottomBar) {
    setBaseline(navBar as View)
}

fun ViewGroup.setBaseline(navBar: AnimatedBottomBar, extraPaddingBottom: Int) {
    fun updateLayout() {
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val isVerticalSidebar = navBar.height > navBar.width && isLandscape
        val barHeight = if (navBar.isVisible && !isVerticalSidebar) navBar.measuredHeight else 0

        clipToPadding = false

        setPadding(
            paddingLeft,
            paddingTop,
            paddingRight,
            (if (isLandscape) navBarHeight else navBarHeight + barHeight) + extraPaddingBottom
        )
        (layoutParams as? ViewGroup.MarginLayoutParams)?.let {
            it.bottomMargin = 0
            layoutParams = it
        }
    }

    post { updateLayout() }
    navBar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> post { updateLayout() } }
    rootView.viewTreeObserver.addOnGlobalLayoutListener { post { updateLayout() } }
}

fun ViewGroup.setBaseline(navBar: AnimatedBottomBar, overlayView: View) {
    fun updateLayout() {
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val isVerticalSidebar = navBar.height > navBar.width && isLandscape
        val barHeight = if (navBar.isVisible && !isVerticalSidebar) navBar.measuredHeight else 0
        val overlayHeight = if (overlayView.isVisible) overlayView.measuredHeight else 0

        clipToPadding = false

        setPadding(
            paddingLeft,
            paddingTop,
            paddingRight,
            (if (isLandscape) navBarHeight else navBarHeight + barHeight) + overlayHeight
        )
        (layoutParams as? ViewGroup.MarginLayoutParams)?.let {
            it.bottomMargin = 0
            layoutParams = it
        }
    }

    post { updateLayout() }
    navBar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> post { updateLayout() } }
    overlayView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> post { updateLayout() } }
    val layoutListener = ViewTreeObserver.OnGlobalLayoutListener { post { updateLayout() } }
    rootView.viewTreeObserver.addOnGlobalLayoutListener(layoutListener)
    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {}
        override fun onViewDetachedFromWindow(v: View) {
            if (rootView.viewTreeObserver.isAlive) {
                rootView.viewTreeObserver.removeOnGlobalLayoutListener(layoutListener)
            }
            removeOnAttachStateChangeListener(this)
        }
    })
}

fun Activity.reloadActivity() {
    Refresh.all()
    finish()
    startActivity(Intent(this, this::class.java))
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        overrideActivityTransition(
            Activity.OVERRIDE_TRANSITION_OPEN,
            android.R.anim.fade_in,
            android.R.anim.fade_out
        )
    } else {
        @Suppress("DEPRECATION")
        overridePendingTransition(
            android.R.anim.fade_in,
            android.R.anim.fade_out
        )
    }
    initActivity(this)
}

fun Activity.restartApp() {
    val mainIntent = Intent.makeRestartActivityTask(
        packageManager.getLaunchIntentForPackage(this.packageName)!!.component
    )
    val component =
        ComponentName(this@restartApp.packageName, this@restartApp::class.qualifiedName!!)
    try {
        startActivity(Intent().setComponent(component))
    } catch (_: Exception) {
        startActivity(mainIntent)
    }
    finishAndRemoveTask()
    PrefManager.setCustomVal("reload", true)
}

fun startMainActivity(activity: Activity, bundle: Bundle? = null) {
    activity.finishAffinity()
    activity.startActivity(
        Intent(
            activity,
            MainActivity::class.java
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
            if (bundle != null) putExtras(bundle)
        }
    )
}
