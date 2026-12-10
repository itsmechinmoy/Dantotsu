package ani.dantotsu.forum

import ani.dantotsu.ui.theme.padding
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.api.ForumThread
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.PoppinsFamily

private val stripMedia = Regex("!\\[[^\\]]*\\]\\([^)]*\\)|img\\d*\\([^)]*\\)|youtube\\([^)]*\\)|webm\\([^)]*\\)")
private val stripTags = Regex("<[^>]*>")
private val stripLinks = Regex("\\[([^\\]]+)\\]\\([^)]*\\)")
private val stripMarks = Regex("[*~_`#]")

/** A forum thread row: author, category badge, title, body preview and reply/view/like counts. */
@Composable
fun ForumThreadCard(thread: ForumThread, context: Context) {
    val category = thread.categories?.firstOrNull()?.name
        ?: thread.mediaCategories?.firstOrNull()?.title?.userPreferred
        ?: "General"
    val preview = thread.body
        ?.replace(stripMedia, "")?.replace(stripTags, " ")?.replace(stripLinks, "$1")?.replace(stripMarks, "")
        ?.trim() ?: ""
    val onSurface = MaterialTheme.colorScheme.onSurface
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clickable {
            context.startActivity(
                Intent(context, ThreadViewActivity::class.java).apply {
                    putExtra("threadId", thread.id)
                    putExtra("thread", thread)
                }
            )
        },
    ) {
        Column(Modifier.padding(MaterialTheme.padding.medium)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NetworkImage(thread.user?.avatar?.medium, Modifier.size(32.dp).clip(RoundedCornerShape(50)))
                Text(
                    thread.user?.name ?: "Unknown", color = onSurface,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                    modifier = Modifier.padding(start = 8.dp),
                )
                Text(
                    thread.createdAt?.let { ActivityItemBuilder.getDateTime(it) } ?: "", color = onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = PoppinsFamily, fontSize = 11.sp),
                    modifier = Modifier.weight(1f).padding(start = 8.dp).alpha(0.6f),
                )
                Text(
                    category, color = MaterialTheme.colorScheme.primary,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp),
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Text(
                thread.title ?: "", color = onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            Text(
                preview, color = onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = PoppinsFamily, fontSize = 13.sp),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).alpha(0.8f),
            )
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Stat(R.drawable.ic_round_comment_24, thread.replyCount ?: 0, 0.dp)
                Stat(R.drawable.ic_round_remove_red_eye_24, thread.viewCount ?: 0, 16.dp)
                Stat(R.drawable.ic_round_favorite_24, thread.likeCount ?: 0, 16.dp)
                Spacer(Modifier.weight(1f))
                if (thread.isLocked == true) {
                    Icon(painterResource(R.drawable.ic_round_lock_24), null, tint = onSurface, modifier = Modifier.size(16.dp).alpha(0.6f))
                }
                if (thread.isSticky == true) {
                    Icon(
                        painterResource(R.drawable.ic_pin), null, tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 4.dp).size(16.dp).alpha(0.6f),
                    )
                }
            }
        }
    }
}

@Composable
private fun Stat(icon: Int, count: Int, start: androidx.compose.ui.unit.Dp) {
    Spacer(Modifier.width(start))
    Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(16.dp).alpha(0.6f))
    Text(
        count.toString(), color = MaterialTheme.colorScheme.onSurface,
        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
        modifier = Modifier.padding(start = 4.dp).alpha(0.7f),
    )
}
