package ani.dantotsu.forum

import android.content.Context
import android.content.Intent
import android.widget.TextView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.R
import ani.dantotsu.buildMarkwon
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.ThreadComment
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.snackString
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.util.ActivityMarkdownCreator
import ani.dantotsu.util.AniMarkdown
import ani.dantotsu.util.customAlertDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One reply under a forum thread: author, markdown body, like toggle, reply and delete. */
@Composable
fun ThreadCommentCard(comment: ThreadComment, threadId: Int, context: Context, onDeleted: () -> Unit) {
    val scope = rememberCoroutineScope()
    var liked by remember(comment.id) { mutableStateOf(comment.isLiked == true) }
    var likes by remember(comment.id) { mutableStateOf(comment.likeCount ?: 0) }
    val onBackground = MaterialTheme.colorScheme.onBackground
    val textColor = onBackground.toArgb()
    val markwon = remember { buildMarkwon(context, false, anilist = true) }
    val html = remember(comment.id) { AniMarkdown.getBasicAniHTML(comment.comment ?: "") }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NetworkImage(comment.user?.avatar?.medium, Modifier.size(32.dp).clip(ani.dantotsu.ui.components.avatarShape()))
            Text(
                comment.user?.name ?: "Unknown", color = onBackground,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                modifier = Modifier.padding(start = 8.dp),
            )
            Text(
                comment.createdAt?.let { ActivityItemBuilder.getDateTime(it) } ?: "", color = onBackground,
                style = TextStyle(fontFamily = PoppinsFamily, fontSize = 11.sp),
                modifier = Modifier.weight(1f).padding(start = 8.dp).alpha(0.6f),
            )
            if (comment.userId == Anilist.userid) {
                Icon(
                    painterResource(R.drawable.ic_round_delete_24), null, tint = onBackground,
                    modifier = Modifier.size(24.dp).alpha(0.6f).clickable {
                        context.customAlertDialog().apply {
                            setTitle(R.string.delete)
                            setMessage(R.string.delete_comment_confirm)
                            setPosButton(R.string.delete) {
                                scope.launch {
                                    val success = withContext(Dispatchers.IO) { Anilist.mutation.deleteThreadComment(comment.id) }
                                    if (success) {
                                        snackString("Comment deleted")
                                        onDeleted()
                                    } else snackString("Failed to delete comment")
                                }
                            }
                            setNegButton(R.string.cancel)
                            show()
                        }
                    }.padding(2.dp),
                )
            }
        }
        AndroidView(
            factory = { ctx ->
                TextView(ctx).apply {
                    typeface = androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.poppins)
                    textSize = 14f
                }
            },
            update = { tv ->
                tv.setTextColor(textColor)
                markwon.setMarkdown(tv, html)
            },
            modifier = Modifier.fillMaxWidth().padding(start = 40.dp, top = 4.dp),
        )
        Row(Modifier.padding(start = 40.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.clickable {
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { Anilist.mutation.toggleLike(comment.id, "THREAD_COMMENT") != null }
                        if (ok) {
                            liked = !liked
                            likes = if (liked) likes + 1 else (likes - 1).coerceAtLeast(0)
                            comment.isLiked = liked
                            comment.likeCount = likes
                        }
                    }
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painterResource(R.drawable.ic_round_favorite_24), null,
                    tint = if (liked) colorResource(R.color.yt_red) else colorResource(R.color.bg_opp),
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    likes.toString(), color = onBackground,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
                    modifier = Modifier.padding(start = 4.dp).alpha(0.7f),
                )
            }
            Text(
                context.getString(R.string.reply), color = MaterialTheme.colorScheme.primary,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
                modifier = Modifier.padding(start = 20.dp).alpha(0.8f).clickable {
                    context.startActivity(
                        Intent(context, ActivityMarkdownCreator::class.java).apply {
                            putExtra("type", "threadComment")
                            putExtra("threadId", threadId)
                            putExtra("parentId", comment.id)
                            putExtra("other", "@${comment.user?.name} ")
                        }
                    )
                },
            )
        }
        HorizontalDivider(Modifier.padding(top = 10.dp), color = onBackground.copy(alpha = 0.05f))
    }
}
