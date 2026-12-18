package ani.dantotsu.media

import kotlin.math.roundToInt
import ani.dantotsu.preloadMediaCover
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.ui.components.ComposeItemHolder
import androidx.viewpager2.widget.ViewPager2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.loadImage
import ani.dantotsu.loadMediaCover
import ani.dantotsu.setAnimation
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.connections.mapping.IdMapper
import com.flaviofaria.kenburnsview.RandomTransitionGenerator
import java.io.Serializable


class MediaAdaptor(
    var type: Int,
    val mediaList: MutableList<Media>?,
    private val activity: FragmentActivity,
    private val matchParent: Boolean = false,
    private val viewPager: ViewPager2? = null,
    private val fav: Boolean = false,
    private val isOtherUser: Boolean = false,
    private val showCalendarStreams: Boolean = false,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (type) {
            0 -> ComposeItemHolder.create(parent, matchWidth = matchParent)
            1 -> ComposeItemHolder.create(parent, matchWidth = true)

            2, 3 -> ComposeItemHolder.create(parent, matchWidth = true, matchHeight = true)

            else -> throw IllegalArgumentException()
        }

    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (type) {
            0, 1 -> bindComposeViewHolder(holder as ComposeItemHolder, position)
            2, 3 -> bindPageViewHolder(holder as ComposeItemHolder, position)
        }
    }

    private fun bindComposeViewHolder(holder: ComposeItemHolder, position: Int) {
        setAnimation(activity, holder.itemView)
        val media = mediaList?.getOrNull(position) ?: return
        if (!media.isSkeleton) {
            val density = activity.resources.displayMetrics.density
            val (width, height) = if (type == 0) 102 to 154 else 108 to 160
            preloadMediaCover(activity, media, (width * density).roundToInt(), (height * density).roundToInt())
        }
        holder.show {
            if (type == 0) {
                MediaCompactCard(media, activity, fav = fav, isOtherUser = isOtherUser, showCalendarStreams = showCalendarStreams)
            } else {
                MediaLargeCard(media, activity, isOtherUser = isOtherUser)
            }
        }
        if (type == 1) handleInfiniteScroll(position)
    }

    private fun bindPageViewHolder(holder: ComposeItemHolder, position: Int) {
        val media = mediaList?.getOrNull(position) ?: return
        val (label, count) = totals(activity, media)
        holder.show {
            val onClick: (ImageView?) -> Unit = { cover ->
                if (!media.isSkeleton) {
                    openMediaDetails(activity, media, cover)
                }
            }
            val onLong = { longClicked(holder.bindingAdapterPosition); Unit }
            if (type == 2) MediaPageCard(media, label, count, onClick, onLong)
            else MediaPageSmallCard(media, label, count, onClick, onLong)
        }
        handleInfiniteScroll(position)
    }

    private fun formatScore(media: Media): String {
        val score = if (media.userScore == 0) media.meanScore ?: 0 else media.userScore
        return (score / 10.0).toString()
    }

    private fun getScoreBackgroundRes(media: Media): Int {
        return if (media.userScore != 0) R.drawable.item_user_score else R.drawable.item_score
    }

    private fun resolveTotalMangaChapters(media: Media): Int? {
        if (media.manga == null) return null
        val serviceOrMapper = media.manga.totalChapters ?: IdMapper.getCachedChapters(media)
        val extLatest = PrefManager.getNullableCustomVal("Selected-${media.id}", null, Selected::class.java)
            ?.latest
            ?.toInt()
            ?.takeIf { it > 0 }
        return when {
            extLatest != null && serviceOrMapper != null -> maxOf(extLatest, serviceOrMapper)
            extLatest != null -> extLatest
            else -> serviceOrMapper
        }
    }

    private fun formatAnimeEpisodes(media: Media): String {
        val anime = media.anime ?: return "??"
        val total = (anime.totalEpisodes ?: "??").toString()
        return if (anime.nextAiringEpisode != null) {
            "${anime.nextAiringEpisode} / $total"
        } else {
            total
        }
    }

    private fun formatMangaChapters(media: Media): String {
        if (media.manga == null) return "??"
        return (resolveTotalMangaChapters(media) ?: "??").toString()
    }

    /** The "episodes" / "chapters" label and the count shown under a carousel page. */
    private fun totals(context: Context, media: Media): Pair<String, String> {
        if (media.anime != null) {
            val isPlural = (media.anime.totalEpisodes ?: 0) != 1
            return " " + context.getString(if (isPlural) R.string.episode_plural else R.string.episode_singular) to formatAnimeEpisodes(media)
        } else if (media.manga != null) {
            val resolved = resolveTotalMangaChapters(media)
            val isPlural = (resolved ?: 0) != 1
            return " " + context.getString(if (isPlural) R.string.chapter_plural else R.string.chapter_singular) to (resolved ?: "??").toString()
        }
        return "" to ""
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun handleInfiniteScroll(position: Int) {
        if (mediaList != null && position == mediaList.size - 2 && viewPager != null) {
            viewPager.post {
                val start = mediaList.size
                mediaList.addAll(mediaList)
                val count = mediaList.size - start
                notifyItemRangeInserted(start, count)
            }
        }
    }

    override fun getItemCount() = mediaList!!.size

    override fun getItemViewType(position: Int): Int {
        return type
    }

    fun randomOptionClick() {
        val media = if (!mediaList.isNullOrEmpty()) {
            mediaList.random()
        } else {
            null
        }
        media?.let {
            val index = mediaList?.indexOf(it) ?: -1
            clicked(index, null)
        }
    }

    fun clicked(position: Int, itemCompactImage: ImageView?, bitmap: Bitmap? = null) {
        if ((mediaList?.size ?: 0) > position && position != -1) {
            val media = mediaList?.get(position) ?: return
            if (media.isSkeleton) return
            if (bitmap != null) MediaSingleton.bitmap = bitmap
            ContextCompat.startActivity(
                activity,
                Intent(activity, MediaDetailsActivity::class.java).putExtra(
                    "media",
                    media as Serializable
                ),
                if (itemCompactImage != null) {
                    ActivityOptionsCompat.makeSceneTransitionAnimation(
                        activity,
                        itemCompactImage,
                        ViewCompat.getTransitionName(itemCompactImage)!!
                    ).toBundle()
                } else {
                    null
                }
            )
        }
    }


    fun longClicked(position: Int): Boolean {
        if (isOtherUser) return false
        if ((mediaList?.size ?: 0) > position && position != -1) {
            val media = mediaList?.get(position) ?: return false
            if (media.isSkeleton) return false
            if (activity.supportFragmentManager.findFragmentByTag("list") == null) {
                MediaListDialogSmallFragment.newInstance(media)
                    .show(activity.supportFragmentManager, "list")
                return true
            }
        }
        return false
    }

    fun getBitmapFromImageView(imageView: ImageView): Bitmap? {
        val drawable = imageView.drawable ?: return null

        // If the drawable is a BitmapDrawable, then just get the bitmap
        if (drawable is BitmapDrawable) {
            return drawable.bitmap
        }

        val width = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else imageView.width
        val height = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else imageView.height
        if (width <= 0 || height <= 0) return null

        val bitmap = try {
            Bitmap.createBitmap(
                width,
                height,
                Bitmap.Config.ARGB_8888
            )
        } catch (_: Exception) {
            return null
        }

        // Draw the drawable onto the bitmap
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)

        return bitmap
    }

    fun resizeBitmap(source: Bitmap?, maxDimension: Int): Bitmap? {
        if (source == null) return null
        val width = source.width
        val height = source.height
        val newWidth: Int
        val newHeight: Int

        if (width > height) {
            newWidth = maxDimension
            newHeight = (height * (maxDimension.toFloat() / width)).toInt()
        } else {
            newHeight = maxDimension
            newWidth = (width * (maxDimension.toFloat() / height)).toInt()
        }

        return Bitmap.createScaledBitmap(source, newWidth, newHeight, true)
    }

}
