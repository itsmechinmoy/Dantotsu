package ani.dantotsu.profile.notification

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Notification
import ani.dantotsu.notifications.comment.CommentStore
import ani.dantotsu.notifications.subscription.SubscriptionStore
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ani.dantotsu.connections.anilist.api.NotificationType as AnilistNotificationType

/** Loading flags the notification list screen renders. */
data class NotificationListState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    val empty: Boolean = false,
)

/**
 * Owns the paging, filtering and unread-count reset for one notification tab, so the list survives
 * configuration changes instead of being refetched by the fragment.
 */
class NotificationViewModel : ViewModel() {
    private var type: NotificationType = NotificationType.USER
    private var notificationId = -1
    private var started = false
    private var currentPage = 1
    private var hasNextPage = false

    private val _state = MutableStateFlow(NotificationListState())
    val state: StateFlow<NotificationListState> = _state.asStateFlow()

    private val _items = MutableStateFlow<List<Notification>>(emptyList())
    val items: StateFlow<List<Notification>> = _items.asStateFlow()

    /** Starts loading the first page; later calls (e.g. after a rotation) are ignored. */
    fun start(type: NotificationType, id: Int, onCountReset: () -> Unit = {}) {
        if (started) return
        started = true
        this.type = type
        this.notificationId = id
        viewModelScope.launch {
            loadPage()
            if (resetCountIfNeeded()) onCountReset()
            _state.update { it.copy(loading = false) }
        }
    }

    fun refresh(onCountReset: () -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(refreshing = true, empty = false) }
            _items.value = emptyList()
            currentPage = 1
            if (resetCountIfNeeded()) onCountReset()
            loadPage()
            _state.update { it.copy(refreshing = false) }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (!hasNextPage || s.loadingMore || s.loading) return
        viewModelScope.launch {
            _state.update { it.copy(loadingMore = true) }
            loadPage()
            _state.update { it.copy(loadingMore = false) }
        }
    }

    /** Zeroes the unread counter for this tab; returns whether there was a counter to reset. */
    fun resetCountIfNeeded(): Boolean {
        val pref = when (type) {
            NotificationType.USER -> PrefName.UnreadUserNotifications
            NotificationType.MEDIA -> PrefName.UnreadMediaNotifications
            NotificationType.SUBSCRIPTION -> PrefName.UnreadSubscriptionNotifications
            NotificationType.COMMENT -> PrefName.UnreadCommentNotifications
            NotificationType.ONE -> return false
        }
        PrefManager.setVal(pref, 0)
        return true
    }

    private suspend fun loadPage() {
        val list = when (type) {
            NotificationType.ONE -> filtered(false) { it.id == notificationId }
            NotificationType.MEDIA -> filtered(type = true) {
                it.media != null || it.notificationType == AnilistNotificationType.MEDIA_DELETION.value
            }
            NotificationType.USER -> filtered {
                it.media == null && it.notificationType != AnilistNotificationType.RELATED_MEDIA_ADDITION.value
            }
            NotificationType.SUBSCRIPTION -> subscriptions()
            NotificationType.COMMENT -> comments()
        }
        _items.update { it + list }
        _state.update { it.copy(empty = _items.value.isEmpty()) }
    }

    private suspend fun filtered(
        reset: Boolean = true,
        type: Boolean? = null,
        filter: (Notification) -> Boolean,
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

    private fun subscriptions(): List<Notification> {
        val list = PrefManager.getNullableVal<List<SubscriptionStore>>(
            PrefName.SubscriptionNotificationStore,
            null,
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
                    banner = it.banner ?: it.image,
                )
            }
    }

    private fun comments(): List<Notification> {
        val list = PrefManager.getNullableVal<List<CommentStore>>(
            PrefName.CommentNotificationStore,
            null,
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
}
