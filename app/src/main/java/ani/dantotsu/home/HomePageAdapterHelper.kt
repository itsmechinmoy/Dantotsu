package ani.dantotsu.home

import android.content.Context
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
import ani.dantotsu.databinding.LayoutTrendingBinding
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

    fun initMediaRow(
        adaptor: MediaAdaptor,
        recyclerView: RecyclerView,
        progress: View,
        title: View,
        more: View,
        string: String,
        media: MutableList<Media>
    ) {
        progress.visibility = View.GONE
        recyclerView.setHasFixedSize(true)
        val llm = LinearLayoutManager(
            recyclerView.context,
            LinearLayoutManager.HORIZONTAL,
            false
        ).apply {
            initialPrefetchItemCount = 4
        }
        recyclerView.layoutManager = llm
        recyclerView.adapter = adaptor
        more.setOnClickListener {
            MediaListViewActivity.passedMedia = media.toCollection(ArrayList())
            ContextCompat.startActivity(
                it.context, Intent(it.context, MediaListViewActivity::class.java)
                    .putExtra("title", string),
                null
            )
        }
        recyclerView.visibility = View.VISIBLE
        title.visibility = View.VISIBLE
        more.visibility = View.VISIBLE
        title.startAnimation(setSlideUp())
        more.startAnimation(setSlideUp())
        recyclerView.layoutAnimation =
            LayoutAnimationController(setSlideIn(), 0.25f)
    }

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
            progressAdaptor.bar?.visibility = View.VISIBLE
        } else {
            if (!PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
                snackStringFn(joblessMessage)
            }
            progressAdaptor.bar?.visibility = View.GONE
        }
    }

    fun currentServiceAvatar(): String? = when (MediaServiceType.current()) {
        MediaServiceType.ANILIST -> Anilist.avatar
        MediaServiceType.MAL -> MAL.avatar
        MediaServiceType.MANGABAKA -> MangaBaka.avatar
        MediaServiceType.COMICK -> Comick.avatar
    }

    fun isCurrentServiceLoggedIn(): Boolean = when (MediaServiceType.current()) {
        MediaServiceType.ANILIST -> Anilist.token != null
        MediaServiceType.MAL -> MAL.token != null
        MediaServiceType.MANGABAKA -> MangaBaka.token != null
        MediaServiceType.COMICK -> Comick.token != null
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
            MediaServiceType.MAL -> {
                val malUsername = MAL.username
                if (!malUsername.isNullOrBlank()) {
                    openLinkInCustomTab("https://myanimelist.net/profile/$malUsername")
                } else {
                    toast(context.getString(R.string.login))
                }
            }
            MediaServiceType.MANGABAKA -> {
                val uid = MangaBaka.userId
                if (!uid.isNullOrBlank()) {
                    openLinkInCustomTab("https://mangabaka.org/u/$uid")
                } else {
                    toast(context.getString(R.string.login))
                }
            }
            MediaServiceType.COMICK -> {
                val username = Comick.username
                if (!username.isNullOrBlank()) {
                    openLinkInCustomTab(context.getString(R.string.comick_link, username))
                } else {
                    toast(context.getString(R.string.login))
                }
            }
        }
    }

    fun updateTrendingAvatar(trendingBinding: LayoutTrendingBinding, isReady: Boolean) {
        bindServiceAvatar(trendingBinding.userAvatar, isReady)
    }

    fun updateTrendingNotificationCount(trendingBinding: LayoutTrendingBinding) {
        trendingBinding.notificationCount.isVisible =
            MediaServiceType.current() == MediaServiceType.ANILIST &&
                Anilist.unreadNotificationCount > 0 &&
                PrefManager.getVal<Boolean>(PrefName.ShowNotificationRedDot) == true
        trendingBinding.notificationCount.text = Anilist.unreadNotificationCount.toString()
    }
}
