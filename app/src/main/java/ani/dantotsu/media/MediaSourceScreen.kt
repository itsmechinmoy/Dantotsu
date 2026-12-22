package ani.dantotsu.media

import androidx.compose.runtime.Stable
import ani.dantotsu.ui.theme.padding
import android.content.Context
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import ani.dantotsu.ui.components.ProgressSpinner
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.toPx
import ani.dantotsu.ui.components.nestedScrollToViews
import ani.dantotsu.ui.theme.PoppinsFamily

/**
 * State behind the shared anime/manga/novel source list screen. Its member names mirror the old
 * view-binding fields so the three fragments keep their existing wiring.
 */
@Stable
class MediaSourceUi(context: Context) {
    val mediaSourceRecycler = RecyclerView(context).apply {
        clipToPadding = false
        val density = resources.displayMetrics.density
        setPadding((24 * density).toInt(), 0, (24 * density).toInt(), (128 * density).toInt())
    }
    val mediaSourceSwipeRefresh get() = this

    var progressVisibility: Int
        get() = if (progressShown) View.VISIBLE else View.GONE
        set(value) { progressShown = value == View.VISIBLE }
    var notSupported by mutableStateOf<String?>(null)
    var isRefreshing by mutableStateOf(false)
    var scrollTopVisible by mutableStateOf(false)
    var scrollTopOffsetPx by mutableStateOf(0)
    var onScrollTop: () -> Unit = {}
    private var progressShown by mutableStateOf(false)
    private var onRefresh: () -> Unit = {}

    @Suppress("UNUSED_PARAMETER")
    fun setColorSchemeColors(color: Int) = Unit

    @Suppress("UNUSED_PARAMETER")
    fun setProgressBackgroundColorSchemeResource(res: Int) = Unit

    fun setOnRefreshListener(listener: () -> Unit) {
        onRefresh = {
            isRefreshing = true
            listener()
        }
    }

    internal fun refresh() = onRefresh()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaSourceScreen(ui: MediaSourceUi) {
    Box(Modifier.fillMaxSize().nestedScrollToViews()) {
        // on a big screen's details page, a pull first opens the header; only then does it reload
        val details = LocalContext.current as? MediaDetailsActivity
        val headerOpen = details?.headerOpen ?: true
        val openHeader = remember(details) { OpenHeaderOnPull(details) }
        // on a phone the pull goes to the header as it scrolls back open, and a reload only starts
        // from a touch that began with the header already fully open
        val phone = details != null && !details.bigScreen
        var openAtTouch by remember { mutableStateOf(true) }
        val pullTracking = if (phone) Modifier.pointerInput(details) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                openAtTouch = details.headerOpen
            }
        } else Modifier
        ani.dantotsu.ui.components.AppPullToRefreshBox(
            isRefreshing = ui.isRefreshing, onRefresh = ui::refresh,
            modifier = Modifier.fillMaxSize().then(pullTracking).nestedScroll(openHeader),
            enabled = headerOpen && (!phone || openAtTouch),
        ) {
            AndroidView({ ui.mediaSourceRecycler }, Modifier.fillMaxSize())
        }
        ui.notSupported?.let {
            Text(
                it, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(MaterialTheme.padding.extraLarge),
            )
        }
        if (ui.progressVisibility == View.VISIBLE) {
            ProgressSpinner(Modifier.align(Alignment.TopCenter).padding(MaterialTheme.padding.extraLarge))
        }
        if (ui.scrollTopVisible) {
            Box(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp)
                    .offset(y = with(androidx.compose.ui.platform.LocalDensity.current) { ui.scrollTopOffsetPx.toDp() })
                    .size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background)
                    .clickable { ui.onScrollTop() }.padding(12.dp),
            ) {
                Icon(
                    painterResource(R.drawable.ic_round_arrow_back_ios_new_24), null,
                    tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxSize().rotate(90f),
                )
            }
        }
    }
}

/** Opens the details page's header when a pull down goes past the list's top while the header is closed. */
private class OpenHeaderOnPull(private val details: MediaDetailsActivity?) : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (details == null || !details.bigScreen || details.headerOpen || available.y <= 0f) return Offset.Zero
        details.openHeader()
        return available
    }
}

fun setupMediaScrollTop(
    ui: MediaSourceUi,
    gridLayoutManager: androidx.recyclerview.widget.GridLayoutManager,
    navBarHeight: Int,
    scrolledToTopLiveData: androidx.lifecycle.LiveData<Boolean>?,
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
) {
    val recycler = ui.mediaSourceRecycler
    ui.onScrollTop = {
        recycler.scrollToPosition(10)
        recycler.smoothScrollToPosition(0)
    }
    recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
            val show = gridLayoutManager.findFirstVisibleItemPosition() > 2
            ui.scrollTopOffsetPx = -(navBarHeight + 12.toPx)
            ui.scrollTopVisible = show
        }
    })
    scrolledToTopLiveData?.observe(lifecycleOwner) { if (it) recycler.scrollToPosition(0) }
}
