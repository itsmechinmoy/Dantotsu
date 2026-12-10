package ani.dantotsu.profile.notification

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import ani.dantotsu.ui.components.GroupieList
import ani.dantotsu.ui.theme.DantotsuTheme
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Notification
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.notifications.comment.CommentStore
import ani.dantotsu.notifications.subscription.SubscriptionStore
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.activity.FeedActivity
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.COMMENT
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.MEDIA
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.ONE
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.SUBSCRIPTION
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.USER
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.xwray.groupie.GroupieAdapter
import eu.kanade.tachiyomi.util.system.getSerializableCompat
import kotlinx.coroutines.launch


class NotificationFragment : Fragment() {
    private lateinit var type: NotificationType
    private var getID: Int = -1
    private var loading by mutableStateOf(true)
    private var refreshing by mutableStateOf(false)
    private var loadingMore by mutableStateOf(false)
    private var empty by mutableStateOf(false)
    private var adapter: GroupieAdapter = GroupieAdapter()
    private var currentPage = 1
    private var hasNextPage = false
    private var countResetCallback: ((NotificationType, Boolean) -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = ComposeView(requireContext()).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        arguments?.let {
            getID = it.getInt("id")
            type = it.getSerializableCompat<NotificationType>("type") as NotificationType
        }
        setContent {
            DantotsuTheme {
                GroupieList(
                    adapter = adapter,
                    loading = loading,
                    refreshing = refreshing,
                    loadingMore = loadingMore,
                    emptyText = if (empty) getString(R.string.nothing_here) else null,
                    onRefresh = {
                        viewLifecycleOwner.lifecycleScope.launch {
                            refreshing = true
                            adapter.clear()
                            currentPage = 1
                            empty = false
                            resetCountIfNeeded()
                            getList()
                            refreshing = false
                        }
                    },
                    onLoadMore = {
                        if (hasNextPage && !loadingMore && !loading) {
                            viewLifecycleOwner.lifecycleScope.launch {
                                loadingMore = true
                                getList()
                                loadingMore = false
                            }
                        }
                    },
                )
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch {
            getList()
            resetCountIfNeeded()
            loading = false
        }
    }

    private fun resetCountIfNeeded() {
        if (type == ONE) return

        when (type) {
            USER -> {
                PrefManager.setVal(PrefName.UnreadUserNotifications, 0)
            }
            MEDIA -> {
                PrefManager.setVal(PrefName.UnreadMediaNotifications, 0)
            }
            SUBSCRIPTION -> {
                PrefManager.setVal(PrefName.UnreadSubscriptionNotifications, 0)
            }
            COMMENT -> {
                PrefManager.setVal(PrefName.UnreadCommentNotifications, 0)
            }
            ONE -> {}
        }

        countResetCallback?.invoke(type, true)
    }
    private suspend fun getList() {
        val list = when (type) {
            ONE -> getNotificationsFiltered(false) { it.id == getID }
            MEDIA -> getNotificationsFiltered(type = true) { it.media != null || it.notificationType == ani.dantotsu.connections.anilist.api.NotificationType.MEDIA_DELETION.value }
            USER -> getNotificationsFiltered { it.media == null && it.notificationType != ani.dantotsu.connections.anilist.api.NotificationType.RELATED_MEDIA_ADDITION.value }
            SUBSCRIPTION -> getSubscriptions()
            COMMENT -> getComments()
        }

        
        adapter.addAll(list.map { NotificationItem(it, type, adapter, ::onClick) })
        empty = adapter.itemCount == 0
    }

    private suspend fun getNotificationsFiltered(
        reset: Boolean = true,
        type: Boolean? = null,
        filter: (Notification) -> Boolean
    ): List<Notification> {
        // opened cold from a notification: the saved sign-in isn't loaded yet
        if (Anilist.token == null) Anilist.getSavedToken()
        val userId =
            Anilist.userid ?: PrefManager.getVal<String>(PrefName.AnilistUserId).toIntOrNull() ?: 0
        val res = Anilist.query.getNotifications(userId, currentPage, reset, type)?.data?.page
        currentPage = res?.pageInfo?.currentPage?.plus(1) ?: 1
        hasNextPage = res?.pageInfo?.hasNextPage ?: false
        return res?.notifications?.filter(filter) ?: listOf()
    }

    private fun getSubscriptions(): List<Notification> {
        val list = PrefManager.getNullableVal<List<SubscriptionStore>>(
            PrefName.SubscriptionNotificationStore,
            null
        ) ?: listOf()

        return list
            .sortedByDescending { (it.time / 1000L).toInt() }
            .filter { it.image != null } // to remove old data
            .map {
                Notification(
                    it.type,
                    System.currentTimeMillis().toInt(),
                    commentId = it.mediaId,
                    mediaId = it.mediaId,
                    notificationType = it.type,
                    context = it.title + ": " + it.content,
                    createdAt = (it.time / 1000L).toInt(),
                    image = it.image,
                    banner = it.banner ?: it.image
                )
            }
    }

    private fun getComments(): List<Notification> {
        val list = PrefManager.getNullableVal<List<CommentStore>>(
            PrefName.CommentNotificationStore,
            null
        ) ?: listOf()
        return list
            .sortedByDescending { (it.time / 1000L).toInt() }
            .map {
                Notification(
                    it.type.toString(),
                    System.currentTimeMillis().toInt(),
                    commentId = it.commentId,
                    notificationType = it.type.toString(),
                    mediaId = it.mediaId,
                    context = it.title + "\n" + it.content,
                    createdAt = (it.time / 1000L).toInt(),
                )
            }
    }

    fun onClick(id: Int, optional: Int?, type: NotificationClickType) {
        val intent = when (type) {
            NotificationClickType.USER -> Intent(
                requireContext(),
                ProfileActivity::class.java
            ).apply {
                putExtra("userId", id)
            }

            NotificationClickType.MEDIA -> Intent(
                requireContext(),
                MediaDetailsActivity::class.java
            ).apply {
                putExtra("mediaId", id)
            }

            NotificationClickType.ACTIVITY -> Intent(
                requireContext(),
                FeedActivity::class.java
            ).apply {
                putExtra("activityId", id)
            }

            NotificationClickType.COMMENT -> Intent(
                requireContext(),
                MediaDetailsActivity::class.java
            ).apply {
                putExtra("FRAGMENT_TO_LOAD", "COMMENTS")
                putExtra("mediaId", id)
                putExtra("commentId", optional ?: -1)
            }

            NotificationClickType.THREAD -> Intent(
                requireContext(),
                ani.dantotsu.forum.ThreadViewActivity::class.java
            ).apply {
                putExtra("threadId", id)
            }

            NotificationClickType.UNDEFINED -> null
        }

        intent?.let {
            ContextCompat.startActivity(requireContext(), it, null)
        }
    }
    fun onVisible() {
        resetCountIfNeeded()
    }
    companion object {
        enum class NotificationClickType { USER, MEDIA, ACTIVITY, COMMENT, THREAD, UNDEFINED }
        enum class NotificationType { MEDIA, USER, SUBSCRIPTION, COMMENT, ONE }

        fun newInstance(
            type: NotificationType, 
            id: Int = -1,
            countResetCallback: ((NotificationType, Boolean) -> Unit)? = null
        ): NotificationFragment {
            return NotificationFragment().apply {
                this.countResetCallback = countResetCallback
                arguments = Bundle().apply {
                    putSerializable("type", type)
                    putInt("id", id)
                }
            }
        }
    }

}
