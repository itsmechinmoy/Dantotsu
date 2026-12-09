package ani.dantotsu.media.novel.novelreader

import android.view.View
import ani.dantotsu.util.FrameScroller

class NovelReaderAutoScroll : FrameScroller() {

    private var targetView: View? = null
    private var scrollConsumer: ((Int) -> Unit)? = null

    override fun scrollBy(pixels: Int) {
        scrollConsumer?.invoke(pixels) ?: targetView?.scrollBy(0, pixels)
    }

    fun attach(view: View?, customConsumer: ((Int) -> Unit)? = null) {
        targetView = view
        scrollConsumer = customConsumer
    }

    override fun destroy() {
        super.destroy()
        targetView = null
        scrollConsumer = null
    }
}
