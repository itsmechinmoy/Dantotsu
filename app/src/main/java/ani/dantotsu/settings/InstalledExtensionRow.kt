package ani.dantotsu.settings

import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.rotate
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.layout.offset
import ani.dantotsu.ui.theme.padding
import android.graphics.drawable.Drawable
import android.widget.ImageView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.R
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.PoppinsFamily

/** An installed-extension row: drag handle, icon, name/version and update / delete / settings actions. */
@Composable
fun InstalledExtensionRow(
    name: String,
    version: String,
    iconUrl: String?,
    iconDrawable: Drawable?,
    showIcon: Boolean,
    hasUpdate: Boolean,
    updating: Boolean,
    onUpdate: () -> Unit,
    onDelete: () -> Unit,
    onSettings: () -> Unit,
    orphaned: Boolean = false,
) {
    val tint = MaterialTheme.colorScheme.onBackground
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_round_equal_24), null, tint = tint, modifier = Modifier.offset(x = (-10).dp).padding(end = 3.dp).size(width = 40.dp, height = 24.dp))
        if (showIcon) {
            if (iconDrawable != null) {
                AndroidView({ ctx -> ImageView(ctx) }, Modifier.padding(end = 9.dp).size(40.dp), update = { it.setImageDrawable(iconDrawable) })
            } else {
                NetworkImage(iconUrl, Modifier.padding(end = 9.dp).size(40.dp))
            }
        } else {
            androidx.compose.foundation.layout.Spacer(Modifier.padding(end = 9.dp).size(40.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                name, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
            )
            val details = buildAnnotatedString {
                append(version)
                if (orphaned) {
                    append(" ")
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.error)) {
                        append(stringResource(R.string.extension_orphaned))
                    }
                }
            }
            Text(details, color = tint, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp))
        }
        if (updating) {
            // spins like the install icon, and takes no more taps until the update ends
            val spin = rememberInfiniteTransition(label = "update")
            val angle by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Restart), label = "spin")
            Icon(painterResource(R.drawable.ic_sync), null, tint = tint, modifier = Modifier.padding(end = 10.dp).rotate(angle))
        } else if (hasUpdate) {
            Icon(painterResource(R.drawable.ic_round_sync_24), null, tint = tint, modifier = Modifier.padding(end = 10.dp).clickable { onUpdate() })
        }
        Icon(painterResource(R.drawable.ic_round_delete_24), null, tint = tint, modifier = Modifier.padding(end = 10.dp).clickable { onDelete() })
        Icon(painterResource(R.drawable.ic_round_dots_vertical_24), null, tint = tint, modifier = Modifier.padding(end = 10.dp).clickable { onSettings() })
    }
}
