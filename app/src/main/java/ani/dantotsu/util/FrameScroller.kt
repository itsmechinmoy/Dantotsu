package ani.dantotsu.util

import android.view.Choreographer

/**
 * Frame-synced auto scroller shared by the manga and novel readers. Subclasses only decide how a
 * whole number of pixels is applied; speed is normalised to a 60 fps base so it feels the same on
 * 90/120 Hz displays (sub-pixel remainders carry over between frames).
 */
abstract class FrameScroller {

    var speed: Float = 3f
    var isRunning: Boolean = false
        private set

    private var lastFrameTimeNanos: Long = 0L
    private var accumulatedScroll = 0f

    /** Apply [pixels] (never 0) of scrolling. */
    protected abstract fun scrollBy(pixels: Int)

    /** Whether the scroller has somewhere to send scroll events. */
    protected open val canStart: Boolean get() = true

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isRunning || !canStart) return

            if (lastFrameTimeNanos != 0L) {
                val dt = (frameTimeNanos - lastFrameTimeNanos).coerceAtMost(50_000_000L) / 1_000_000_000f
                accumulatedScroll += speed * 60f * dt
                val pixels = accumulatedScroll.toInt()
                if (pixels != 0) {
                    accumulatedScroll -= pixels
                    scrollBy(pixels)
                }
            }
            lastFrameTimeNanos = frameTimeNanos

            if (isRunning) Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun start() {
        if (isRunning) stop()
        if (!canStart) return
        isRunning = true
        accumulatedScroll = 0f
        lastFrameTimeNanos = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    fun stop() {
        isRunning = false
        lastFrameTimeNanos = 0L
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    fun toggle(): Boolean {
        return if (isRunning) {
            stop()
            false
        } else {
            start()
            true
        }
    }

    open fun destroy() {
        stop()
    }
}
