package ani.dantotsu.ui.components

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.AdapterView
import android.widget.SpinnerAdapter
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester

/**
 * Handles for controls drawn in Compose that keep the calls the reader and player activities made
 * on their old Android views: `visibility`, `alpha` and `translationY` (so `ObjectAnimator` keeps
 * animating them by name), click listeners, `performClick()`, `setImageResource()` and `text`.
 * The composables read this state; the activities keep driving it.
 */
@Stable
open class ViewHandle(visible: Boolean = true) {
    var visibility by mutableIntStateOf(if (visible) View.VISIBLE else View.GONE)
    var alpha by mutableFloatStateOf(1f)
    var translationX by mutableFloatStateOf(0f)
    var translationY by mutableFloatStateOf(0f)
    var scaleX by mutableFloatStateOf(1f)
    var scaleY by mutableFloatStateOf(1f)
    var rotation by mutableFloatStateOf(0f)
    var isEnabled by mutableStateOf(true)
    var isClickable by mutableStateOf(true)

    var isVisible: Boolean
        get() = visibility == View.VISIBLE
        set(value) {
            visibility = if (value) View.VISIBLE else View.GONE
        }

    /** The measured size in pixels, as the old view's `width`/`height`. */
    var width = 0
        internal set
    var height = 0
        internal set

    /** `View.animate()`: animates alpha, translation and scale on this handle. */
    fun animate(): HandleAnimator = HandleAnimator(this).also {
        runningAnimator?.cancel()
        runningAnimator = it
    }

    internal var runningAnimator: HandleAnimator? = null

    /** True while this control or anything inside it has focus. */
    var hasFocusState by mutableStateOf(false)
    val focusRequester = FocusRequester()

    fun hasFocus(): Boolean = hasFocusState
    val isFocused: Boolean get() = hasFocusState

    /**
     * Moves focus here. A control that was only just made visible is not drawn yet, so the request
     * waits for the next frame, as a view's `requestFocus()` after `isVisible = true` worked.
     */
    fun requestFocus(): Boolean {
        if (tryFocus()) return true
        mainHandler.post { tryFocus() }
        return true
    }

    private fun tryFocus(): Boolean = try {
        focusRequester.requestFocus()
        true
    } catch (_: IllegalStateException) {
        false
    }

    internal var onClick: (() -> Unit)? by mutableStateOf(null)
    internal var onLongClick: (() -> Boolean)? by mutableStateOf(null)

    fun setOnClickListener(listener: View.OnClickListener?) {
        onClick = listener?.let { l -> { l.onClick(null) } }
    }

    fun setOnClickListener(listener: (View?) -> Unit) {
        onClick = { listener(null) }
    }

    /** Ignores taps that come within a second of the last one, like `View.setSafeOnClickListener`. */
    fun setSafeOnClickListener(listener: (View?) -> Unit) {
        var last = 0L
        onClick = {
            val now = SystemClock.elapsedRealtime()
            if (now - last >= 1000L) {
                last = now
                listener(null)
            }
        }
    }

    fun setOnLongClickListener(listener: View.OnLongClickListener?) {
        onLongClick = listener?.let { l -> { l.onLongClick(null) } }
    }

    fun setOnLongClickListener(listener: (View?) -> Boolean) {
        onLongClick = { listener(null) }
    }

    open fun performClick(): Boolean {
        val click = onClick ?: return false
        click()
        return true
    }

    fun performLongClick(): Boolean = onLongClick?.invoke() ?: false

    fun post(action: Runnable): Boolean = mainHandler.post(action)
    fun postDelayed(action: Runnable, delayMs: Long): Boolean = mainHandler.postDelayed(action, delayMs)
    fun removeCallbacks(action: Runnable): Boolean {
        mainHandler.removeCallbacks(action)
        return true
    }

    companion object {
        internal val mainHandler = Handler(Looper.getMainLooper())
    }
}

/** An icon button; [setImageResource] swaps its icon. */
@Stable
class IconHandle(icon: Int, visible: Boolean = true) : ViewHandle(visible) {
    var icon by mutableIntStateOf(icon)
    var contentDescription: CharSequence? by mutableStateOf(null)

    /** True when [icon] is an `animated-vector`, drawn on its first frame until [startIconAnimation]. */
    var animated by mutableStateOf(false)
        private set

    /** Counts the starts of the animated icon; each one plays it again from its first frame. */
    internal var animationRun by mutableIntStateOf(0)
        private set
    /** When the last start was, so an icon drawn after its animation finished shows its last frame. */
    internal var animationStartedAt = 0L
        private set
    internal var animationDurationMs = 0L

    fun setImageResource(res: Int) {
        icon = res
        animated = false
    }

    /** Shows an `animated-vector` drawable on its first frame. */
    fun setAnimatedImageResource(res: Int) {
        if (icon != res || !animated) animationStartedAt = 0L
        icon = res
        animated = true
    }

