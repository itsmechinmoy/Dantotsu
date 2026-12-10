package ani.dantotsu.media

import androidx.compose.runtime.saveable.rememberSaveable
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.toast
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A review row: faded user banner, score tile, summary and up/down voting. */
@Composable
fun ReviewCard(review: Query.Review, backdropUrl: String? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var userRating by remember(review.id) { mutableStateOf(review.userRating) }
    var totalVotes by remember(review.id) { mutableStateOf(review.rating) }
    var voting by rememberSaveable { mutableStateOf(false) }
    val backdrop = review.user?.bannerImage ?: backdropUrl ?: review.user?.avatar?.large ?: review.user?.avatar?.medium
    val summary = review.summary.trim()
    val openProfile = {
        context.startActivity(Intent(context, ProfileActivity::class.java).putExtra("userId", review.user?.id))
    }

    fun rate(rating: String) {
        if (voting) return
        voting = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { Anilist.mutation.rateReview(review.id, rating) }
            if (result != null) {
                val res = result.data.rateReview
                review.rating = res.rating
                review.ratingAmount = res.ratingAmount
                review.userRating = res.userRating
                userRating = res.userRating
                totalVotes = res.rating
            } else {
                toast(context.getString(R.string.error_message, "response is null"))
            }
            voting = false
        }
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).height(104.dp)
            .clickable {
                context.startActivity(
                    Intent(context, ReviewViewActivity::class.java)
                        .putExtra("review", review)
                        .putExtra("backdropUrl", backdrop)
                )
            },
    ) {
        Box(Modifier.fillMaxSize()) {
            NetworkImage(backdrop, Modifier.fillMaxSize().alpha(0.48f))
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(colorResource(R.color.nav_bg_inv), colorResource(R.color.nav_bg)))
                )
            )
            Box(
                Modifier.align(Alignment.CenterStart).padding(start = 14.dp).size(52.dp)
                    .clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { openProfile() },
                contentAlignment = Alignment.Center,
            ) {
                NetworkImage(review.user?.avatar?.medium, Modifier.fillMaxSize().alpha(0.45f))
                Text(
                    review.score.toString(),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp),
                )
            }
            Column(Modifier.fillMaxSize().padding(start = 80.dp, end = 14.dp, top = 8.dp, bottom = 8.dp)) {
                Text(
                    review.user?.name ?: "",
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp),
                    modifier = Modifier.fillMaxWidth().clickable { openProfile() },
                )
                Box(Modifier.weight(1f).fillMaxWidth().padding(top = 2.dp), contentAlignment = Alignment.CenterStart) {
                    Text(
                        if (summary.isNotEmpty()) "\"$summary\"" else "",
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        ActivityItemBuilder.getDateTime(review.createdAt),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp),
                        modifier = Modifier.weight(1f).alpha(0.72f),
                    )
                    VoteIcon(active = userRating == "UP_VOTE", down = false, enabled = !voting) {
                        rate(if (userRating == "UP_VOTE") "NO_VOTE" else "UP_VOTE")
                    }
                    Text(
                        totalVotes.toString(),
                        color = MaterialTheme.colorScheme.onSurface,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
                        modifier = Modifier.padding(horizontal = 4.dp).alpha(0.8f),
                    )
                    VoteIcon(active = userRating == "DOWN_VOTE", down = true, enabled = !voting) {
                        rate(if (userRating == "DOWN_VOTE") "NO_VOTE" else "DOWN_VOTE")
                    }
                }
            }
        }
    }
}

@Composable
private fun VoteIcon(active: Boolean, down: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Icon(
        painterResource(if (active) R.drawable.ic_round_upvote_active_24 else R.drawable.ic_round_upvote_inactive_24),
        null,
        tint = androidx.compose.ui.graphics.Color.Unspecified,
        modifier = Modifier.size(22.dp).padding(2.dp).rotate(if (down) 180f else 0f)
            .alpha(if (active) 1f else 0.6f)
            .clickable(enabled = enabled, onClick = onClick),
    )
}
