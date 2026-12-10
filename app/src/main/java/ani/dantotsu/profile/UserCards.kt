package ani.dantotsu.profile

import ani.dantotsu.ui.theme.padding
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.PoppinsFamily

/** A circular avatar with its name below and optional list status / score / progress lines. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UserGridCard(
    name: String,
    avatar: String?,
    info: String? = null,
    score: Double? = null,
    progress: String? = null,
    total: String? = null,
    onClick: () -> Unit,
    onAvatarLongClick: (() -> Unit)? = null,
) {
    Column(Modifier.padding(MaterialTheme.padding.small), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(92.dp).clip(CircleShape).combinedClickable(onClick = onClick, onLongClick = onAvatarLongClick),
            contentAlignment = Alignment.BottomCenter,
        ) {
            NetworkImage(avatar, Modifier.fillMaxSize())
            if (score != null) {
                Row(
                    Modifier.width(80.dp)
                        .background(
                            if (score == 0.0) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary,
                            RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
                        ).padding(start = 8.dp, end = 6.dp, top = 2.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        score.toString(), color = MaterialTheme.colorScheme.onPrimary,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp),
                        modifier = Modifier.padding(end = 4.dp),
                    )
                    Icon(painterResource(R.drawable.ic_round_star_24), null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(12.dp))
                }
            }
        }
        if (info != null) {
            Text(
                info, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, fontStyle = FontStyle.Italic),
                modifier = Modifier.width(92.dp).alpha(0.58f),
            )
        }
        Text(
            name, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            fontSize = 14.sp, modifier = Modifier.width(92.dp),
        )
        if (progress != null) {
            Row {
                Text(progress, color = MaterialTheme.colorScheme.secondary, fontSize = 14.sp)
                Text(total ?: "", color = MaterialTheme.colorScheme.onBackground, fontSize = 14.sp, modifier = Modifier.alpha(0.58f))
            }
        }
    }
}

/** A wide banner card for follower / following lists with an optional follow-status chip. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UserBannerCard(
    name: String,
    avatar: String?,
    banner: String?,
    chip: String?,
    onChipClick: () -> Unit,
    onClick: () -> Unit,
) {
    Box(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).height(90.dp).clip(RoundedCornerShape(24.dp))
            .combinedClickable(onClick = onClick),
    ) {
        NetworkImage(banner, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent))))
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp).clip(CircleShape)) { NetworkImage(avatar, Modifier.fillMaxSize()) }
            Text(
                name, color = Color.White, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
            )
            if (chip != null) {
                AssistChip(onClick = onChipClick, label = { Text(chip, fontSize = 10.sp) })
            }
        }
    }
}
