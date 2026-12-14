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
import ani.dantotsu.ui.components.BottomNavTab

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
        }
        private val target = Rect()
        private var corners = FloatArray(CORNER_VALUES)
        private var drawnCorners = FloatArray(CORNER_VALUES)
        private val lastFocus = Rect()
        private var composed: FocusShape? = null
        private val shape = android.graphics.Outline()
        private val rootAt = IntArray(2)
        private val viewAt = IntArray(2)

        fun listen() {
            val observer = root.viewTreeObserver
            observer.addOnPreDrawListener(this)
            observer.addOnGlobalFocusChangeListener { _, focused ->
                // the system shades a plain view's whole rectangle, whatever its shape
                focused?.defaultFocusHighlightEnabled = false
                root.invalidate()
            }
            observer.addOnTouchModeChangeListener { root.invalidate() }
            observer.addOnWindowFocusChangeListener { focused ->
                if (!focused) root.post(::attachNewWindows)
                root.invalidate()
            }
        }

        override fun onPreDraw(): Boolean {
            locate(target)
            // the next pass finds the same bounds, so this settles instead of looping
            if (target != drawable.bounds || !corners.contentEquals(drawnCorners)) {
                drawable.bounds = target
                drawnCorners = corners
                drawable.cornerRadii = corners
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
            // a bordered text field thickens its own border, and a second one over it never lines up
            if (focused.onCheckIsTextEditor() && out.height() >= BORDERED_FIELD_DP * density) {
                out.setEmpty()
                return
            }
            val outset = (OUTSET_DP * density).toInt()
            corners = shapeCorners(focused, out, outset)
            out.inset(-outset, -outset)
            if (!out.intersect(0, 0, root.width, root.height)) out.setEmpty()
        }

        /** The corners to draw, after moving [at] onto the shape a composable draws, if it says. */
        private fun shapeCorners(view: View, at: Rect, outset: Int): FloatArray {
            // walking the composables is too much for every frame, so only when focus has moved
            if (at != lastFocus) {
                lastFocus.set(at)
                composed = composeFocusShape(view, at)
            }
            val shape = composed ?: return FloatArray(CORNER_VALUES) { cornerOf(view, at) + outset }
            at.set(shape.bounds)
            return FloatArray(CORNER_VALUES) { if (shape.radii[it] > 0f) shape.radii[it] + outset else 0f }
        }

        /**
         * A view that clips itself to rounded corners says so. For anything that names no shape,
         * the corners are picked by size, after the shapes the app draws.
         */
        private fun cornerOf(view: View, at: Rect): Float {
            view.outlineProvider?.getOutline(view, shape.apply { setEmpty() })
            if (shape.radius > 0f) return shape.radius
            val width = at.width()
            val height = at.height()
            val pill = height / 2f
            val small = height <= SMALL_DP * density && width <= height * SQUARISH && height <= width * SQUARISH
            val field = height <= FIELD_DP * density && width >= height * FIELD_RATIO
            return when {
                view is BottomNavTab || small || field -> pill
                height >= BANNER_DP * density && width >= root.width * BANNER_WIDTH -> BANNER_CORNER_DP * density
                else -> CORNER_DP * density
            }
        }
    }

    private const val STROKE_DP = 3
    private const val CORNER_VALUES = 8
    private const val CORNER_DP = 16
    private const val SMALL_DP = 72
    private const val SQUARISH = 1.25f
    private const val FIELD_DP = 56
    private const val BORDERED_FIELD_DP = 56
    private const val FIELD_RATIO = 6
    private const val BANNER_DP = 96
    private const val BANNER_WIDTH = 0.75f
    private const val BANNER_CORNER_DP = 28
    private const val OUTSET_DP = 2
    private const val FULL_WIDTH = 0.98f
    private const val FULL_HEIGHT = 0.98f
}
