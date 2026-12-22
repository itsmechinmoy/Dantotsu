package ani.dantotsu.media

import androidx.compose.material3.Surface
import android.widget.ImageView
import ani.dantotsu.ui.components.TransitionImage
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.home.status.CircleView
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.PoppinsFamily

/** The tall poster + title + optional subtitle card shared by characters, staff, studios and source results. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PosterCard(
    image: String?,
    title: String?,
    subtitle: String? = null,
    expanded: Boolean = false,
    marquee: Boolean = false,
    transitionName: String? = null,
    onImage: (ImageView) -> Unit = {},
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    // item_character: 114dp wide with a 102x154 cover; the labels start 8dp in and are as wide as the cover
    Column(Modifier.width(114.dp).combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(bottom = 8.dp)) {
        // item_character: the cover sat on a card with a 4dp elevation
        Surface(
            Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp).size(width = 102.dp, height = 154.dp),
            shape = RoundedCornerShape(16.dp), shadowElevation = 4.dp,
        ) {
            if (transitionName != null) TransitionImage(image, transitionName, Modifier.fillMaxSize(), onImage)
            else NetworkImage(image, Modifier.fillMaxSize())
        }
        Text(
            title ?: "", color = MaterialTheme.colorScheme.onBackground,
            maxLines = if (expanded) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp),
            modifier = Modifier.padding(start = 8.dp).width(102.dp).then(if (marquee) Modifier.basicMarquee() else Modifier),
        )
        if (!subtitle.isNullOrBlank() && subtitle != "null") {
            Text(
                subtitle.uppercase(), color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp, fontStyle = FontStyle.Italic),
                modifier = Modifier.padding(start = 8.dp).width(102.dp).alpha(0.58f),
            )
        }
    }
}

/** A story bubble: avatar inside a segmented ring that marks which activities were already seen. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StoryBubble(
    name: String,
    avatar: String?,
    parts: Int,
    seen: List<Boolean>,
    isUser: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column(
        Modifier.padding(8.dp).combinedClickable(onClick = onClick, onLongClick = onLongClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(78.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(64.dp).clip(ani.dantotsu.ui.components.avatarShape())) { NetworkImage(avatar, Modifier.fillMaxSize()) }
            AndroidView({ ctx -> CircleView(ctx, null) }, Modifier.fillMaxSize(), update = { it.setParts(parts, seen, isUser) })
        }
        Text(
            name, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center, fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            modifier = Modifier.padding(top = 8.dp).width(64.dp),
        )
    }
}
