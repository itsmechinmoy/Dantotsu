package ani.dantotsu.media.manga.mangareader

import ani.dantotsu.util.orDefault
import android.animation.ObjectAnimator
import android.content.res.Resources.getSystem
import android.graphics.Bitmap
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.media.manga.MangaChapter
import ani.dantotsu.settings.CurrentReaderSettings
import ani.dantotsu.settings.CurrentReaderSettings.Directions.LEFT_TO_RIGHT
import ani.dantotsu.settings.CurrentReaderSettings.Directions.RIGHT_TO_LEFT
import ani.dantotsu.settings.CurrentReaderSettings.Layouts.PAGED
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private const val PAGE_TIMEOUT_MS = 20_000L

open class ImageAdapter(
    activity: MangaReaderActivity,
    chapter: MangaChapter,
    nextChapter: MangaChapter? = null,
    prevChapter: MangaChapter? = null
) : BaseImageAdapter(activity, chapter) {

    init {
        buildInitialItems(chapter, nextChapter, prevChapter)
    }

    protected open fun buildInitialItems(chap: MangaChapter, nextChap: MangaChapter?, prevChap: MangaChapter? = null) {
        items.clear()
        if (hasTransition() && settings.layout != PAGED) {
            items.add(ReaderItem.Transition(chap, prevChap, isLoading = false, isPrevious = true))
        }
        val chapImages = if (settings.layout == PAGED && settings.direction == CurrentReaderSettings.Directions.BOTTOM_TO_TOP) {
            chap.images().reversed()
        } else {
            chap.images()
        }
        val totalPages = chapImages.size
        chapImages.forEachIndexed { index, image ->
            items.add(ReaderItem.Page(image, chap, index + 1, totalPages))
        }

        if (hasTransition()) {
            val isLoading = nextChap != null && nextChap.images().isEmpty()
            items.add(ReaderItem.Transition(chap, nextChap, isLoading = isLoading, isPrevious = false))
            if (nextChap != null && nextChap.images().isNotEmpty()) {
                val nextImages = nextChap.images()
                nextImages.forEachIndexed { index, image ->
                    items.add(ReaderItem.Page(image, nextChap, index + 1, nextImages.size))
                }
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return if (viewType == VIEW_TYPE_TRANSITION) {
            val ui = TransitionUi()
            val view = androidx.compose.ui.platform.ComposeView(parent.context).apply {
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
                setViewCompositionStrategy(androidx.compose.ui.platform.ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent { ani.dantotsu.ui.theme.DantotsuTheme { ChapterTransition(ui) } }
            }
            TransitionViewHolder(view, ui)
        } else {
            ImageViewHolder(readerPageView(parent.context))
        }
    }

    inner class ImageViewHolder(view: View) : RecyclerView.ViewHolder(view)

    open suspend fun loadBitmap(position: Int, parent: View): Bitmap? {
        val pageItem = items.getOrNull(position) as? ReaderItem.Page ?: return null
        val link = pageItem.image.url
        if (link.url.isEmpty()) return null

        val transforms = mutableListOf<BitmapTransformation>()
        val parserTransformation = activity.getTransformation(pageItem.image)

        if (parserTransformation != null) transforms.add(parserTransformation)
        if (settings.cropBorders) {
            transforms.add(RemoveBordersTransformation(true, settings.cropBorderThreshold))
            transforms.add(RemoveBordersTransformation(false, settings.cropBorderThreshold))
        }

        return activity.loadBitmap(link, transforms)
    }

    /**
     * The fetch blocks inside Glide or the extension and does not notice cancellation, so it is
     * awaited from outside: a request that never answers gives up instead of spinning forever.
     */
    private suspend fun loadBitmapOrTimeout(position: Int, parent: View): Bitmap? {
        val item = items.getOrNull(position) ?: return null
        // a page being read ahead and the same page being shown share one fetch
        val load = inFlight[item]?.takeIf { it.isActive }
            ?: activity.lifecycleScope.async { loadBitmap(position, parent) }.also { started ->
                inFlight[item] = started
                started.invokeOnCompletion { inFlight.remove(item, started) }
            }
        return withTimeoutOrNull(PAGE_TIMEOUT_MS) { load.await() } ?: run {
            load.cancel()
            null
        }
    }

    private val inFlight = java.util.concurrent.ConcurrentHashMap<ReaderItem, Deferred<Bitmap?>>()
    private var preloadJob: Job? = null
    private var preloadFrom = -1

    /**
     * Fetches the pages after [position] into the bitmap cache, as many as the "Preload" setting
     * asks, so they show at once when reached. RecyclerView's own prefetch only binds pages while
     * there is time left in a frame, so it alone does not keep that many ready.
     */
    private fun preloadAfter(position: Int, parent: View) {
        if (position == preloadFrom && preloadJob?.isActive == true) return
        preloadFrom = position
        preloadJob?.cancel()
        val last = (position + settings.preloadAmount).coerceAtMost(items.lastIndex)
        if (last <= position) return
        preloadJob = activity.lifecycleScope.launch {
            for (next in position + 1..last) {
                if (!isActive) return@launch
                if (items.getOrNull(next) is ReaderItem.Transition) continue
                loadBitmapOrTimeout(next, parent)
            }
        }
    }

    override suspend fun loadImage(position: Int, parent: View): Boolean {
        val imageView = parent.findViewById<SubsamplingScaleImageView>(R.id.imgProgImageNoGestures)
            ?: return false
        val progress = parent.findViewById<View>(R.id.imgProgProgress) ?: return false

        parent.setTag(R.id.imgProgImageNoGestures, null)
        imageView.recycle()
        imageView.visibility = View.GONE
        progress.visibility = View.VISIBLE

        var bitmap = loadBitmapOrTimeout(position, parent)
        if (bitmap == null) {
            delay(350)
            bitmap = loadBitmapOrTimeout(position, parent)
        }
        if (bitmap == null) {
            return false
        }

        if (!currentCoroutineContext().isActive) {
            return false
        }

        parent.setTag(R.id.imgProgImageNoGestures, bitmap)

        val (sWidth, sHeight) = calculateDimensions(parent, bitmap)
        val quality = settings.imageQuality.orDefault(CurrentReaderSettings.ImageQuality.FAST)
        if (quality != CurrentReaderSettings.ImageQuality.FAST && (bitmap.width > sWidth || bitmap.height > sHeight)) {
            bitmap = maybeScaleBitmap(bitmap, sWidth, sHeight, quality)
            if (!currentCoroutineContext().isActive) return false
            parent.setTag(R.id.imgProgImageNoGestures, bitmap)
        }

                imageView.visibility = View.VISIBLE
        imageView.setImage(ImageSource.cachedBitmap(bitmap))

        val parentArea = sWidth * sHeight * 1f
        val bitmapArea = bitmap.width * bitmap.height * 1f
        val scale =
            if (parentArea < bitmapArea) bitmapArea / parentArea else parentArea / bitmapArea

        imageView.maxScale = scale * 1.1f
        imageView.minScale = scale

        ObjectAnimator.ofFloat(parent, "alpha", 0f, 1f)
            .setDuration((400 * PrefManager.getVal<Float>(PrefName.AnimationSpeed)).toLong())
            .start()
        progress.visibility = View.GONE
        preloadAfter(position, parent)

        return true
    }

    override fun appendChapter(nextChap: MangaChapter, afterNextChap: MangaChapter?) {
        val alreadyHas = items.any { it is ReaderItem.Page && it.chapter.uniqueNumber() == nextChap.uniqueNumber() }
        if (alreadyHas) return

        val newImages = nextChap.images()
        if (newImages.isEmpty()) return

        val transitionIndex = items.indexOfLast {
            it is ReaderItem.Transition && it.toChapter?.uniqueNumber() == nextChap.uniqueNumber()
        }

        if (transitionIndex != -1) {
            val trans = items[transitionIndex] as ReaderItem.Transition
            trans.isLoading = false
            notifyItemChanged(transitionIndex)

            val insertPos = transitionIndex + 1
            val newItems = mutableListOf<ReaderItem>()
            newImages.forEachIndexed { index, img ->
                newItems.add(ReaderItem.Page(img, nextChap, index + 1, newImages.size))
            }
            if (hasTransition()) {
                val nextLoading = afterNextChap != null && afterNextChap.images().isEmpty()
                newItems.add(ReaderItem.Transition(nextChap, afterNextChap, isLoading = nextLoading))
            }
            items.addAll(insertPos, newItems)
            notifyItemRangeInserted(insertPos, newItems.size)
        } else {
            val start = items.size
            val newItems = mutableListOf<ReaderItem>()
            if (hasTransition()) {
                val prevChap = (items.lastOrNull() as? ReaderItem.Page)?.chapter ?: initialChapter
                newItems.add(ReaderItem.Transition(prevChap, nextChap, isLoading = false))
            }
            newImages.forEachIndexed { index, img ->
                newItems.add(ReaderItem.Page(img, nextChap, index + 1, newImages.size))
            }
            if (hasTransition()) {
                val nextLoading = afterNextChap != null && afterNextChap.images().isEmpty()
                newItems.add(ReaderItem.Transition(nextChap, afterNextChap, isLoading = nextLoading))
            }
            items.addAll(newItems)
            notifyItemRangeInserted(start, newItems.size)
        }
    }

    override fun prependChapter(prevChap: MangaChapter, beforePrevChap: MangaChapter?): Int {
        val alreadyHas = items.any { it is ReaderItem.Page && it.chapter.uniqueNumber() == prevChap.uniqueNumber() }
        if (alreadyHas) return 0

        val newImages = prevChap.images()
        if (newImages.isEmpty()) return 0

        val newItems = mutableListOf<ReaderItem>()
        if (hasTransition()) {
            val prevLoading = beforePrevChap != null && beforePrevChap.images().isEmpty()
            newItems.add(ReaderItem.Transition(prevChap, beforePrevChap, isLoading = prevLoading, isPrevious = true))
        }
        val totalPages = newImages.size
        newImages.forEachIndexed { index, img ->
            newItems.add(ReaderItem.Page(img, prevChap, index + 1, totalPages))
        }

        val transitionIndex = items.indexOfFirst {
            it is ReaderItem.Transition && it.isPrevious && it.toChapter?.uniqueNumber() == prevChap.uniqueNumber()
        }

        return if (transitionIndex != -1) {
            val oldTrans = items[transitionIndex] as ReaderItem.Transition
            items[transitionIndex] = ReaderItem.Transition(prevChap, oldTrans.fromChapter, isLoading = false, isPrevious = false)
            items.addAll(transitionIndex, newItems)
            notifyItemRangeInserted(transitionIndex, newItems.size)
            notifyItemChanged(transitionIndex + newItems.size)
            newItems.size
        } else {
            if (hasTransition()) {
                val nextChap = (items.firstOrNull() as? ReaderItem.Page)?.chapter ?: initialChapter
                newItems.add(ReaderItem.Transition(prevChap, nextChap, isLoading = false, isPrevious = false))
            }
            items.addAll(0, newItems)
            notifyItemRangeInserted(0, newItems.size)
            newItems.size
        }
    }

    open fun hasTransition(): Boolean {
        return settings.layout != PAGED || settings.alwaysShowChapterTransition
    }

    override fun isZoomed(): Boolean {
        val imageView =
            activity.findViewById<SubsamplingScaleImageView>(R.id.imgProgImageNoGestures)
        return imageView.scale > imageView.minScale
    }

    override fun setZoom(zoom: Float) {
        val imageView =
            activity.findViewById<SubsamplingScaleImageView>(R.id.imgProgImageNoGestures)
        imageView.setScaleAndCenter(zoom, imageView.center)
    }
    private fun calculateDimensions(parent: View, bitmap: Bitmap): Pair<Int, Int> {
        var sWidth = getSystem().displayMetrics.widthPixels
        var sHeight = getSystem().displayMetrics.heightPixels

        if (settings.layout != PAGED) {
            parent.updateLayoutParams {
                if (settings.direction != LEFT_TO_RIGHT && settings.direction != RIGHT_TO_LEFT) {
                    sHeight = if (settings.wrapImages) bitmap.height else (sWidth * bitmap.height * 1f / bitmap.width).toInt()
                    height = sHeight
                } else {
                    sWidth = if (settings.wrapImages) bitmap.width else (sHeight * bitmap.width * 1f / bitmap.height).toInt()
                    width = sWidth
                }
            }
        }
        return Pair(sWidth, sHeight)
    }

    private suspend fun maybeScaleBitmap(
        bitmap: Bitmap,
        sWidth: Int,
        sHeight: Int,
        quality: CurrentReaderSettings.ImageQuality
    ): Bitmap {
        val targetW: Int
        val targetH: Int
        val bitmapRatio = bitmap.width.toFloat() / bitmap.height
        val screenRatio = sWidth.toFloat() / sHeight
        if (bitmapRatio > screenRatio) {
            targetW = sWidth
            targetH = (sWidth / bitmapRatio).toInt().coerceAtLeast(1)
        } else {
            targetH = sHeight
            targetW = (sHeight * bitmapRatio).toInt().coerceAtLeast(1)
        }
        return withContext(Dispatchers.IO) {
            scaleBitmap(bitmap, targetW, targetH, quality)
        }
    }

}
