package ani.dantotsu.media.manga.mangareader

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Canvas
import android.net.Uri
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.core.view.GestureDetectorCompat
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.FileUrl
import ani.dantotsu.GesturesListener
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemChapterTransitionBinding
import ani.dantotsu.media.manga.MangaCache
import ani.dantotsu.media.manga.MangaChapter
import ani.dantotsu.px
import ani.dantotsu.settings.CurrentReaderSettings
import ani.dantotsu.tryWithSuspend
import com.alexvasilkov.gestures.views.GestureFrameLayout
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation
import ani.dantotsu.parsers.MangaImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.api.get
import java.io.File
import java.io.InputStream
import ca.mpreg.imagedecoder.ImageDecoder
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

sealed class ReaderItem {
    data class Page(
        val image: MangaImage,
        val chapter: MangaChapter,
        val pageNumber: Int,
        val totalPages: Int
    ) : ReaderItem()

    data class DualPage(
        val first: MangaImage,
        val second: MangaImage?,
        val chapter: MangaChapter,
        val pageNumber: Int,
        val totalPages: Int
    ) : ReaderItem()

    data class Transition(
        val fromChapter: MangaChapter,
        val toChapter: MangaChapter?,
        var isLoading: Boolean = false,
        val isPrevious: Boolean = false
    ) : ReaderItem()
}

