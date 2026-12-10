package ani.dantotsu.profile.activity

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.buildMarkwon
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.home.status.AnilistLinkPreviewView
import ani.dantotsu.media.Media
import ani.dantotsu.media.MarkdownText
import ani.dantotsu.profile.User
import ani.dantotsu.profile.UsersDialogFragment
import ani.dantotsu.snackString
import ani.dantotsu.ui.components.ComposeGroupieItem
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.util.ActivityMarkdownCreator
import ani.dantotsu.util.AniMarkdown.Companion.getBasicAniHTML
import ani.dantotsu.util.AnilistLinkParser
import ani.dantotsu.util.customAlertDialog
import com.xwray.groupie.GroupieAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class)
class ActivityItem(
    private val activity: Activity,
    private val parentAdapter: GroupieAdapter,
    val clickCallback: (Int, type: String) -> Unit,
) : ComposeGroupieItem() {

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val host = context as? FragmentActivity
        val scope = host?.lifecycleScope ?: androidx.compose.runtime.rememberCoroutineScope()
        val tint = MaterialTheme.colorScheme.onBackground
        var liked by remember { mutableStateOf(activity.isLiked == true) }
        var likeCount by remember { mutableIntStateOf(activity.likeCount ?: 0) }
        var pinned by remember { mutableStateOf(activity.isPinned == true) }
        var subscribed by remember { mutableStateOf(activity.isSubscribed == true) }
        val isMessage = activity.typename == "MessageActivity"
        val isList = activity.typename == "ListActivity"
        val ownerId = if (isMessage) activity.messengerId else activity.userId
        val name = activity.user?.name ?: activity.messenger?.name
        val avatar = activity.user?.avatar?.medium ?: activity.messenger?.avatar?.medium
        val userList = remember {
            ArrayList<User>().also { list ->
                activity.likes?.forEach { i ->
                    list.add(User(i.id, i.name.toString(), i.avatar?.medium, i.bannerImage, isFollowing = i.isFollowing, isFollower = i.isFollower))
                }
            }
        }

        val rawText = when (activity.typename) {
            "TextActivity" -> activity.text ?: ""
            "MessageActivity" -> activity.message ?: ""
            else -> ""
        }
        val links = remember { if (rawText.isEmpty()) emptyList() else AnilistLinkParser.extractAnilistLinks(rawText) }
        var html by remember {
            mutableStateOf(if (rawText.isEmpty()) "" else AnilistLinkParser.removeAnilistUrlsFromHtml(getBasicAniHTML(rawText)))
        }
        var previews by remember { mutableStateOf<List<Media>>(emptyList()) }
        LaunchedEffect(rawText) {
            if (links.isEmpty()) return@LaunchedEffect
            val mediaList = withContext(Dispatchers.IO) { Anilist.query.getMediaList(links.map { it.id }.distinct()) }
            val map = mediaList?.associateBy { it.id } ?: emptyMap()
            if (map.isNotEmpty()) {
                html = AnilistLinkParser.replaceAnilistUrlsInHtml(
                    getBasicAniHTML(rawText), map.mapValues { (_, m) -> m.userPreferredName }
                )
            }
            previews = links.mapNotNull { map[it.id] }
        }

        Column(Modifier.fillMaxWidth().padding(horizontal = Dp(12f), vertical = Dp(6f))) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NetworkImage(
                    avatar,
                    Modifier.size(Dp(44f)).clip(CircleShape).clickable { clickCallback(ownerId ?: -1, "USER") },
                )
                Column(Modifier.weight(1f).padding(start = Dp(10f))) {
                    Text(
                        name ?: "", color = tint, fontSize = 15.sp,
                        modifier = Modifier.clickable { clickCallback(ownerId ?: -1, "USER") },
                    )
                    Text(ActivityItemBuilder.getDateTime(activity.createdAt), color = tint, fontSize = 11.sp, modifier = Modifier.alpha(0.58f))
                }
                if (isMessage && activity.isPrivate == true) {
                    Icon(painterResource(R.drawable.ic_round_lock_24), null, tint = tint, modifier = Modifier.size(Dp(18f)))
                }
            }
            if (isList) {
                val cover = activity.media?.coverImage?.large
                Box(Modifier.fillMaxWidth().padding(top = Dp(8f)).height(Dp(110f)).clip(RoundedCornerShape(Dp(16f)))) {
                    NetworkImage(activity.media?.bannerImage ?: cover, Modifier.fillMaxSize().alpha(0.5f))
                    Row(Modifier.fillMaxSize().padding(Dp(8f)), verticalAlignment = Alignment.CenterVertically) {
                        NetworkImage(
                            cover,
                            Modifier.size(width = Dp(64f), height = Dp(94f)).clip(RoundedCornerShape(Dp(10f)))
                                .clickable { clickCallback(activity.media?.id ?: -1, "MEDIA") },
                        )
                        Column(Modifier.weight(1f).padding(start = Dp(12f))) {
                            Text(
                                "${activity.user?.name} ${activity.status} ${activity.progress ?: activity.media?.title?.userPreferred}",
                                color = tint, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                activity.media?.title?.userPreferred ?: "", color = MaterialTheme.colorScheme.primary,
                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                                style = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                                modifier = Modifier.clickable { clickCallback(activity.media?.id ?: -1, "MEDIA") },
                            )
                        }
                    }
                }
            } else {
                val markwon = remember { buildMarkwon(context, false) }
                MarkdownText(markwon, html, Modifier.padding(vertical = Dp(6f)))
                previews.forEach { media ->
                    AndroidView({ ctx -> AnilistLinkPreviewView(ctx).also { it.setMediaData(media) } }, Modifier.fillMaxWidth())
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = Dp(4f))) {
                Row(
                    Modifier.combinedClickable(
                        onClick = {
                            scope.launch {
                                val res = Anilist.mutation.toggleLike(activity.id, "ACTIVITY")
                                withContext(Dispatchers.Main) {
                                    if (res != null) {
                                        activity.likeCount = if (activity.isLiked == true) activity.likeCount?.minus(1) else activity.likeCount?.plus(1)
                                        activity.isLiked = !activity.isLiked!!
                                        likeCount = activity.likeCount ?: 0
                                        liked = activity.isLiked == true
                                    } else {
                                        snackString("Failed to like activity")
                                    }
                                }
                            }
                        },
                        onLongClick = {
                            UsersDialogFragment().apply {
                                userList(userList)
                                show((context as FragmentActivity).supportFragmentManager, "dialog")
                            }
                        },
                    ).padding(Dp(4f)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_round_favorite_24), null,
                        tint = if (liked) colorResource(R.color.yt_red) else tint, modifier = Modifier.size(Dp(20f)),
                    )
                    Text(likeCount.toString(), color = tint, fontSize = 13.sp, modifier = Modifier.padding(start = Dp(4f)))
                }
                Row(
                    Modifier.padding(start = Dp(12f)).clickable {
                        RepliesBottomDialog.newInstance(activity.id)
                            .show((context as FragmentActivity).supportFragmentManager, "replies")
                    }.padding(Dp(4f)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.ic_round_comment_24), null, tint = tint, modifier = Modifier.size(Dp(20f)))
                    Text(activity.replyCount.toString(), color = tint, fontSize = 13.sp, modifier = Modifier.padding(start = Dp(4f)))
                }
                Box(Modifier.weight(1f))
                if (activity.userId == Anilist.userid) {
                    Text(
                        if (pinned) "Unpin" else "Pin", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp,
                        modifier = Modifier.clickable {
                            scope.launch {
                                val newPinned = !(activity.isPinned ?: false)
                                val success = Anilist.mutation.toggleActivityPin(activity.id, newPinned)
                                withContext(Dispatchers.Main) {
                                    if (success) {
                                        activity.isPinned = newPinned
                                        pinned = newPinned
                                        snackString(if (newPinned) "Pinned activity" else "Unpinned activity")
                                    } else {
                                        snackString("Failed to pin/unpin activity")
                                    }
                                }
                            }
                        }.padding(Dp(6f)),
                    )
                }
                if (Anilist.token != null) {
                    Text(
                        if (subscribed) "Unsubscribe" else "Subscribe", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp,
                        modifier = Modifier.clickable {
                            scope.launch {
                                val newSub = !(activity.isSubscribed ?: false)
                                val success = Anilist.mutation.toggleActivitySubscription(activity.id, newSub)
                                withContext(Dispatchers.Main) {
                                    if (success) {
                                        activity.isSubscribed = newSub
                                        subscribed = newSub
                                        snackString(if (newSub) "Subscribed to activity" else "Unsubscribed from activity")
                                    } else {
                                        snackString("Failed to update subscription")
                                    }
                                }
                            }
                        }.padding(Dp(6f)),
                    )
                }
                val canEdit = when (activity.typename) {
                    "TextActivity" -> activity.userId == Anilist.userid
                    "MessageActivity" -> activity.messenger?.id == Anilist.userid
                    else -> false
                }
                if (canEdit) {
                    Icon(
                        painterResource(R.drawable.ic_round_edit_note_24), null, tint = tint,
                        modifier = Modifier.size(Dp(32f)).clickable {
                            context.startActivity(
                                Intent(context, ActivityMarkdownCreator::class.java).apply {
                                    if (isMessage) {
                                        putExtra("type", "message")
                                        putExtra("other", activity.message)
                                        putExtra("userId", activity.recipientId)
                                    } else {
                                        putExtra("type", "activity")
                                        putExtra("other", activity.text)
                                    }
                                    putExtra("edit", activity.id)
                                }
                            )
                        }.padding(Dp(4f)),
                    )
                }
                val canDelete = activity.userId == Anilist.userid ||
                    activity.messenger?.id == Anilist.userid ||
                    activity.recipientId == Anilist.userid ||
                    activity.recipient?.id == Anilist.userid
                if (canDelete) {
                    Icon(
                        painterResource(R.drawable.ic_round_delete_24), null, tint = tint,
                        modifier = Modifier.size(Dp(32f)).clickable {
                            context.customAlertDialog().apply {
                                setTitle(R.string.delete)
                                setMessage(context.getString(R.string.delete_activity_confirm))
                                setPosButton(R.string.delete) {
                                    scope.launch {
                                        val res = Anilist.mutation.deleteActivity(activity.id)
                                        withContext(Dispatchers.Main) {
                                            if (res) {
                                                snackString("Deleted activity")
                                                parentAdapter.remove(this@ActivityItem)
                                            } else {
                                                snackString("Failed to delete activity")
                                            }
                                        }
                                    }
                                }
                                setNegButton(R.string.cancel)
                                show()
                            }
                        }.padding(Dp(4f)),
                    )
                }
            }
        }
    }
}
