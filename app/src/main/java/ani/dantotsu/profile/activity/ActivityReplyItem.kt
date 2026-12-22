package ani.dantotsu.profile.activity

import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import ani.dantotsu.ui.theme.PoppinsFamily
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.buildMarkwon
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.ActivityReply
import ani.dantotsu.media.MarkdownText
import ani.dantotsu.profile.User
import ani.dantotsu.profile.UsersDialogFragment
import ani.dantotsu.snackString
import ani.dantotsu.ui.components.ComposeGroupieItem
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.util.ActivityMarkdownCreator
import ani.dantotsu.util.AniMarkdown.Companion.getBasicAniHTML
import ani.dantotsu.util.customAlertDialog
import com.xwray.groupie.GroupieAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class)
class ActivityReplyItem(
    private val reply: ActivityReply,
    private val parentId: Int,
    private val fragActivity: FragmentActivity,
    private val parentAdapter: GroupieAdapter,
    private val clickCallback: (Int, type: String) -> Unit,
) : ComposeGroupieItem() {

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val scope = fragActivity.lifecycleScope
        var liked by remember { mutableStateOf(reply.isLiked) }
        var likeCount by remember { mutableIntStateOf(reply.likeCount) }
        val markwon = remember { buildMarkwon(context) }
        val own = reply.userId == Anilist.userid
        val tint = MaterialTheme.colorScheme.onBackground
        val userList = remember {
            ArrayList<User>().also { list ->
                reply.likes?.forEach { i ->
                    list.add(User(i.id, i.name.toString(), i.avatar?.medium, i.bannerImage, isFollowing = i.isFollowing, isFollower = i.isFollower))
                }
            }
        }
        fun semi(size: Int) = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = size.sp)
        val opp = colorResource(R.color.bg_opp)
        // old item_activity_reply
        Column(Modifier.fillMaxWidth().padding(start = 8.dp, top = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                NetworkImage(
                    reply.user.avatar?.medium,
                    Modifier.padding(start = 12.dp).size(42.dp).clip(ani.dantotsu.ui.components.avatarShape()).clickable { clickCallback(reply.userId, "USER") },
                )
                Row(Modifier.weight(1f).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        reply.user.name ?: "", color = tint, style = semi(15), maxLines = 1,
                        modifier = Modifier.padding(end = 4.dp).clickable { clickCallback(reply.userId, "USER") },
                    )
                    Text("\u2022", color = tint, style = semi(16), modifier = Modifier.padding(end = 4.dp).alpha(0.6f))
                    Text(ActivityItemBuilder.getDateTime(reply.createdAt), color = tint, style = semi(14), maxLines = 1)
                }
                Column(
                    Modifier.padding(end = 20.dp).combinedClickable(
                        onClick = {
                            scope.launch {
                                val res = Anilist.mutation.toggleLike(reply.id, "ACTIVITY_REPLY")
                                withContext(Dispatchers.Main) {
                                    if (res != null) {
                                        reply.likeCount = if (reply.isLiked) reply.likeCount - 1 else reply.likeCount + 1
                                        reply.isLiked = !reply.isLiked
                                        likeCount = reply.likeCount
                                        liked = reply.isLiked
                                    } else {
                                        snackString("Failed to like activity")
                                    }
                                }
                            }
                        },
                        onLongClick = {
                            UsersDialogFragment().apply {
                                userList(userList)
                                show(fragActivity.supportFragmentManager, "dialog")
                            }
                        },
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_round_favorite_24), null,
                        tint = if (liked) colorResource(R.color.yt_red) else opp, modifier = Modifier.size(18.dp),
                    )
                    Text(likeCount.toString(), color = tint, style = semi(12), textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.width(18.dp))
                }
            }
            val bodyColor = tint.toArgb()
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { ctx ->
                    android.widget.TextView(ctx).apply {
                        textSize = 12f
                        androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.poppins_semi_bold)?.let { typeface = it }
                    }
                },
                update = {
                    it.setTextColor(bodyColor)
                    markwon.setMarkdown(it, getBasicAniHTML(reply.text ?: ""))
                },
                modifier = Modifier.fillMaxWidth().padding(start = 64.dp, end = 16.dp),
            )
            Row(Modifier.fillMaxWidth().padding(start = 52.dp, top = 4.dp)) {
                ReplyAction(stringResource(R.string.reply)) {
                    ContextCompat.startActivity(
                        context,
                        Intent(context, ActivityMarkdownCreator::class.java)
                            .putExtra("type", "replyActivity")
                            .putExtra("parentId", parentId)
                            .putExtra("other", "@${reply.user.name} "),
                        null
                    )
                }
                if (own) {
                    ReplyAction(stringResource(R.string.delete)) {
                        context.customAlertDialog().apply {
                            setTitle(R.string.delete)
                            setMessage(context.getString(R.string.delete_reply_confirm))
                            setPosButton(R.string.delete) {
                                scope.launch {
                                    val res = Anilist.mutation.deleteActivityReply(reply.id)
                                    withContext(Dispatchers.Main) {
                                        if (res) {
                                            snackString("Deleted")
                                            parentAdapter.remove(this@ActivityReplyItem)
                                        } else {
                                            snackString("Failed to delete")
                                        }
                                    }
                                }
                            }
                            setNegButton(R.string.cancel)
                            show()
                        }
                    }
                    ReplyAction(stringResource(R.string.edit)) {
                        ContextCompat.startActivity(
                            context,
                            Intent(context, ActivityMarkdownCreator::class.java)
                                .putExtra("type", "replyActivity")
                                .putExtra("parentId", parentId)
                                .putExtra("other", reply.text)
                                .putExtra("edit", reply.id),
                            null
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun ReplyAction(label: String, onClick: () -> Unit) {
        Text(
            label, color = MaterialTheme.colorScheme.onBackground,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
            modifier = Modifier.padding(start = 12.dp).height(24.dp).alpha(0.6f).clickable(onClick = onClick)
                .wrapContentHeight(Alignment.CenterVertically),
        )
    }
}
