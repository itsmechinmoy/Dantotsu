package ani.dantotsu

import ani.dantotsu.R
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import android.graphics.drawable.Drawable
import com.bumptech.glide.RequestBuilder
import com.bumptech.glide.load.model.LazyHeaders
import android.app.Activity
import android.content.Context
import android.widget.ImageView
import androidx.fragment.app.FragmentActivity
import ani.dantotsu.media.Media
import ani.dantotsu.others.ImageViewDialog
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade
import com.bumptech.glide.request.RequestOptions
import jp.wasabeef.glide.transformations.BlurTransformation
import java.io.File
import androidx.core.net.toUri

fun ImageView.loadImage(url: String?, size: Int = 0) {
    if (!url.isNullOrEmpty()) {
        val localFile = File(url)
        if (localFile.exists()) {
            loadLocalImage(localFile, size)
        } else {
            loadImage(FileUrl(url), size)
        }
    }
}

fun ImageView.loadImage(file: FileUrl?, size: Int = 0) {
    file?.url = PrefManager.getVal<String>(PrefName.ImageUrl).ifEmpty { file.url }
    if (file?.url?.isNotEmpty() == true) {
        tryWith {
            if (file.url.startsWith("content://")) {
                Glide.with(this.context).load(file.url.toUri()).transition(withCrossFade())
                    .override(size).into(this)
            } else {
                val glideUrl = glideUrl(file)
                Glide.with(this.context).load(glideUrl).transition(withCrossFade()).override(size)
                    .into(this)
            }
        }
    }
}

private fun glideUrl(file: FileUrl): GlideUrl = GlideUrl(
    file.url,
    LazyHeaders.Builder().apply { file.headers.forEach { (key, value) -> addHeader(key, value) } }.build(),
)

private fun coverRequest(context: android.content.Context, media: ani.dantotsu.media.Media): RequestBuilder<Drawable>? {
    val url = PrefManager.getVal<String>(PrefName.ImageUrl).ifEmpty { media.cover.orEmpty() }
    if (url.isEmpty()) return null
    val manager = Glide.with(context)
    val request = if (url.startsWith("content://")) manager.load(url.toUri()) else manager.load(glideUrl(FileUrl(url)))
    return if (media.isAdult && PrefManager.getVal<Boolean>(PrefName.BlurAdultCovers)) {
        request.transform(CenterCrop(), BlurTransformation(25, 6))
    } else {
        request.centerCrop()
    }
}

/**
 * Starts fetching a card cover as soon as the row is bound. A Compose card only composes once it is
 * on screen, which is too late: the old View cards were already loading by then.
 */
fun preloadMediaCover(context: android.content.Context, media: ani.dantotsu.media.Media, width: Int, height: Int) {
    tryWith { coverRequest(context, media)?.preload(width, height) }
}

/** Loads a card cover at its known size, with the skeleton block behind it until it arrives. */
fun ImageView.loadCardCover(media: ani.dantotsu.media.Media, width: Int, height: Int) {
    tryWith {
        val request = coverRequest(context, media)
        if (request == null) {
            Glide.with(context).clear(this)
            setImageResource(R.drawable.skeleton_cover_placeholder)
        }
        request
            ?.override(width, height)
            ?.placeholder(R.drawable.skeleton_cover_placeholder)
            ?.transition(withCrossFade())
            ?.into(this)
    }
}

/** Loads a media cover, blurring it when "Blur 18+ covers" is on and the media is adult. */
fun ImageView.loadMediaCover(media: ani.dantotsu.media.Media, size: Int = 0) {
    val file = media.cover
    if (!media.isAdult || !PrefManager.getVal<Boolean>(PrefName.BlurAdultCovers)) {
        loadImage(file, size)
        return
    }
    val url = PrefManager.getVal<String>(PrefName.ImageUrl).ifEmpty { file.orEmpty() }
    if (url.isEmpty()) return
    tryWith {
        val source: Any = if (url.startsWith("content://")) url.toUri() else GlideUrl(url)
        Glide.with(context).load(source).override(size)
            .apply(RequestOptions.bitmapTransform(BlurTransformation(25, 6)))
            .into(this)
    }
}

fun ImageView.loadImage(file: FileUrl?, width: Int = 0, height: Int = 0) {
    file?.url = PrefManager.getVal<String>(PrefName.ImageUrl).ifEmpty { file.url }
    if (file?.url?.isNotEmpty() == true) {
        tryWith {
            if (file.url.startsWith("content://")) {
                Glide.with(this.context).load(file.url.toUri()).transition(withCrossFade())
                    .override(width, height).into(this)
            } else {
                val glideUrl = glideUrl(file)
                Glide.with(this.context).load(glideUrl).transition(withCrossFade())
                    .override(width, height)
                    .into(this)
            }
        }
    }
}

fun ImageView.loadLocalImage(file: File?, size: Int = 0) {
    if (file?.exists() == true) {
        tryWith {
            Glide.with(this.context).load(file).transition(withCrossFade()).override(size)
                .into(this)
        }
    }
}

suspend fun getSize(file: FileUrl): Double? {
    return tryWithSuspend {
        client.head(file.url, file.headers, timeout = 1000).size?.toDouble()?.div(1024 * 1024)
    }
}

suspend fun getSize(file: String): Double? {
    return getSize(FileUrl(file))
}

fun blurImage(imageView: ImageView, banner: String?) {
    if (banner != null) {
        val radius = PrefManager.getVal<Float>(PrefName.BlurRadius).toInt()
        val sampling = PrefManager.getVal<Float>(PrefName.BlurSampling).toInt()
        val context = imageView.context
        if (!(context as Activity).isDestroyed) {
            val url = PrefManager.getVal<String>(PrefName.ImageUrl).ifEmpty { banner }
            if (PrefManager.getVal(PrefName.BlurBanners)) {
                Glide.with(context as Context)
                    .load(
                        if (banner.startsWith("http")) GlideUrl(url) else if (banner.startsWith("content://")) url.toUri() else File(url)
                    )
                    .diskCacheStrategy(DiskCacheStrategy.RESOURCE).override(400)
                    .apply(RequestOptions.bitmapTransform(BlurTransformation(radius, sampling)))
                    .into(imageView)

            } else {
                Glide.with(context as Context)
                    .load(
                        if (banner.startsWith("http")) GlideUrl(url) else if (banner.startsWith("content://")) url.toUri() else File(url)
                    )
                    .diskCacheStrategy(DiskCacheStrategy.RESOURCE).override(400)
                    .into(imageView)
            }
        }
    } else {
        imageView.setImageResource(R.drawable.linear_gradient_bg)
    }
}

fun ImageView.openImage(title: String, image: String) {
    setOnLongClickListener {
        ImageViewDialog.newInstance(
            context as FragmentActivity, title, image
        )
    }
}
