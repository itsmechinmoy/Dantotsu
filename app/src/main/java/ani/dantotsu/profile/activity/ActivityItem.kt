package ani.dantotsu.profile.activity

import com.xwray.groupie.GroupieViewHolder
import ani.dantotsu.setAnimation
import ani.dantotsu.blurImage
import ani.dantotsu.ui.theme.PoppinsFamily
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.layout.wrapContentHeight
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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

    override fun bind(viewHolder: GroupieViewHolder, position: Int) {
        super.bind(viewHolder, position)
        setAnimation(viewHolder.itemView.context, viewHolder.itemView)
    }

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
        val userList = remember { likedUsers() }
        val rawText = rawTextOf()
        val (html, previews) = rememberLinkedHtml(rawText)

        // old item_activity: header row, content, action row, then (list activities) the banner card
        Column(Modifier.fillMaxWidth().padding(top = 12.dp).background(MaterialTheme.colorScheme.surface)) {
            ActivityHeader(
                avatar, name, ownerId, isMessage && activity.isPrivate == true, tint,
                liked, likeCount, userList, scope, context,
            ) { isLiked, count -> liked = isLiked; likeCount = count }
            if (!isList) TextActivityBody(context, html, previews)
            OwnerActions(
                context, scope, isMessage, pinned, subscribed,
                onPinned = { pinned = it }, onSubscribed = { subscribed = it },
            )
            if (isList) ListActivityBody(ownerId)
        }
    }

    private fun likedUsers(): ArrayList<User> = ArrayList<User>().also { list ->
        activity.likes?.forEach { i ->
            list.add(User(i.id, i.name.toString(), i.avatar?.medium, i.bannerImage, isFollowing = i.isFollowing, isFollower = i.isFollower))
        }
    }

    private fun rawTextOf(): String = when (activity.typename) {
        "TextActivity" -> activity.text ?: ""
        "MessageActivity" -> activity.message ?: ""
        else -> ""
    }

    /** Html for the activity body plus the media previews resolved from any AniList links in it. */
    @Composable
    private fun rememberLinkedHtml(rawText: String): Pair<String, List<Media>> {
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
        return html to previews
    }

    private fun semi(size: Int) = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = size.sp)

    @Composable
    private fun OwnerActions(
        context: android.content.Context, scope: kotlinx.coroutines.CoroutineScope, isMessage: Boolean,
        pinned: Boolean, subscribed: Boolean, onPinned: (Boolean) -> Unit, onSubscribed: (Boolean) -> Unit,
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 52.dp, top = 4.dp)) {
            if (canDelete()) ActionText(stringResource(R.string.delete), 12) { confirmDelete(context, scope) }
            if (canEdit()) ActionText(stringResource(R.string.edit), 24) { openEditor(context, isMessage) }
            if (activity.userId == Anilist.userid) {
                ActionText(if (pinned) "Unpin" else "Pin", 24) { togglePin(scope, onPinned) }
            }
            if (Anilist.token != null) {
                ActionText(if (subscribed) "Unsubscribe" else "Subscribe", 24) { toggleSubscription(scope, onSubscribed) }
            }
        }
    }

    @Composable
    private fun ActionText(label: String, start: Int, onClick: () -> Unit) {
        Text(
            label, color = MaterialTheme.colorScheme.onBackground, style = semi(12),
            modifier = Modifier.padding(start = start.dp).height(24.dp).alpha(0.6f).clickable(onClick = onClick)
                .wrapContentHeight(Alignment.CenterVertically),
        )
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun ActivityHeader(
        avatar: String?, name: String?, ownerId: Int?, locked: Boolean, tint: Color,
        liked: Boolean, likeCount: Int, userList: ArrayList<User>,
        scope: kotlinx.coroutines.CoroutineScope, context: android.content.Context,
        onLike: (Boolean, Int) -> Unit,
    ) {
        val opp = colorResource(R.color.bg_opp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            NetworkImage(
                avatar,
                Modifier.padding(start = 12.dp).size(42.dp).clip(ani.dantotsu.ui.components.avatarShape()).clickable { clickCallback(ownerId ?: -1, "USER") },
            )
            Row(Modifier.weight(1f).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name ?: "", color = tint, style = semi(15), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 4.dp, ).clickable { clickCallback(ownerId ?: -1, "USER") },
                )
                Text("\u2022", color = tint, style = semi(16), modifier = Modifier.padding(end = 4.dp).alpha(0.6f))
                Text(ActivityItemBuilder.getDateTime(activity.createdAt), color = tint, style = semi(14), modifier = Modifier.padding(end = 4.dp))
                if (locked) Icon(painterResource(R.drawable.ic_round_lock_24), null, tint = tint, modifier = Modifier.size(24.dp).padding(4.dp).alpha(0.6f))
            }
            Column(
                Modifier.padding(end = 12.dp).clickable {
                    RepliesBottomDialog.newInstance(activity.id)
                        .show((context as FragmentActivity).supportFragmentManager, "replies")
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(painterResource(R.drawable.ic_round_comment_24), null, tint = opp, modifier = Modifier.size(18.dp))
                Text(activity.replyCount.toString(), color = tint, style = semi(12))
            }
            Column(
                Modifier.padding(end = 12.dp).combinedClickable(
                    onClick = { toggleLike(scope, onLike) },
                    onLongClick = {
                        UsersDialogFragment().apply {
                            userList(userList)
                            show((context as FragmentActivity).supportFragmentManager, "dialog")
                        }
                    },
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    painterResource(R.drawable.ic_round_favorite_24), null,
                    tint = if (liked) colorResource(R.color.yt_red) else opp, modifier = Modifier.size(18.dp),
                )
                Text(likeCount.toString(), color = tint, style = semi(12))
            }
        }
    }

    @Composable
    private fun ListActivityBody(ownerId: Int?) {
        val cover = activity.media?.coverImage?.large
        val banner = activity.media?.bannerImage
        Box(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(colorResource(R.color.nav_bg))) {
                AndroidView(
                    factory = { ctx -> android.widget.ImageView(ctx).apply { scaleType = android.widget.ImageView.ScaleType.CENTER_CROP } },
                    update = { blurImage(it, banner ?: cover) },
                    // the blurred image draws past its 152 dp without a clip, as on the media and notification cards
                    modifier = Modifier.fillMaxWidth().height(152.dp).clipToBounds(),
                )
                AndroidView(
                    factory = { ctx -> android.widget.ImageView(ctx).apply { setImageResource(R.drawable.linear_gradient_nav) } },
                    modifier = Modifier.fillMaxWidth().height(153.dp).clipToBounds(),
                )
                Box(
                    Modifier.align(Alignment.CenterStart).padding(16.dp).clip(RoundedCornerShape(16.dp))
                        .background(colorResource(R.color.bg_white))
                        .clickable { clickCallback(activity.media?.id ?: -1, "MEDIA") },
                ) {
                    NetworkImage(cover, Modifier.size(width = 108.dp, height = 160.dp))
                }
                Column(Modifier.align(Alignment.BottomStart).padding(start = 128.dp, end = 8.dp, bottom = 8.dp).padding(8.dp)) {
                    Text(
                        activity.media?.title?.userPreferred ?: "", color = MaterialTheme.colorScheme.onBackground,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { clickCallback(activity.media?.id ?: -1, "MEDIA") },
                    )
                    Text(
                        "${activity.user?.name} ${activity.status} ${activity.progress ?: activity.media?.title?.userPreferred}",
                        color = colorResource(R.color.bg_opp), style = semi(14), maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 10.dp).alpha(0.66f),
                    )
                }
            }
        }
    }

    @Composable
    private fun TextActivityBody(context: android.content.Context, html: String, previews: List<Media>) {
        val markwon = remember { buildMarkwon(context, false) }
        val color = MaterialTheme.colorScheme.onBackground.toArgb()
        val bg = MaterialTheme.colorScheme.background.toArgb()
        AndroidView(
            factory = { ctx ->
                android.widget.TextView(ctx).apply {
                    textSize = 12f
                    androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.poppins_semi_bold)?.let { typeface = it }
                    setBackgroundColor(bg)
                }
            },
            update = {
                it.setTextColor(color)
                markwon.setMarkdown(it, html)
            },
            modifier = Modifier.fillMaxWidth().padding(start = 64.dp, end = 16.dp),
        )
        if (previews.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                previews.forEach { media ->
                    AndroidView({ ctx -> AnilistLinkPreviewView(ctx).also { it.setMediaData(media) } }, Modifier.fillMaxWidth())
                }
            }
        }
    }

    private fun toggleLike(scope: kotlinx.coroutines.CoroutineScope, onChanged: (Boolean, Int) -> Unit) {
        scope.launch {
            val res = Anilist.mutation.toggleLike(activity.id, "ACTIVITY")
            withContext(Dispatchers.Main) {
                if (res != null) {
                    activity.likeCount = if (activity.isLiked == true) activity.likeCount?.minus(1) else activity.likeCount?.plus(1)
                    activity.isLiked = !activity.isLiked!!
                    onChanged(activity.isLiked == true, activity.likeCount ?: 0)
                } else {
                    snackString("Failed to like activity")
                }
            }
        }
    }

    private fun togglePin(scope: kotlinx.coroutines.CoroutineScope, onChanged: (Boolean) -> Unit) {
        scope.launch {
            val newPinned = !(activity.isPinned ?: false)
            val success = Anilist.mutation.toggleActivityPin(activity.id, newPinned)
            withContext(Dispatchers.Main) {
                if (success) {
                    activity.isPinned = newPinned
                    onChanged(newPinned)
                    snackString(if (newPinned) "Pinned activity" else "Unpinned activity")
                } else {
                    snackString("Failed to pin/unpin activity")
                }
            }
        }
    }

    private fun toggleSubscription(scope: kotlinx.coroutines.CoroutineScope, onChanged: (Boolean) -> Unit) {
        scope.launch {
            val newSub = !(activity.isSubscribed ?: false)
            val success = Anilist.mutation.toggleActivitySubscription(activity.id, newSub)
            withContext(Dispatchers.Main) {
                if (success) {
                    activity.isSubscribed = newSub
                    onChanged(newSub)
                    snackString(if (newSub) "Subscribed to activity" else "Unsubscribed from activity")
                } else {
                    snackString("Failed to update subscription")
                }
            }
        }
    }

    private fun canEdit() = when (activity.typename) {
        "TextActivity" -> activity.userId == Anilist.userid
        "MessageActivity" -> activity.messenger?.id == Anilist.userid
        else -> false
    }

    private fun canDelete() = activity.userId == Anilist.userid ||
        activity.messenger?.id == Anilist.userid ||
        activity.recipientId == Anilist.userid ||
        activity.recipient?.id == Anilist.userid

    private fun openEditor(context: android.content.Context, isMessage: Boolean) {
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
    }

    private fun confirmDelete(context: android.content.Context, scope: kotlinx.coroutines.CoroutineScope) {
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
    }
}
