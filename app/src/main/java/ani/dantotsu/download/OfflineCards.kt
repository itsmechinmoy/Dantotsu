package ani.dantotsu.download

import ani.dantotsu.ui.theme.padding
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import androidx.compose.foundation.background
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.findViewTreeCompositionContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily

/** What an offline grid cell shows; [progress] is only used by the compact layout. */
data class OfflineCardData(
    val title: String,
    val score: String,
    val image: String?,
    val banner: String?,
    val type: String,
    val typeIcon: Int,
    val ongoing: Boolean,
    val total: String,
    val progress: String? = null,
    val countLabel: String = "",
)

@Composable
fun OfflineCompactCard(d: OfflineCardData) {
    Column(Modifier.width(114.dp).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Surface(shape = RoundedCornerShape(16.dp), shadowElevation = 4.dp) {
                Box {
                    NetworkImage(d.image, Modifier.size(width = 102.dp, height = 154.dp))
                    Row(
                        Modifier.align(Alignment.BottomEnd).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(topStart = 12.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(d.score, color = MaterialTheme.colorScheme.onPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Icon(painterResource(R.drawable.ic_round_star_24), null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(12.dp))
                    }
                    if (d.ongoing) {
                        Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(10.dp).clip(CircleShape).background(Color(0xFF4CAF50)))
                    }
                }
            }
        }
        Text(
            d.title, color = MaterialTheme.colorScheme.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = PoppinsFamily, fontSize = 14.sp), modifier = Modifier.width(108.dp),
        )
        Row(Modifier.width(108.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(d.typeIcon), null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(14.dp).alpha(0.58f))
            Text(d.type, color = MaterialTheme.colorScheme.onBackground, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp).alpha(0.58f), maxLines = 1)
        }
        Row(Modifier.width(108.dp)) {
            Text(d.progress ?: "", color = MaterialTheme.colorScheme.secondary, fontSize = 14.sp)
            Text(d.total, color = MaterialTheme.colorScheme.onBackground, fontSize = 14.sp, modifier = Modifier.alpha(0.58f))
        }
    }
}

@Composable
fun OfflineLargeCard(d: OfflineCardData) {
    Surface(Modifier.fillMaxWidth().padding(MaterialTheme.padding.small), shape = RoundedCornerShape(28.dp)) {
        Box(Modifier.height(160.dp)) {
            NetworkImage(d.banner ?: d.image, Modifier.fillMaxSize().alpha(0.5f))
            Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box {
                    NetworkImage(d.image, Modifier.size(width = 102.dp, height = 136.dp).clip(RoundedCornerShape(16.dp)))
                    if (d.ongoing) {
                        Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(10.dp).clip(CircleShape).background(Color(0xFF4CAF50)))
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        d.title, color = MaterialTheme.colorScheme.onBackground, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Icon(painterResource(d.typeIcon), null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(16.dp))
                        Text(d.type, color = MaterialTheme.colorScheme.onBackground, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Text(d.score, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Icon(painterResource(R.drawable.ic_round_star_24), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                    }
                    Row(Modifier.padding(top = 4.dp)) {
                        Text(d.countLabel, color = MaterialTheme.colorScheme.secondary, fontSize = 13.sp)
                        Text(d.total, color = MaterialTheme.colorScheme.onBackground, fontSize = 13.sp, modifier = Modifier.alpha(0.58f))
                    }
                }
            }
        }
    }
}

/** A GridView cell hosting an offline card; reused across [BaseAdapter.getView] calls. */
fun Context.offlineCell(convertView: View?, parent: ViewGroup?, large: Boolean, data: OfflineCardData): View {
    val view = convertView as? ComposeView ?: ComposeView(this).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        layoutParams = AbsListView.LayoutParams(
            if (large) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
    }
    // GridView measures a cell before attaching it (to size its rows). A detached ComposeView has no
    // window recomposer and threw, crashing the offline page; it composes under the page instead.
    parent?.findViewTreeCompositionContext()?.let { view.setParentCompositionContext(it) }
    // Compose also asks the detached cell for its lifecycle owner; it takes the page's.
    (parent?.findViewTreeLifecycleOwner() ?: this as? LifecycleOwner)?.let { view.setViewTreeLifecycleOwner(it) }
    parent?.findViewTreeSavedStateRegistryOwner()?.let { view.setViewTreeSavedStateRegistryOwner(it) }
    parent?.findViewTreeViewModelStoreOwner()?.let { view.setViewTreeViewModelStoreOwner(it) }
    view.setContent { DantotsuTheme { if (large) OfflineLargeCard(data) else OfflineCompactCard(data) } }
    return view
}
