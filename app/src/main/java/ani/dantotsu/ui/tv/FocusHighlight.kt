package ani.dantotsu.ui.tv

import android.app.Activity
import android.app.Application
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import android.view.inspector.WindowInspector
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import ani.dantotsu.R
import ani.dantotsu.getThemeColor

/**
 * Outlines whatever has D-pad focus, in every window: screens, sheets, dialogs and menus. It works
 * for views and Compose alike, and draws nothing while the screen is being touched.
 */
object FocusHighlight : Application.ActivityLifecycleCallbacks {

    fun install(app: Application) = app.registerActivityLifecycleCallbacks(this)

    private val dialogs = object : FragmentManager.FragmentLifecycleCallbacks() {
        override fun onFragmentStarted(fm: FragmentManager, f: Fragment) {
            (f as? DialogFragment)?.dialog?.window?.decorView?.let(::attach)
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        (activity as? FragmentActivity)?.supportFragmentManager
            ?.registerFragmentLifecycleCallbacks(dialogs, true)
    }

    // not onActivityCreated: touching the decor view that early breaks requestWindowFeature
    override fun onActivityResumed(activity: Activity) = attach(activity.window.decorView)

    override fun onActivityStarted(activity: Activity) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}

    private fun attach(root: View) {
        if (root.getTag(R.id.focus_highlight) != null) return
        val outline = Outline(root)
        root.setTag(R.id.focus_highlight, outline)
        root.overlay.add(outline.drawable)
        outline.listen()
    }

    /** Plain dialogs and popups are windows of their own, which only show up as focus leaving this one. */
    private fun attachNewWindows() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WindowInspector.getGlobalWindowViews().forEach(::attach)
        }
    }

    private class Outline(private val root: View) : ViewTreeObserver.OnPreDrawListener {
        private val density = root.resources.displayMetrics.density
        val drawable = GradientDrawable().apply {
            val color = runCatching { root.context.getThemeColor(androidx.appcompat.R.attr.colorPrimary) }
                .getOrDefault(Color.WHITE)
            setColor(Color.TRANSPARENT)
            setStroke((STROKE_DP * density).toInt(), color)
            cornerRadius = CORNER_DP * density
        }
        private val target = Rect()
        private val rootAt = IntArray(2)
        private val viewAt = IntArray(2)

        fun listen() {
            val observer = root.viewTreeObserver
            observer.addOnPreDrawListener(this)
            observer.addOnGlobalFocusChangeListener { _, _ -> root.invalidate() }
            observer.addOnTouchModeChangeListener { root.invalidate() }
            observer.addOnWindowFocusChangeListener { focused ->
                if (!focused) root.post(::attachNewWindows)
                root.invalidate()
            }
        }

        override fun onPreDraw(): Boolean {
            locate(target)
            // the next pass finds the same bounds, so this settles instead of looping
            if (target != drawable.bounds) {
                drawable.bounds = target
                root.invalidate()
            }
            return true
        }

        private fun locate(out: Rect) {
            out.setEmpty()
            if (root.isInTouchMode || !root.hasWindowFocus()) return
            val focused = root.findFocus() ?: return
            // a Compose view reports the focused composable here, not itself
            focused.getFocusedRect(out)
            focused.getLocationInWindow(viewAt)
            root.getLocationInWindow(rootAt)
            out.offset(viewAt[0] - rootAt[0] - focused.scrollX, viewAt[1] - rootAt[1] - focused.scrollY)
            // a whole screen holding focus is not something to outline
            if (out.width() >= root.width * FULL_WIDTH && out.height() >= root.height * FULL_HEIGHT) {
                out.setEmpty()
                return
            }
            val outset = (OUTSET_DP * density).toInt()
            out.inset(-outset, -outset)
            if (!out.intersect(0, 0, root.width, root.height)) out.setEmpty()
        }
    }

    private const val STROKE_DP = 3
    private const val CORNER_DP = 8
    private const val OUTSET_DP = 2
    private const val FULL_WIDTH = 0.95f
    private const val FULL_HEIGHT = 0.85f
}