    /**
     * What `Glide.with(..).load(res).into(imageView)` did with an `animated-vector`: swaps it in
     * once the load comes back, a frame later, and plays it once.
     */
    fun loadAnimatedImage(res: Int) {
        mainHandler.post {
            setAnimatedImageResource(res)
            startIconAnimation()
        }
    }

    /** `(drawable as Animatable).start()`: plays the animated icon once from its first frame. */
    fun startIconAnimation() {
        if (!animated) return
        animationStartedAt = android.os.SystemClock.uptimeMillis()
        animationRun++
    }

    /** `Animatable.isRunning`. */
    val isIconAnimationRunning: Boolean
        get() = animated && animationStartedAt > 0L &&
            android.os.SystemClock.uptimeMillis() - animationStartedAt < animationDurationMs
}

/** A text label. */
@Stable
class TextHandle(text: CharSequence = "", visible: Boolean = true) : ViewHandle(visible) {
    private var current: CharSequence by mutableStateOf(text)

    /** Null clears it, as with a `TextView`. */
    var text: CharSequence?
        get() = current
        set(value) {
            current = value ?: ""
        }

    fun setText(res: Int, context: android.content.Context) {
        text = context.getString(res)
    }
}

/**
 * A slider with the Material slider's calls: [value], [valueFrom], [valueTo], [stepSize], a label
 * formatter, change listeners and touch listeners.
 */
@Stable
class SliderHandle(from: Float = 0f, to: Float = 1f, visible: Boolean = true) : ViewHandle(visible) {
    fun interface OnChangeListener {
        fun onValueChange(slider: SliderHandle, value: Float, fromUser: Boolean)
    }

    interface OnSliderTouchListener {
        fun onStartTrackingTouch(slider: SliderHandle)
        fun onStopTrackingTouch(slider: SliderHandle)
    }

    var valueFrom by mutableFloatStateOf(from)
    var contentDescription: CharSequence? by mutableStateOf(null)
    /** `View.LAYOUT_DIRECTION_RTL` runs it right to left. */
    var layoutDirection by mutableIntStateOf(View.LAYOUT_DIRECTION_LTR)
    var valueTo by mutableFloatStateOf(to)
    var stepSize by mutableFloatStateOf(0f)
    private var current by mutableFloatStateOf(from)
    internal var dragging by mutableStateOf(false)
    internal var formatter: ((Float) -> String)? by mutableStateOf(null)
    private val changeListeners = mutableListOf<OnChangeListener>()
    private val touchListeners = mutableListOf<OnSliderTouchListener>()

    var value: Float
        get() = current
        set(v) = setValue(v, fromUser = false)

    internal fun setValue(v: Float, fromUser: Boolean) {
        if (v == current) return
        current = v
        changeListeners.toList().forEach { it.onValueChange(this, v, fromUser) }
    }

    fun setLabelFormatter(formatter: ((Float) -> String)?) {
        this.formatter = formatter
    }

    fun addOnChangeListener(listener: OnChangeListener) {
        changeListeners += listener
    }

    fun clearOnChangeListeners() = changeListeners.clear()

    fun addOnSliderTouchListener(listener: OnSliderTouchListener) {
        touchListeners += listener
    }

    fun clearOnSliderTouchListeners() = touchListeners.clear()

    internal fun startTouch() {
        if (dragging) return
        dragging = true
        touchListeners.toList().forEach { it.onStartTrackingTouch(this) }
    }

    internal fun stopTouch() {
        if (!dragging) return
        dragging = false
        touchListeners.toList().forEach { it.onStopTrackingTouch(this) }
    }
}

/**
 * The chapter/episode drop-down, with the Spinner calls the activities use. Like a Spinner it tells
 * [onItemSelectedListener] about a new selection a moment later, once per change, also after
 * [setSelection] or a new [adapter], so code that skips that echo keeps working.
 */
@Stable
class SpinnerHandle(visible: Boolean = true) : ViewHandle(visible) {
    private var adapterState: SpinnerAdapter? by mutableStateOf(null)
    private var selected by mutableIntStateOf(AdapterView.INVALID_POSITION)
    private var lastNotified = AdapterView.INVALID_POSITION
    internal var dataVersion by mutableIntStateOf(0)
    var expanded by mutableStateOf(false)
    var onItemSelectedListener: AdapterView.OnItemSelectedListener? = null
    var popupOpened: (() -> Unit)? = null

    private val observer = object : android.database.DataSetObserver() {
        override fun onChanged() {
            dataVersion++
            if (count == 0) selected = AdapterView.INVALID_POSITION
            else if (selected !in 0 until count) selected = 0
            scheduleNotify()
        }

        override fun onInvalidated() {
            dataVersion++
        }
    }

