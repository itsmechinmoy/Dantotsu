package ani.dantotsu.home

import android.content.Context
import ani.dantotsu.ui.adaptive.screenLayout
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ConcatAdapter
import android.content.Intent
import android.view.View
import android.view.animation.LayoutAnimationController
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.comick.Comick
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.loadImage
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaAdaptor
import ani.dantotsu.media.MediaListViewActivity
import ani.dantotsu.media.ProgressAdapter
import ani.dantotsu.openLinkInCustomTab
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.setSlideIn
import ani.dantotsu.setSlideUp
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import com.bumptech.glide.Glide

object HomePageAdapterHelper {
    /**
     * The Anime and Manga tabs: the header across the top, then the popular list. On TVs and tablets
     * that list is a grid of wide cards instead of one card per line, so a wide screen is filled.
     */
    fun pageLayout(context: Context, adapter: ConcatAdapter): LinearLayoutManager {
        if (!context.screenLayout().isBigScreen) return LinearLayoutManager(context)
        val widthDp = context.resources.configuration.screenWidthDp
        val columns = (widthDp / BIG_CARD_WIDTH_DP).coerceAtLeast(2)
        return GridLayoutManager(context, columns).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                // the first adapter is the header and the last the loading row; both take the whole width
                override fun getSpanSize(position: Int): Int {
                    val last = adapter.itemCount - 1
                    return if (position == 0 || position == last) columns else 1
                }
            }
        }
    }

    private const val BIG_CARD_WIDTH_DP = 400


    fun handlePopularResults(
        it: AniMangaSearchResults,
        aniMangaSearchResults: AniMangaSearchResults,
        popularAdaptor: MediaAdaptor,
        progressAdaptor: ProgressAdapter,
        oldIncludeList: Boolean,
        onUpdateOldIncludeList: (Boolean) -> Unit,
        snackStringFn: (String) -> Unit,
        joblessMessage: String
    ) {
        if (it.page <= 1 || oldIncludeList != (it.onList != false)) {
            aniMangaSearchResults.results.clear()
            aniMangaSearchResults.results.addAll(it.results)
            popularAdaptor.notifyDataSetChanged()
            onUpdateOldIncludeList(it.onList ?: true)
        } else {
            val prev = aniMangaSearchResults.results.size
            aniMangaSearchResults.results.addAll(it.results)
            popularAdaptor.notifyItemRangeInserted(prev, it.results.size)
        }
        aniMangaSearchResults.onList = it.onList
        aniMangaSearchResults.hasNextPage = it.hasNextPage
        aniMangaSearchResults.page = it.page
        if (it.hasNextPage) {
            progressAdaptor.loading = true
        } else {
            if (!PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
                snackStringFn(joblessMessage)
            }
            progressAdaptor.loading = false
        }
    }

    fun currentServiceAvatar(): String? = when (MediaServiceType.current()) {
        MediaServiceType.ANILIST -> Anilist.avatar
        MediaServiceType.MAL -> MAL.avatar
        MediaServiceType.MANGABAKA -> MangaBaka.avatar
        MediaServiceType.COMICK -> Comick.avatar
        MediaServiceType.EXTENSIONS -> null
    }

    fun isCurrentServiceLoggedIn(): Boolean = when (MediaServiceType.current()) {
        MediaServiceType.ANILIST -> Anilist.token != null
        MediaServiceType.MAL -> MAL.token != null
        MediaServiceType.MANGABAKA -> MangaBaka.token != null
        MediaServiceType.COMICK -> Comick.token != null
        MediaServiceType.EXTENSIONS -> true
    }

    fun bindServiceAvatar(imageView: ImageView, isReady: Boolean = true) {
        val avatarUrl = currentServiceAvatar()
        if (!avatarUrl.isNullOrBlank() && isReady) {
            imageView.imageTintList = null
            imageView.scaleType = ImageView.ScaleType.CENTER_CROP
            imageView.loadImage(avatarUrl)
        } else {
            Glide.with(imageView.context).clear(imageView)
            imageView.imageTintList = null
            imageView.scaleType = ImageView.ScaleType.CENTER
            imageView.setImageResource(R.drawable.ic_round_settings_24)
        }
    }

    fun openCurrentServiceProfile(context: Context) {
        when (MediaServiceType.current()) {
            MediaServiceType.ANILIST -> {
                if (Anilist.userid != null) {
                    ContextCompat.startActivity(
                        context,
                        Intent(context, ProfileActivity::class.java)
                            .putExtra("userId", Anilist.userid),
                        null
                    )
                } else {
                    toast(context.getString(R.string.login))
                }
            }
            // MAL, MangaBaka and Comick open the native profile built from their own data.
            MediaServiceType.MAL, MediaServiceType.MANGABAKA, MediaServiceType.COMICK -> {
                val service = MediaServiceType.current()
                val loggedIn = when (service) {
                    MediaServiceType.MAL -> !MAL.username.isNullOrBlank()
                    MediaServiceType.MANGABAKA -> MangaBaka.token != null
                    else -> Comick.token != null
                }
                if (loggedIn) {
                    ContextCompat.startActivity(
                        context,
                        Intent(context, ani.dantotsu.profile.service.ServiceProfileActivity::class.java)
                            .putExtra(ani.dantotsu.profile.service.ServiceProfileActivity.EXTRA_SERVICE, service.id),
                        null
                    )
                } else {
                    toast(context.getString(R.string.login))
                }
            }
            MediaServiceType.EXTENSIONS -> {
                ContextCompat.startActivity(
                    context,
                    Intent(context, ani.dantotsu.settings.ExtensionsActivity::class.java),
                    null
                )
            }
        }
    }
}
