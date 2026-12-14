package ani.dantotsu.home

import android.content.Context
import android.view.ViewGroup
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import ani.dantotsu.R
import ani.dantotsu.px
import ani.dantotsu.ui.theme.DantotsuTheme

/**
 * The pull-to-refresh recycler used by the anime and manga home pages, plus its floating "scroll to
 * top" button. The views are created in code and exposed so the fragments can keep driving them.
 */
class HomeRecyclerHost(context: Context) {
    val recycler = RecyclerView(context).apply {
        clipToPadding = false
        setPadding(16f.px, 0, 16f.px, 0)
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }
    val refresh = SwipeRefreshLayout(context).apply {
        clipChildren = false
        clipToPadding = false
        addView(recycler)
    }

    var scrollTopShown by mutableStateOf(false)
    var scrollTopOffset by mutableFloatStateOf(0f)
    var onScrollTop: () -> Unit = {}

    val view: ComposeView = ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            DantotsuTheme {
                Box(Modifier.fillMaxSize()) {
                    AndroidView({ refresh }, Modifier.fillMaxSize())
                    val scale by animateFloatAsState(if (scrollTopShown) 1f else 0f, spring(dampingRatio = 0.5f), label = "scrollTop")
                    Box(
                        Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)
                            .graphicsLayer { translationY = scrollTopOffset }
                            .scale(scale).size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background)
                            .clickable { onScrollTop() }.padding(12.dp),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_round_arrow_back_ios_new_24), null,
                            tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxSize().rotate(90f),
                        )
                    }
                }
            }
        }
    }
}
