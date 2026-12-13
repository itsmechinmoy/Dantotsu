package ani.dantotsu.settings.paging

import ani.dantotsu.ui.theme.padding
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.PoppinsFamily

/** A browse-list row for an extension that isn't installed yet; the download icon spins once tapped. */
@Composable
fun AvailableExtensionRow(
    key: Any,
    iconUrl: String?,
    showIcon: Boolean,
    name: String,
    version: String,
    onInstall: () -> Unit,
) {
    var installing by remember(key) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (showIcon) NetworkImage(iconUrl, Modifier.padding(end = 3.dp).size(40.dp))
        else Spacer(Modifier.padding(end = 3.dp).size(40.dp))
        Column(Modifier.weight(1f)) {
            Text(
                name, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
            )
            Text(
                version, color = MaterialTheme.colorScheme.onBackground,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
            )
        }
        val angle = if (installing) {
            val t = rememberInfiniteTransition(label = "install")
            val a by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Restart), label = "spin")
            a
        } else 0f
        Icon(
            painterResource(if (installing) R.drawable.ic_sync else R.drawable.ic_download_24), null,
            tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.rotate(angle).clickable(enabled = !installing) {
                installing = true
                onInstall()
            }.padding(MaterialTheme.padding.extraSmall),
        )
    }
}
