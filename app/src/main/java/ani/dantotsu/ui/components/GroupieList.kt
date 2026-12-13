package ani.dantotsu.ui.components

import ani.dantotsu.ui.components.fadeEdges
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.FadingEdgeRecyclerView
import ani.dantotsu.ui.theme.PoppinsFamily

/**
 * A pull-to-refresh, endlessly scrolling list backed by an existing RecyclerView [adapter]
 * (the notification and activity feeds still use Groupie items).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupieList(
    adapter: RecyclerView.Adapter<*>,
    loading: Boolean,
    refreshing: Boolean,
    loadingMore: Boolean,
    emptyText: String?,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
    moreBottom: androidx.compose.ui.unit.Dp = 32.dp,
) {
    val loadMore by rememberUpdatedState(onLoadMore)
    Column(modifier.fillMaxSize().nestedScroll(rememberNestedScrollInteropConnection())) {
        header?.invoke()
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
                AndroidView(
                    factory = { ctx ->
                        FadingEdgeRecyclerView(ctx).apply {
                            fadeEdges()
                            layoutManager = LinearLayoutManager(ctx)
                            clipToPadding = false
                            clipChildren = true
                            setPadding((12 * resources.displayMetrics.density).toInt(), 0, (12 * resources.displayMetrics.density).toInt(), 0)
                            this.adapter = adapter
                            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                                    if (!rv.canScrollVertically(1) && (rv.adapter?.itemCount ?: 0) > 0) loadMore()
                                }
                            })
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (emptyText != null && !loading) {
                Text(
                    emptyText, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            if (loading) CircularProgressIndicator(Modifier.align(Alignment.Center))
        }
        if (loadingMore) {
            Box(Modifier.fillMaxWidth().padding(bottom = moreBottom), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
    }
}
