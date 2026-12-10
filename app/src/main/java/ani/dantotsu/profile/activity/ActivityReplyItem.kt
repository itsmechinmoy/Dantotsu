package ani.dantotsu.profile.activity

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
        Column(Modifier.fillMaxWidth().padding(Dp(8f))) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NetworkImage(
                    reply.user.avatar?.medium,
                    Modifier.size(Dp(36f)).clip(CircleShape).clickable { clickCallback(reply.userId, "USER") },
                )
                Column(Modifier.weight(1f).padding(start = Dp(8f))) {
                    Text(
                        reply.user.name ?: "", color = tint, fontSize = 14.sp,
                        modifier = Modifier.clickable { clickCallback(reply.userId, "USER") },
                    )
                    Text(ActivityItemBuilder.getDateTime(reply.createdAt), color = tint, fontSize = 11.sp, modifier = Modifier.alpha(0.58f))
                }
            }
            MarkdownText(markwon, getBasicAniHTML(reply.text ?: ""), Modifier.padding(vertical = Dp(6f)))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.combinedClickable(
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
                    ).padding(Dp(4f)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_round_favorite_24), null,
                        tint = if (liked) colorResource(R.color.yt_red) else tint, modifier = Modifier.size(Dp(20f)),
                    )
                    Text(likeCount.toString(), color = tint, fontSize = 13.sp, modifier = Modifier.padding(start = Dp(4f)))
                }
                Icon(
                    painterResource(R.drawable.ic_round_reply_24), null, tint = tint,
                    modifier = Modifier.padding(start = Dp(12f)).size(Dp(24f)).clickable {
                        ContextCompat.startActivity(
                            context,
                            Intent(context, ActivityMarkdownCreator::class.java)
                                .putExtra("type", "replyActivity")
                                .putExtra("parentId", parentId)
                                .putExtra("other", "@${reply.user.name} "),
                            null
                        )
                    },
                )
                if (own) {
                    Icon(
                        painterResource(R.drawable.ic_round_edit_note_24), null, tint = tint,
                        modifier = Modifier.padding(start = Dp(12f)).size(Dp(24f)).clickable {
                            ContextCompat.startActivity(
                                context,
                                Intent(context, ActivityMarkdownCreator::class.java)
                                    .putExtra("type", "replyActivity")
                                    .putExtra("parentId", parentId)
                                    .putExtra("other", reply.text)
                                    .putExtra("edit", reply.id),
                                null
                            )
                        },
                    )
                    Icon(
                        painterResource(R.drawable.ic_round_delete_24), null, tint = tint,
                        modifier = Modifier.padding(start = Dp(12f)).size(Dp(24f)).clickable {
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
                        },
                    )
                }
            }
        }
    }
}
