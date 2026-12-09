package ani.dantotsu.media.manga.mangareader

import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.settings.CurrentReaderSettings
import ani.dantotsu.util.FrameScroller

class MangaReaderAutoScroll : FrameScroller() {

    private var scrollConsumer: ((Int, Int) -> Unit)? = null
    private var direction: CurrentReaderSettings.Directions = CurrentReaderSettings.Directions.TOP_TO_BOTTOM

    override val canStart: Boolean get() = scrollConsumer != null

    override fun scrollBy(pixels: Int) {
        val consumer = scrollConsumer ?: return
        when (direction) {
            CurrentReaderSettings.Directions.TOP_TO_BOTTOM -> consumer(0, pixels)
            CurrentReaderSettings.Directions.BOTTOM_TO_TOP -> consumer(0, -pixels)
            CurrentReaderSettings.Directions.LEFT_TO_RIGHT -> consumer(pixels, 0)
            CurrentReaderSettings.Directions.RIGHT_TO_LEFT -> consumer(-pixels, 0)
        }
    }

    fun attach(rv: RecyclerView, dir: CurrentReaderSettings.Directions) {
        attach(dir) { dx, dy -> rv.scrollBy(dx, dy) }
    }

    fun attach(dir: CurrentReaderSettings.Directions, onScroll: (dx: Int, dy: Int) -> Unit) {
        scrollConsumer = onScroll
        direction = dir
    }

    override fun destroy() {
        super.destroy()
        scrollConsumer = null
    }
}