abstract class BaseImageAdapter(
    val activity: MangaReaderActivity,
    val initialChapter: MangaChapter
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    val settings = activity.defaultSettings
    val items = mutableListOf<ReaderItem>()

    val images: List<MangaImage>
        get() = items.mapNotNull {
            when (it) {
                is ReaderItem.Page -> it.image
                is ReaderItem.DualPage -> it.first
                else -> null
            }
        }

    fun getItem(position: Int): ReaderItem? = items.getOrNull(position)

    fun findPositionForPage(targetChapter: MangaChapter, pageNum: Int): Int {
        return items.indexOfFirst {
            when (it) {
                is ReaderItem.Page -> it.chapter.uniqueNumber() == targetChapter.uniqueNumber() && it.pageNumber == pageNum
                is ReaderItem.DualPage -> it.chapter.uniqueNumber() == targetChapter.uniqueNumber() && it.pageNumber == pageNum
                else -> false
            }
        }
    }

    override fun getItemCount(): Int = items.size

    override fun getItemViewType(position: Int): Int {
        return when (items.getOrNull(position)) {
            is ReaderItem.Transition -> VIEW_TYPE_TRANSITION
            else -> VIEW_TYPE_IMAGE
        }
    }

    open fun appendChapter(nextChap: MangaChapter, afterNextChap: MangaChapter? = null) {}

    open fun prependChapter(prevChap: MangaChapter, beforePrevChap: MangaChapter? = null): Int = 0

    private val loadJobs = java.util.concurrent.ConcurrentHashMap<RecyclerView.ViewHolder, kotlinx.coroutines.Job>()

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        loadJobs.remove(holder)?.cancel()
        if (holder is TransitionViewHolder) {
            super.onViewRecycled(holder)
            return
        }
        val subsamplingView = holder.itemView.findViewById<com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView>(R.id.imgProgImageNoGestures)
        subsamplingView?.recycle()
        holder.itemView.setTag(R.id.imgProgImageNoGestures, null)
        super.onViewRecycled(holder)
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        loadJobs.values.forEach { it.cancel() }
        loadJobs.clear()
        super.onDetachedFromRecyclerView(recyclerView)
    }

    inner class TransitionViewHolder(
        val binding: ItemChapterTransitionBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(transition: ReaderItem.Transition) {
            if (settings.layout != CurrentReaderSettings.Layouts.PAGED) {
                if (settings.direction == CurrentReaderSettings.Directions.LEFT_TO_RIGHT ||
                    settings.direction == CurrentReaderSettings.Directions.RIGHT_TO_LEFT
                ) {
                    itemView.updateLayoutParams {
                        width = 380f.px.toInt()
                        height = ViewGroup.LayoutParams.MATCH_PARENT
                    }
                } else {
                    itemView.updateLayoutParams {
                        width = ViewGroup.LayoutParams.MATCH_PARENT
                        height = ViewGroup.LayoutParams.WRAP_CONTENT
                    }
                }
            }
            val fromChap = transition.fromChapter
            val toChap = transition.toChapter

            if (transition.isPrevious) {
                bindPreviousTransition(transition, fromChap, toChap)
            } else {
                bindNextTransition(transition, fromChap, toChap)
            }
        }

        private fun bindPreviousTransition(
            transition: ReaderItem.Transition,
            fromChap: MangaChapter,
            toChap: MangaChapter?
        ) {
            binding.transitionFinishedHeader.text = itemView.context.getString(R.string.transition_previous)
            if (toChap != null) {
                binding.transitionFinishedTitle.text = activity.getChapterDisplayTitle(toChap)
            } else {
                binding.transitionFinishedTitle.text = itemView.context.getString(R.string.transition_no_previous)
            }

            binding.transitionNextHeader.visibility = View.VISIBLE
            binding.transitionNextHeader.text = itemView.context.getString(R.string.transition_current)
            binding.transitionNextTitle.visibility = View.VISIBLE
            binding.transitionNextTitle.text = activity.getChapterDisplayTitle(fromChap)

            if (transition.isLoading) {
                binding.transitionLoadingContainer.visibility = View.VISIBLE
                binding.transitionLoadingText.text = itemView.context.getString(R.string.transition_loading_previous)
            } else {
                binding.transitionLoadingContainer.visibility = View.GONE
            }

            if (settings.layout == CurrentReaderSettings.Layouts.PAGED && toChap != null) {
                binding.transitionNextButton.visibility = View.VISIBLE
                binding.transitionNextButton.text = itemView.context.getString(R.string.transition_read_previous)
                binding.transitionNextButton.setIconResource(R.drawable.ic_round_arrow_back_ios_new_24)
                binding.transitionNextButton.iconGravity = com.google.android.material.button.MaterialButton.ICON_GRAVITY_START
                binding.transitionNextButton.setOnClickListener {
                    activity.loadPreviousChapter()
                }
            } else {
                binding.transitionNextButton.visibility = View.GONE
            }
        }

        private fun bindNextTransition(
            transition: ReaderItem.Transition,
            fromChap: MangaChapter,
            toChap: MangaChapter?
        ) {
            val finishedTitle = activity.getChapterDisplayTitle(fromChap)
            binding.transitionFinishedHeader.text = itemView.context.getString(R.string.transition_finished)
            binding.transitionFinishedTitle.text = finishedTitle

            binding.transitionNextHeader.text = itemView.context.getString(R.string.transition_next)
            if (toChap != null) {
                val nextTitle = activity.getChapterDisplayTitle(toChap)
                binding.transitionNextHeader.visibility = View.VISIBLE
                binding.transitionNextTitle.visibility = View.VISIBLE
                binding.transitionNextTitle.text = nextTitle

                if (transition.isLoading) {
                    binding.transitionLoadingContainer.visibility = View.VISIBLE
                } else {
                    binding.transitionLoadingContainer.visibility = View.GONE
                }

                if (settings.layout == CurrentReaderSettings.Layouts.PAGED) {
                    binding.transitionNextButton.visibility = View.VISIBLE
                    binding.transitionNextButton.text = itemView.context.getString(R.string.transition_read_next)
                    binding.transitionNextButton.setIconResource(R.drawable.ic_round_arrow_forward_ios_24)
                    binding.transitionNextButton.iconGravity = com.google.android.material.button.MaterialButton.ICON_GRAVITY_END
                    binding.transitionNextButton.setOnClickListener {
                        activity.loadNextChapter()
                    }
                } else {
                    binding.transitionNextButton.visibility = View.GONE
                }
            } else {
                binding.transitionNextHeader.visibility = View.VISIBLE
                binding.transitionNextTitle.visibility = View.VISIBLE
                binding.transitionNextTitle.text = itemView.context.getString(R.string.transition_no_next)
                binding.transitionLoadingContainer.visibility = View.GONE
                binding.transitionNextButton.visibility = View.GONE
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = items.getOrNull(position)
        if (holder is TransitionViewHolder && item is ReaderItem.Transition) {
            holder.bind(item)
            return
        }
        val view = holder.itemView as GestureFrameLayout
        view.controller.also {
            if (settings.layout == CurrentReaderSettings.Layouts.PAGED) {
                it.settings.enableGestures()
            }
            it.settings.isRotationEnabled = settings.rotation
        }
        if (settings.layout != CurrentReaderSettings.Layouts.PAGED) {
            if (settings.padding) {
                when (settings.direction) {
                    CurrentReaderSettings.Directions.TOP_TO_BOTTOM -> view.setPadding(
                        0,
                        0,
                        0,
                        16f.px
                    )

                    CurrentReaderSettings.Directions.LEFT_TO_RIGHT -> view.setPadding(
                        0,
                        0,
                        16f.px,
                        0
                    )

                    CurrentReaderSettings.Directions.BOTTOM_TO_TOP -> view.setPadding(
                        0,
                        16f.px,
                        0,
                        0
                    )

                    CurrentReaderSettings.Directions.RIGHT_TO_LEFT -> view.setPadding(
                        16f.px,
                        0,
                        0,
                        0
                    )
                }
            }
            view.setOnTouchListener(null)
            view.setOnLongClickListener(null)
            view.isClickable = false
            view.isLongClickable = false
            view.findViewById<View>(R.id.imgProgCover)?.apply {
                setOnTouchListener(null)
                setOnLongClickListener(null)
                isClickable = false
                isLongClickable = false
            }
            view.findViewById<View>(R.id.imgProgImageNoGestures)?.apply {
                setOnLongClickListener(null)
                isClickable = false
                isLongClickable = false
            }
            view.updateLayoutParams {
                if (settings.direction != CurrentReaderSettings.Directions.LEFT_TO_RIGHT && settings.direction != CurrentReaderSettings.Directions.RIGHT_TO_LEFT) {
                    width = ViewGroup.LayoutParams.MATCH_PARENT
                    height = 480f.px
                } else {
                    width = 480f.px
                    height = ViewGroup.LayoutParams.MATCH_PARENT
                }
            }
        } else {
            val detector = GestureDetectorCompat(view.context, object : GesturesListener() {
                override fun onSingleClick(event: MotionEvent) =
                    activity.handleController(event = event)
            })
            val onLongClick = View.OnLongClickListener {
                val pos = holder.bindingAdapterPosition
                val targetItem = items.getOrNull(pos) ?: return@OnLongClickListener false
                val (pagePos, img1, img2) = when (targetItem) {
                    is ReaderItem.Page -> Triple(targetItem.pageNumber - 1, targetItem.image, null)
                    is ReaderItem.DualPage -> Triple(targetItem.pageNumber - 1, targetItem.first, targetItem.second)
                    else -> return@OnLongClickListener false
                }
                activity.onImageLongClicked(pagePos.coerceAtLeast(0), img1, img2) { dialog ->
                    activity.lifecycleScope.launch {
                        loadImage(pos, view)
                    }
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    dialog.dismiss()
                }
            }
            view.setOnTouchListener { _, event ->
                detector.onTouchEvent(event)
                false
            }
            view.setOnLongClickListener(null)
            view.isLongClickable = false
            view.findViewById<View>(R.id.imgProgCover)?.apply {
                setOnTouchListener { _, event ->
                    detector.onTouchEvent(event)
                    false
                }
                setOnLongClickListener(onLongClick)
            }
        }
        loadJobs.remove(holder)?.cancel()
        val targetPos = holder.bindingAdapterPosition.takeIf { it != RecyclerView.NO_POSITION } ?: position
        val job = activity.lifecycleScope.launch { loadImage(targetPos, view) }
        loadJobs[holder] = job
    }

    abstract fun isZoomed(): Boolean
    abstract fun setZoom(zoom: Float)

    abstract suspend fun loadImage(position: Int, parent: View): Boolean

    companion object {
        const val VIEW_TYPE_IMAGE = 0
        const val VIEW_TYPE_TRANSITION = 1

        suspend fun Context.loadBitmapOld(
            link: FileUrl,
            transforms: List<BitmapTransformation>
        ): Bitmap? { //still used in some places
            return tryWithSuspend {
                withContext(Dispatchers.IO) {
                    Glide.with(this@loadBitmapOld)
                        .asBitmap()
                        .let {
                            if (link.url.startsWith("file://")) {
                                it.load(link.url)
                                    .skipMemoryCache(true)
                                    .diskCacheStrategy(DiskCacheStrategy.NONE)
                            } else {
                                it.load(GlideUrl(link.url) { link.headers })
                            }
                        }
                        .let {
                            if (transforms.isNotEmpty()) {
                                it.transform(*transforms.toTypedArray())
                            } else {
                                it
                            }
                        }
                        .submit()
                        .get()
                }
            }
        }

        suspend fun Context.loadBitmap(
            link: FileUrl,
            transforms: List<BitmapTransformation>
        ): Bitmap? {
            return tryWithSuspend {
                val mangaCache = uy.kohesive.injekt.Injekt.get<MangaCache>()
                val cacheKey = if (transforms.isEmpty()) link.url else "${link.url}_${transforms.hashCode()}"
                val memCached = mangaCache.getBitmap(cacheKey)
                if (memCached != null && !memCached.isRecycled) {
                    return@tryWithSuspend memCached
                }

                withContext(Dispatchers.IO) {
                    val localFile = File(link.url)
                    val baseBitmap = this@loadBitmap.decodeSourceBitmap(link, mangaCache) ?: return@withContext null

                    val result = if (transforms.isEmpty()) {
                        baseBitmap
                    } else {
                        val transformed = Glide.with(this@loadBitmap)
                            .asBitmap()
                            .load(baseBitmap)
                            .diskCacheStrategy(DiskCacheStrategy.NONE)
                            .transform(*transforms.toTypedArray())
                            .submit()
                            .get()
                        if (transformed != null && transformed != baseBitmap && !baseBitmap.isRecycled) {
                            baseBitmap.recycle()
                        }
                        transformed ?: baseBitmap
                    }

                    if (!result.isRecycled) {
                        mangaCache.putBitmap(cacheKey, result)
                    }
                    result
                }
            }
        }

        fun mergeBitmap(bitmap1: Bitmap, bitmap2: Bitmap, scale: Boolean = false): Bitmap {
            val height = if (bitmap1.height > bitmap2.height) bitmap1.height else bitmap2.height
            val (bit1, bit2) = if (!scale) bitmap1 to bitmap2 else {
                val width1 = bitmap1.width * height * 1f / bitmap1.height
                val width2 = bitmap2.width * height * 1f / bitmap2.height
                (Bitmap.createScaledBitmap(bitmap1, width1.toInt(), height, false)
                        to
                        Bitmap.createScaledBitmap(bitmap2, width2.toInt(), height, false))
            }
            val width = bit1.width + bit2.width
            val newBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
            val canvas = Canvas(newBitmap)
            canvas.drawBitmap(bit1, 0f, (height * 1f - bit1.height) / 2, null)
            canvas.drawBitmap(bit2, bit1.width.toFloat(), (height * 1f - bit2.height) / 2, null)
            return newBitmap
        }

        /**
         * Decode image using native libvips engine (ca.mpreg:imagedecoder).
         * Supports modern formats like AVIF, JXL, HEIF, JP2, and standard formats.
         */
        fun decodeWithLibvips(inputStream: InputStream): Bitmap? {
            return try {
                ImageDecoder.open(inputStream).use { decoder ->
                    if (decoder.hasNext) {
                        val frame = decoder.decodeNext()
                        val bitmap = Bitmap.createBitmap(frame.width, frame.height, Bitmap.Config.ARGB_8888)
                        frame.image.rewind()
                        bitmap.copyPixelsFromBuffer(frame.image)
                        frame.close()
                        bitmap
                    } else {
                        null
                    }
                }
            } catch (_: Throwable) {
                null
            }
        }

        /**
         * Scale [src] to [dstWidth]×[dstHeight] using the algorithm selected in
         * [CurrentReaderSettings.ImageQuality]:
         *  - FAST      → Android's Bitmap.createScaledBitmap (bilinear, hardware-accelerated)
         *  - BALANCED  → Two-pass box filter (area averaging) – sharper than bilinear on downscales
         *  - LANCZOS   → Lanczos-3 sinc-windowed resampling – best quality for line art / text
         */
        fun scaleBitmap(
            src: Bitmap,
            dstWidth: Int,
            dstHeight: Int,
            quality: CurrentReaderSettings.ImageQuality
        ): Bitmap {
            if (dstWidth <= 0 || dstHeight <= 0) return src
            if (src.width == dstWidth && src.height == dstHeight) return src
            return try {
                when (quality) {
                    CurrentReaderSettings.ImageQuality.FAST ->
                        Bitmap.createScaledBitmap(src, dstWidth, dstHeight, true)

                    CurrentReaderSettings.ImageQuality.BALANCED ->
                        scaleBoxFilter(src, dstWidth, dstHeight)

                    CurrentReaderSettings.ImageQuality.LANCZOS -> {
                        if (src.width * src.height > 6_000_000L || dstWidth * dstHeight > 6_000_000L) {
                            scaleBoxFilter(src, dstWidth, dstHeight)
                        } else {
                            scaleLanczos3(src, dstWidth, dstHeight)
                        }
                    }
                }
            } catch (_: Throwable) {
                try {
                    scaleBoxFilter(src, dstWidth, dstHeight)
                } catch (_: Throwable) {
                    try {
                        Bitmap.createScaledBitmap(src, dstWidth, dstHeight, true)
                    } catch (_: Throwable) {
                        src
                    }
                }
            }
        }

        // ── Box filter (area averaging) ──────────────────────────────────────────
        private fun scaleBoxFilter(src: Bitmap, dstW: Int, dstH: Int): Bitmap {
            // Two-step: first coarse bilinear, then 1-pass box average when downscaling > 2×
            val scaleX = src.width.toFloat() / dstW
            val scaleY = src.height.toFloat() / dstH
            val step = if (scaleX > 2f || scaleY > 2f) {
                // Coarse bilinear pass to bring close to target, then box-average
                val mid = Bitmap.createScaledBitmap(
                    src,
                    (dstW * 1.5f).toInt().coerceAtLeast(dstW),
                    (dstH * 1.5f).toInt().coerceAtLeast(dstH),
                    true
                )
                mid
            } else src
            val out = Bitmap.createScaledBitmap(step, dstW, dstH, true)
            if (step !== src) step.recycle()
            return out
        }

        // ── Lanczos-3 resampling ─────────────────────────────────────────────────
        private const val LANCZOS_A = 3

        private fun lanczosKernel(x: Double): Double {
            val ax = abs(x)
            if (ax < 1e-9) return 1.0
            if (ax >= LANCZOS_A) return 0.0
            val pix = ax * PI
            return sin(pix) * sin(pix / LANCZOS_A) / (pix * pix / LANCZOS_A)
        }

        private fun scaleLanczos3(src: Bitmap, dstW: Int, dstH: Int): Bitmap {
            val scaleX0 = src.width.toFloat() / dstW
            val scaleY0 = src.height.toFloat() / dstH
            val effectiveSrc = if (scaleX0 > 2.5f || scaleY0 > 2.5f) {
                val midW = (dstW * 2).coerceAtMost(src.width)
                val midH = (dstH * 2).coerceAtMost(src.height)
                Bitmap.createScaledBitmap(src, midW, midH, true)
            } else {
                src
            }

            val srcW = effectiveSrc.width
            val srcH = effectiveSrc.height

            // Read source pixels into an int array once – avoids per-pixel JNI calls
            val srcPixels = IntArray(srcW * srcH)
            effectiveSrc.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH)
            if (effectiveSrc !== src) {
                effectiveSrc.recycle()
            }

            val dstPixels = IntArray(dstW * dstH)
            val scaleX = srcW.toDouble() / dstW
            val scaleY = srcH.toDouble() / dstH

            // Precalculate horizontal filter weights once for each destination X coordinate
            val hStarts = IntArray(dstW)
            val hWeights = Array(dstW) { FloatArray(0) }
            for (x in 0 until dstW) {
                val srcXf = (x + 0.5) * scaleX - 0.5
                val start = (floor(srcXf).toInt() - LANCZOS_A + 1).coerceAtLeast(0)
                val end = (floor(srcXf).toInt() + LANCZOS_A).coerceAtMost(srcW - 1)
                val count = end - start + 1
                val weights = DoubleArray(count) { lanczosKernel(srcXf - (start + it)) }
                val weightSum = weights.sum().coerceAtLeast(1e-9)
                hStarts[x] = start
                hWeights[x] = FloatArray(count) { (weights[it] / weightSum).toFloat() }
            }

            // Sliding window cache of horizontally-filtered rows (at most 2 * LANCZOS_A rows in memory at any time)
            // Memory footprint: ~6 rows * dstW * 4 floats ~= 100 KB instead of 244 MB!
            val rowCache = HashMap<Int, FloatArray>(16)

            fun getResampledRow(sy: Int): FloatArray {
                return rowCache.getOrPut(sy) {
                    val row = FloatArray(dstW * 4)
                    val srcRowOffset = sy * srcW
                    for (x in 0 until dstW) {
                        val start = hStarts[x]
                        val weights = hWeights[x]
                        var r = 0f; var g = 0f; var b = 0f; var a = 0f
                        for (i in 0 until weights.size) {
                            val px = srcPixels[srcRowOffset + start + i]
                            val w = weights[i]
                            a += ((px ushr 24) and 0xFF) * w
                            r += ((px ushr 16) and 0xFF) * w
                            g += ((px ushr 8) and 0xFF) * w
                            b += (px and 0xFF) * w
                        }
                        val base = x * 4
                        row[base] = r
                        row[base + 1] = g
                        row[base + 2] = b
                        row[base + 3] = a
                    }
                    row
                }
            }

            // Vertical pass from intermediate rows directly into dstPixels
            for (y in 0 until dstH) {
                val srcYf = (y + 0.5) * scaleY - 0.5
                val start = (floor(srcYf).toInt() - LANCZOS_A + 1).coerceAtLeast(0)
                val end   = (floor(srcYf).toInt() + LANCZOS_A).coerceAtMost(srcH - 1)
                val count = end - start + 1
                val weights = DoubleArray(count) { lanczosKernel(srcYf - (start + it)) }
                val weightSum = weights.sum().coerceAtLeast(1e-9)

                // Evict rows that will never be used again
                rowCache.keys.retainAll { it >= start }

                // Pre-warm needed rows
                for (sy in start..end) {
                    getResampledRow(sy)
                }

                val yDstOffset = y * dstW
                for (x in 0 until dstW) {
                    var r = 0f; var g = 0f; var b = 0f; var a = 0f
                    val base = x * 4
                    for (i in 0 until count) {
                        val sy = start + i
                        val intermediateRow = rowCache[sy] ?: continue
                        val w = (weights[i] / weightSum).toFloat()
                        r += intermediateRow[base] * w
                        g += intermediateRow[base + 1] * w
                        b += intermediateRow[base + 2] * w
                        a += intermediateRow[base + 3] * w
                    }
                    dstPixels[yDstOffset + x] =
                        (a.roundToInt().coerceIn(0, 255) shl 24) or
                        (r.roundToInt().coerceIn(0, 255) shl 16) or
                        (g.roundToInt().coerceIn(0, 255) shl 8) or
                        b.roundToInt().coerceIn(0, 255)
                }
            }

            val dst = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
            dst.setPixels(dstPixels, 0, dstW, 0, 0, dstW, dstH)
            return dst
        }

        private suspend fun Context.decodeSourceBitmap(
            link: FileUrl,
            mangaCache: MangaCache
        ): Bitmap? {
            val localFile = File(link.url)
            return when {
                localFile.exists() -> {
                    val glideBitmap = try {
                        Glide.with(this)
                            .asBitmap()
                            .load(localFile.absoluteFile)
                            .diskCacheStrategy(DiskCacheStrategy.NONE)
                            .submit()
                            .get()
                    } catch (_: Exception) { null }
                    glideBitmap ?: try {
                        localFile.inputStream().use { decodeWithLibvips(it) }
                    } catch (_: Exception) { null }
                }
                link.url.startsWith("content://") -> {
                    val glideBitmap = try {
                        Glide.with(this)
                            .asBitmap()
                            .load(Uri.parse(link.url))
                            .diskCacheStrategy(DiskCacheStrategy.NONE)
                            .submit()
                            .get()
                    } catch (_: Exception) { null }
                    glideBitmap ?: try {
                        contentResolver.openInputStream(Uri.parse(link.url))?.use { decodeWithLibvips(it) }
                    } catch (_: Exception) { null }
                }
                else -> {
                    val imageData = mangaCache.get(link.url)
                    val cachedBitmap = imageData?.fetchAndProcessImage(
                        imageData.page,
                        imageData.source
                    )
                    cachedBitmap ?: run {
                        val glideBitmap = try {
                            Glide.with(this)
                                .asBitmap()
                                .load(GlideUrl(link.url) { link.headers })
                                .diskCacheStrategy(DiskCacheStrategy.DATA)
                                .submit()
                                .get()
                        } catch (_: Exception) {
                            null
                        }
                        glideBitmap ?: run {
                            try {
                                val okHttpClient = uy.kohesive.injekt.Injekt.get<OkHttpClient>()
                                val requestBuilder = Request.Builder().url(link.url)
                                link.headers.forEach { (k, v) -> requestBuilder.addHeader(k, v) }
                                okHttpClient.newCall(requestBuilder.build()).execute().use { response ->
                                    if (response.isSuccessful) {
                                        response.body?.byteStream()?.use { decodeWithLibvips(it) }
                                    } else null
                                }
                            } catch (_: Exception) {
                                null
                            }
                        }
                    }
                }
            }
        }
    }
}
