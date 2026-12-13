package ani.dantotsu.profile

import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.shape.GenericShape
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
import androidx.compose.ui.res.colorResource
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

private val OvalShape = GenericShape { size, _ -> addOval(Rect(0f, 0f, size.width, size.height)) }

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
                // drawable/score and user_score: an oval, so the badge has a domed top inside the round avatar
                Row(
                    Modifier.width(80.dp)
                        .background(
                            if (score == 0.0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                            OvalShape,
                        ).padding(start = 8.dp, end = 6.dp, top = 2.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        score.toString(), color = MaterialTheme.colorScheme.onPrimary,
                        style = TextStyle(
                            fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                            platformStyle = @Suppress("DEPRECATION") PlatformTextStyle(includeFontPadding = true),
                        ),
                        modifier = Modifier.padding(start = 6.dp),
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
    // item_follower: 90dp nav-colour card, the banner under a gradient rising from nav_bg
    Box(
        Modifier.fillMaxWidth().padding(top = 16.dp).height(90.dp).clip(RoundedCornerShape(24.dp))
            .background(colorResource(R.color.bg_white))
            .combinedClickable(onClick = onClick),
    ) {
        NetworkImage(banner, Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(colorResource(R.color.nav_bg_inv), colorResource(R.color.nav_bg)))
            )
        )
        Box(Modifier.align(Alignment.CenterStart).padding(start = 16.dp).size(64.dp).clip(CircleShape)) {
            NetworkImage(avatar, Modifier.fillMaxSize())
        }
        Row(Modifier.fillMaxSize().padding(start = 100.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                name, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
                modifier = Modifier.weight(1f),
            )
            if (chip != null) {
                Box(
                    Modifier.padding(start = 8.dp).height(24.dp).clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.onPrimary)
                        .combinedClickable(onClick = onChipClick)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        chip, color = MaterialTheme.colorScheme.primary,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
                    )
                }
            }
        }
    }
}
