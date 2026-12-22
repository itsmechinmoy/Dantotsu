package ani.dantotsu.ui.components

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.ui.theme.PoppinsFamily

/** The 48dp title row used by list-style screens: back arrow, bold title, trailing actions. */
@Composable
fun ScreenTopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    if (ani.dantotsu.ui.theme.LocalExpressive.current) {
        ExpressiveTopBar(title, onBack, actions)
        return
    }
    Box(Modifier.fillMaxWidth().statusBarsPadding().height(48.dp)) {
        Icon(
            painterResource(R.drawable.ic_round_arrow_back_ios_new_24), null,
            tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 12.dp).clickable(onClick = onBack),
        )
        Text(
            title,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp),
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 44.dp, end = 100.dp),
        )
        Row(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) { actions() }
    }
}

/**
 * The M3 Expressive top bar: a 56dp bar with the back arrow in a tonal circle and the title in
 * emphasized type.
 */
@Composable
private fun ExpressiveTopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_round_arrow_back_ios_new_24), null,
                tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp),
            )
        }
        Text(
            title,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = emphasized(TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp)),
            modifier = Modifier.weight(1f).padding(start = 12.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically) { actions() }
    }
}