    var adapter: SpinnerAdapter?
        get() = adapterState
        set(value) {
            adapterState?.unregisterDataSetObserver(observer)
            adapterState = value
            value?.registerDataSetObserver(observer)
            dataVersion++
            selected = if ((value?.count ?: 0) > 0) 0 else AdapterView.INVALID_POSITION
            lastNotified = AdapterView.INVALID_POSITION
            scheduleNotify()
        }

    val count: Int get() = adapterState?.count ?: 0
    val selectedItemPosition: Int get() = selected
    val selectedItem: Any? get() = selected.takeIf { it in 0 until count }?.let { adapterState?.getItem(it) }

    fun getItemAtPosition(position: Int): Any? = adapterState?.getItem(position)

    fun setSelection(position: Int) = setSelection(position, false)

    @Suppress("UNUSED_PARAMETER")
    fun setSelection(position: Int, animate: Boolean) {
        if (position !in 0 until count) return
        selected = position
        scheduleNotify()
    }

    /** A pick from the drop-down. */
    internal fun pick(position: Int) {
        expanded = false
        setSelection(position)
    }

    fun performClickToOpen() {
        if (count == 0) return
        popupOpened?.invoke()
        expanded = true
    }

    /** As with a Spinner, a click opens the drop-down. */
    override fun performClick(): Boolean {
        if (!isEnabled) return false
        performClickToOpen()
        return true
    }

    private val notifyRunnable = Runnable {
        if (selected != lastNotified) {
            lastNotified = selected
            val listener = onItemSelectedListener ?: return@Runnable
            if (selected == AdapterView.INVALID_POSITION) listener.onNothingSelected(null)
            else listener.onItemSelected(null, null, selected, adapterState?.getItemId(selected) ?: selected.toLong())
        }
    }

    private fun scheduleNotify() {
        mainHandler.removeCallbacks(notifyRunnable)
        mainHandler.post(notifyRunnable)
    }
}

/** The calls of `ViewPropertyAnimator` the activities use, run on a [ViewHandle]. */
class HandleAnimator internal constructor(private val h: ViewHandle) {
    /** What each animated property is set to; its start value is read when the animation starts. */
    private val targets = mutableListOf<Triple<() -> Float, (Float) -> Unit, Float>>()
    private var duration = 300L
    private var startDelay = 0L
    private var interpolator: android.animation.TimeInterpolator? = null
    private var endAction: Runnable? = null
    private var startAction: Runnable? = null
    private var animator: android.animation.ValueAnimator? = null
    private var started = false
    private var cancelled = false

    init {
        // like View.animate(), it runs on the next frame even without start()
        ViewHandle.mainHandler.post { if (!started && !cancelled) start() }
    }

    fun alpha(value: Float) = apply { targets += Triple({ h.alpha }, { v: Float -> h.alpha = v }, value) }
    fun translationX(value: Float) = apply { targets += Triple({ h.translationX }, { v: Float -> h.translationX = v }, value) }
    fun translationY(value: Float) = apply { targets += Triple({ h.translationY }, { v: Float -> h.translationY = v }, value) }
    fun scaleX(value: Float) = apply { targets += Triple({ h.scaleX }, { v: Float -> h.scaleX = v }, value) }
    fun scaleY(value: Float) = apply { targets += Triple({ h.scaleY }, { v: Float -> h.scaleY = v }, value) }
    fun rotation(value: Float) = apply { targets += Triple({ h.rotation }, { v: Float -> h.rotation = v }, value) }
    fun setDuration(ms: Long) = apply { duration = ms }
    fun setStartDelay(ms: Long) = apply { startDelay = ms }
    fun setInterpolator(value: android.animation.TimeInterpolator?) = apply { interpolator = value }
    fun withEndAction(action: Runnable) = apply { endAction = action }
    fun withStartAction(action: Runnable) = apply { startAction = action }

    fun start() {
        if (started) return
        started = true
        var steps = emptyList<Triple<(Float) -> Unit, Float, Float>>()
        animator = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = this@HandleAnimator.duration
            startDelay = this@HandleAnimator.startDelay
            this@HandleAnimator.interpolator?.let { interpolator = it }
            addUpdateListener { a ->
                val f = a.animatedValue as Float
                steps.forEach { (set, from, to) -> set(from + (to - from) * f) }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationStart(animation: android.animation.Animator) {
                    // after the start delay, from wherever the property is by then
                    steps = targets.map { (get, set, to) -> Triple(set, get(), to) }
                    startAction?.run()
                }
                override fun onAnimationCancel(animation: android.animation.Animator) {
                    cancelled = true
                }
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (h.runningAnimator === this@HandleAnimator) h.runningAnimator = null
                    if (!cancelled) endAction?.run()
                }
            })
            start()
        }
    }

    fun cancel() {
        cancelled = true
        animator?.cancel()
    }
}
