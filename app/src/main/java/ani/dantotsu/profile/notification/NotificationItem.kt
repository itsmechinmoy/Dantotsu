package ani.dantotsu.profile.notification

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.ui.components.ComposeGroupieItem
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Notification
import ani.dantotsu.connections.anilist.api.NotificationType
import ani.dantotsu.notifications.comment.CommentStore
import ani.dantotsu.notifications.subscription.SubscriptionStore
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationClickType
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.COMMENT
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.SUBSCRIPTION
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import ani.dantotsu.util.customAlertDialog
import com.xwray.groupie.GroupieAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class)
class NotificationItem(
    private val notification: Notification,
    val type: NotificationFragment.Companion.NotificationType,
    val parentAdapter: GroupieAdapter,
    val clickCallback: (Int, Int?, NotificationClickType) -> Unit,
) : ComposeGroupieItem() {

    private class Look(
        val user: Boolean,
        val comment: Boolean = false,
        val coverUrl: String? = null,
        val bannerUrl: String? = null,
        val hideCover: Boolean = false,
        val onCover: (() -> Unit)? = null,
        val onBanner: (() -> Unit)? = null,
    )

    private fun look(t: NotificationType): Look {
        val n = notification
        val userBanner = n.user?.bannerImage ?: n.user?.avatar?.medium
        val mediaBanner = n.media?.bannerImage ?: n.media?.coverImage?.large
        val userClick = { clickCallback(n.user?.id ?: 0, null, NotificationClickType.USER) }
        val activityClick = { clickCallback(n.activityId ?: 0, null, NotificationClickType.ACTIVITY) }
        val threadClick = { clickCallback(n.thread?.id ?: n.threadId ?: 0, n.commentId, NotificationClickType.THREAD) }
        val mediaClick = { clickCallback(n.media?.id ?: 0, null, NotificationClickType.MEDIA) }
        fun userLook(banner: () -> Unit) = Look(true, coverUrl = n.user?.avatar?.large, bannerUrl = userBanner, onCover = userClick, onBanner = banner)
        fun mediaLook() = Look(false, coverUrl = n.media?.coverImage?.large, bannerUrl = mediaBanner, onBanner = mediaClick)
        return when (t) {
            NotificationType.ACTIVITY_MESSAGE, NotificationType.ACTIVITY_REPLY, NotificationType.ACTIVITY_MENTION,
            NotificationType.ACTIVITY_LIKE, NotificationType.ACTIVITY_REPLY_LIKE,
            NotificationType.ACTIVITY_REPLY_SUBSCRIBED -> userLook(activityClick)

            NotificationType.THREAD_COMMENT_MENTION, NotificationType.THREAD_SUBSCRIBED,
            NotificationType.THREAD_COMMENT_REPLY, NotificationType.THREAD_LIKE,
            NotificationType.THREAD_COMMENT_LIKE -> userLook(threadClick)

            NotificationType.FOLLOWING, NotificationType.FOLLOW_REQUEST_ACCEPTED, NotificationType.FOLLOW_REQUEST -> {
                val target = n.user?.id ?: n.userId ?: 0
                val click = { clickCallback(target, null, NotificationClickType.USER) }
                Look(true, coverUrl = n.user?.avatar?.large, bannerUrl = userBanner, onCover = click, onBanner = click)
            }

            NotificationType.AIRING, NotificationType.RELATED_MEDIA_ADDITION,
            NotificationType.MEDIA_DATA_CHANGE, NotificationType.MEDIA_MERGE -> mediaLook()

            NotificationType.MEDIA_DELETION -> Look(false, hideCover = true, bannerUrl = mediaBanner)

            NotificationType.COMMENT_REPLY, NotificationType.COMMENT_WARNING -> Look(
                true, comment = true, bannerUrl = userBanner,
                onBanner = if (n.commentId != null && n.mediaId != null) {
                    { clickCallback(n.mediaId, n.commentId, NotificationClickType.COMMENT) }
                } else null,
            )

            NotificationType.DANTOTSU_UPDATE -> Look(true, comment = false, coverUrl = n.user?.avatar?.large, bannerUrl = userBanner)

            NotificationType.SUBSCRIPTION -> {
                val click = { clickCallback(n.mediaId ?: 0, null, NotificationClickType.MEDIA) }
                Look(false, coverUrl = n.image, bannerUrl = n.banner, onCover = click, onBanner = click)
            }

            NotificationType.MEDIA_SUBMISSION_UPDATE, NotificationType.STAFF_SUBMISSION_UPDATE,
            NotificationType.CHARACTER_SUBMISSION_UPDATE -> Look(false, coverUrl = n.media?.coverImage?.large, bannerUrl = mediaBanner)
        }
    }

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val notificationType = NotificationType.entries.find { it.value == notification.notificationType } ?: NotificationType.FOLLOWING
        val look = remember { look(notificationType) }
        var text by remember { mutableStateOf(ActivityItemBuilder.getContent(notification)) }
        var pending by remember { mutableStateOf(notificationType == NotificationType.FOLLOW_REQUEST && notification.pending != false && (notification.user?.id ?: notification.userId ?: 0) > 0) }
        var busy by rememberSaveable { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().padding(horizontal = Dp(8f), vertical = Dp(6f))) {
            NotificationCard(look, text, notificationType) { dialog(context, scope) }
            if (pending) {
                FollowRequestButtons(busy) { approve ->
                    busy = true
                    decideFollowRequest(scope, approve) { done, newText ->
                        if (done) { pending = false; text = newText!! } else busy = false
                    }
                }
            }
        }
    }

    private fun decideFollowRequest(scope: kotlinx.coroutines.CoroutineScope, approve: Boolean, onResult: (Boolean, String?) -> Unit) {
        scope.launch(Dispatchers.IO) {
            val targetUserId = notification.user?.id ?: notification.userId ?: 0
            val res = if (approve) Anilist.mutation.approveFollowRequest(targetUserId) else Anilist.mutation.declineFollowRequest(targetUserId)
            withContext(Dispatchers.Main) {
                if (res != null) {
                    val name = notification.user?.name ?: "User"
                    onResult(true, if (approve) "$name is now following you" else "Declined $name's follow request")
                    snackString(R.string.success)
                } else {
                    onResult(false, null)
                    snackString(R.string.error)
                }
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun NotificationCard(look: Look, text: String, type: NotificationType, onLongPress: () -> Unit) {
        val height = if (look.user) Dp(90f) else Dp(153f)
        Box(
            Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(Dp(24f))).combinedClickable(
                onClick = { look.onBanner?.invoke() },
                onLongClick = onLongPress,
            ),
        ) {
            NetworkImage(look.bannerUrl, Modifier.fillMaxSize().alpha(0.5f))
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent))))
            Row(Modifier.fillMaxSize().padding(horizontal = Dp(16f)), verticalAlignment = Alignment.CenterVertically) {
                if (!look.hideCover) NotificationCover(look, onLongPress)
                Column(Modifier.weight(1f).padding(start = Dp(12f), end = Dp(32f))) {
                    Text(text, color = Color.White, fontSize = 13.sp, maxLines = if (look.user) 3 else 5, overflow = TextOverflow.Ellipsis)
                    Text(ActivityItemBuilder.getDateTime(notification.createdAt), color = Color.White, fontSize = 11.sp, modifier = Modifier.alpha(0.7f))
                }
            }
            Icon(
                painterResource(getNotificationTypeIcon(type)), null, tint = Color.White,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = Dp(if (look.user) 8f else 16f), end = Dp(if (look.user) 12f else 16f)).size(Dp(24f)),
            )
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun NotificationCover(look: Look, onLongPress: () -> Unit) {
        if (look.user) {
            Box(Modifier.size(Dp(64f)).clip(CircleShape).combinedClickable(onClick = { look.onCover?.invoke() }, onLongClick = onLongPress)) {
                if (look.comment) {
                    Icon(painterResource(R.drawable.ic_dantotsu_round), null, tint = Color.Unspecified, modifier = Modifier.fillMaxSize())
                } else {
                    NetworkImage(look.coverUrl, Modifier.fillMaxSize())
                }
            }
        } else {
            Box(Modifier.size(width = Dp(88f), height = Dp(128f)).clip(RoundedCornerShape(Dp(16f))).combinedClickable(onClick = { look.onCover?.invoke() ?: look.onBanner?.invoke() }, onLongClick = onLongPress)) {
                NetworkImage(look.coverUrl, Modifier.fillMaxSize())
            }
        }
    }

    @Composable
    private fun FollowRequestButtons(busy: Boolean, onDecide: (approve: Boolean) -> Unit) {
        val context = LocalContext.current
        Row(Modifier.fillMaxWidth().padding(top = Dp(4f)), horizontalArrangement = Arrangement.spacedBy(Dp(8f))) {
            Button({ onDecide(true) }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(context.getString(R.string.accept)) }
            OutlinedButton({ onDecide(false) }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(context.getString(R.string.decline)) }
        }
    }

    private fun dialog(context: android.content.Context, scope: kotlinx.coroutines.CoroutineScope?) {
        val notificationType = NotificationType.entries.find { it.value == notification.notificationType } ?: return
        val canDeleteLocal = type == COMMENT || type == SUBSCRIPTION
        val canUnsubscribeActivity =
            notificationType == NotificationType.ACTIVITY_REPLY_SUBSCRIBED && notification.activityId != null

        if (!canDeleteLocal && !canUnsubscribeActivity) return

        context.customAlertDialog().apply {
            if (canDeleteLocal) {
                setPosButton(R.string.yes) {
                    handleLocalNotificationDelete()
                }
            }
                        if (canUnsubscribeActivity) {
                val unsubscribeAction = {
                    val activityId = notification.activityId
                    if (activityId == null) {
                        snackString(context.getString(R.string.activity_unsubscribe_failed))
                    } else {
                        if (scope == null) {
                            snackString(context.getString(R.string.activity_unsubscribe_unavailable))
                        } else {
                            scope.launch(Dispatchers.IO) {
                                val success = runCatching {
                                    Anilist.mutation.toggleActivitySubscription(
                                        activityId,
                                        false
                                    )
                                }.onFailure {
                                    Logger.log("Failed to unsubscribe from activity: ${it.message}")
                                }.getOrDefault(false)
                                withContext(Dispatchers.Main) {
                                    if (success) {
                                        snackString(context.getString(R.string.activity_unsubscribed))
                                    } else {
                                        snackString(context.getString(R.string.activity_unsubscribe_failed))
                                    }
                                }
                            }
                        }
                    }
                }
                if (canDeleteLocal) {
                    setNeutralButton(R.string.unsubscribe) { unsubscribeAction() }
                } else {
                    setPosButton(R.string.unsubscribe) { unsubscribeAction() }
                }
            }
            setNegButton(R.string.no)
            show()
        }

    }

    private fun getNotificationTypeIcon(notificationType: NotificationType): Int {
        return when (notificationType) {
            NotificationType.ACTIVITY_LIKE,
            NotificationType.ACTIVITY_REPLY_LIKE,
            NotificationType.THREAD_LIKE,
            NotificationType.THREAD_COMMENT_LIKE -> R.drawable.ic_round_favorite_24

            NotificationType.ACTIVITY_REPLY,
            NotificationType.THREAD_COMMENT_REPLY,
            NotificationType.COMMENT_REPLY -> R.drawable.ic_round_reply_24

            NotificationType.ACTIVITY_MESSAGE -> R.drawable.ic_round_remove_red_eye_24

            NotificationType.FOLLOWING,
            NotificationType.FOLLOW_REQUEST,
            NotificationType.FOLLOW_REQUEST_ACCEPTED -> R.drawable.ic_round_person_24
            
            NotificationType.ACTIVITY_MENTION,
            NotificationType.THREAD_COMMENT_MENTION -> R.drawable.ic_round_comment_24

            NotificationType.AIRING,
            NotificationType.SUBSCRIPTION,
            NotificationType.THREAD_SUBSCRIBED,
            NotificationType.ACTIVITY_REPLY_SUBSCRIBED -> R.drawable.ic_round_notifications_active_24

            NotificationType.RELATED_MEDIA_ADDITION -> R.drawable.ic_round_play_arrow_24

            NotificationType.MEDIA_DATA_CHANGE,
            NotificationType.MEDIA_MERGE,
            NotificationType.MEDIA_SUBMISSION_UPDATE,
            NotificationType.STAFF_SUBMISSION_UPDATE,
            NotificationType.CHARACTER_SUBMISSION_UPDATE -> R.drawable.ic_round_notifications_none_24

            NotificationType.MEDIA_DELETION -> R.drawable.ic_round_delete_24

            NotificationType.COMMENT_WARNING -> R.drawable.ic_round_notifications_active_24

            NotificationType.DANTOTSU_UPDATE -> R.drawable.ic_round_notifications_active_24
        }
    }

    private fun handleLocalNotificationDelete() {
        if (type == COMMENT) {
            val list = PrefManager.getNullableVal<List<CommentStore>>(
                PrefName.CommentNotificationStore,
                null
            ) ?: listOf()
            val newList = list.filter { it.commentId != notification.commentId }
            PrefManager.setVal(PrefName.CommentNotificationStore, newList)
            parentAdapter.remove(this@NotificationItem)
        } else if (type == SUBSCRIPTION) {
            val list = PrefManager.getNullableVal<List<SubscriptionStore>>(
                PrefName.SubscriptionNotificationStore,
                null
            ) ?: listOf()
            val newList = list.filter { (it.time / 1000L).toInt() != notification.createdAt }
            PrefManager.setVal(PrefName.SubscriptionNotificationStore, newList)
            parentAdapter.remove(this@NotificationItem)
        }
    }

}
