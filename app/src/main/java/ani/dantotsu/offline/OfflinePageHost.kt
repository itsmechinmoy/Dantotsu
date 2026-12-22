package ani.dantotsu.offline

import ani.dantotsu.ui.components.AppTabIndicator
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.res.colorResource
import androidx.compose.runtime.saveable.rememberSaveable
import ani.dantotsu.ui.theme.padding
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.view.animation.AlphaAnimation
import android.view.animation.LayoutAnimationController
import android.widget.FrameLayout
import android.widget.GridView
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.compositionContext
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import ani.dantotsu.R
import ani.dantotsu.px
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily

/** A text line whose `text` and `visibility` are observed by the page, mirroring the old TextView API. */
class OfflineLabel(text: String = "") {
    var text by mutableStateOf(text)
    var visibility by mutableIntStateOf(View.VISIBLE)
}

/**
 * Shared page behind the downloaded anime, manga and local media lists: search field, settings
 * (or folder) button, optional anime/manga/novel tabs, list/compact toggle and the two grids.
 */
class OfflinePageHost(
    context: Context,
    hint: String,
    @DrawableRes private val avatarIcon: Int = R.drawable.ic_round_settings_24,
    private val tabNames: List<String>? = null,
    selectedTab: Int = 0,
) {
    var hint by mutableStateOf(hint)
    var selectedTab by mutableIntStateOf(selectedTab)
    var style by mutableIntStateOf(PrefManager.getVal<Int>(PrefName.OfflineView))
    val total = OfflineLabel()
    val empty = OfflineLabel().also { it.visibility = View.GONE }

    /** The old page's `fitsSystemWindows`: kept clear of the status and navigation bars. */
    var fitsSystemWindows by mutableStateOf(false)

    var scrollTopShown by mutableStateOf(false)
    var scrollTopOffset by mutableFloatStateOf(0f)

    var onSearch: (String) -> Unit = {}
    var onAvatar: () -> Unit = {}
    var onTab: (Int) -> Unit = {}
    var onStyle: (Int) -> Unit = {}
    var onScrollTop: () -> Unit = {}

    /** Large rows (style 0). */
    val gridList = GridView(context).apply {
        numColumns = 1
        gravity = android.view.Gravity.CENTER
        horizontalSpacing = 10f.px
        verticalSpacing = 20f.px
        setPadding(25f.px, 0, 25f.px, 0)
        isVerticalScrollBarEnabled = false
        visibility = View.GONE
        layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    /** Compact covers (style 1). */
    val gridCompact = GridView(context).apply {
        numColumns = GridView.AUTO_FIT
        columnWidth = 138f.px
        gravity = android.view.Gravity.CENTER
        horizontalSpacing = (-30f).px
        verticalSpacing = 20f.px
        setPadding((-10f).px, 0, (-10f).px, 0)
        isVerticalScrollBarEnabled = false
        visibility = View.GONE
        layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    val refresh = SwipeRefreshLayout(context).apply {
        addView(FrameLayout(context).apply {
            addView(gridList)
            addView(gridCompact)
        })
    }

    val view: ComposeView = ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent { DantotsuTheme { Page() } }
    }

    @Composable
    private fun Page() {
        val glass = MaterialTheme.colorScheme.background.copy(alpha = 0.16f)
        val insets = if (fitsSystemWindows) Modifier.windowInsetsPadding(WindowInsets.systemBars) else Modifier
        Box(Modifier.fillMaxSize().then(insets)) {
            Column(Modifier.fillMaxSize()) {
                if (tabNames != null) {
                    // the old TabLayout: 48dp, 16dp from the top, primary when picked
                    PrimaryTabRow(
                        selectedTabIndex = selectedTab,
                        modifier = Modifier.padding(top = 16.dp), indicator = { AppTabIndicator(selectedTab) },
                        containerColor = androidx.compose.ui.graphics.Color.Transparent,
                    ) {
                        tabNames.forEachIndexed { i, name ->
                            Tab(
                                selected = selectedTab == i,
                                onClick = { selectedTab = i; onTab(i) },
                                text = { Text(name) },
                                selectedContentColor = MaterialTheme.colorScheme.primary,
                                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(MaterialTheme.padding.extraLarge), verticalAlignment = Alignment.Top) {
                    var query by rememberSaveable { mutableStateOf("") }
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it; onSearch(it) },
                        label = { Text(hint, style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold)) },
                        singleLine = true,
                        shape = RoundedCornerShape(28.dp),
                        textStyle = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        trailingIcon = { Icon(painterResource(R.drawable.ic_round_search_24), null) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = glass, unfocusedContainerColor = glass,
                            unfocusedBorderColor = MaterialTheme.colorScheme.primaryContainer,
                            unfocusedLabelColor = colorResource(R.color.bg_opp),
                            focusedTrailingIconColor = colorResource(R.color.bg_opp),
                            unfocusedTrailingIconColor = colorResource(R.color.bg_opp),
                        ),
                        modifier = Modifier.weight(1f).height(56.dp).padding(end = 8.dp),
                    )
                    Box(
                        Modifier.padding(top = 4.dp).size(52.dp).clip(CircleShape).background(glass)
                            .border(1.dp, MaterialTheme.colorScheme.primaryContainer, CircleShape)
                            .clickable { onAvatar() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(avatarIcon), null, tint = colorResource(R.color.bg_opp))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        total.text, color = MaterialTheme.colorScheme.onBackground,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                        modifier = Modifier.weight(1f),
                    )
                    for ((i, icon) in listOf(R.drawable.ic_round_view_list_24, R.drawable.ic_round_grid_view_24).withIndex()) {
                        Icon(
                            painterResource(icon), null, tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.alpha(if (style == i) 1f else 0.33f)
                                .clickable { style = i; onStyle(i) }.padding(MaterialTheme.padding.small),
                        )
                    }
                }
                if (empty.visibility == View.VISIBLE) {
                    Text(
                        empty.text, color = MaterialTheme.colorScheme.onSurface, fontSize = 18.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(MaterialTheme.padding.medium),
                    )
                }
                // the grid's Compose cells compose under this page, even while GridView measures them detached
                val cellParent = rememberCompositionContext()
                SideEffect { refresh.compositionContext = cellParent }
                AndroidView({ refresh }, Modifier.fillMaxWidth().weight(1f))
            }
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

    fun gridFor(style: Int): GridView = if (style == 0) gridList else gridCompact

    /**
     * Wires search, the list/compact toggle and pull to refresh, and returns the grid to fill.
     * [onGridChanged] gets the other grid when the toggle switches to it.
     */
    fun bindGrid(onSearch: (String) -> Unit, onGridChanged: (GridView) -> Unit, onRefresh: () -> Unit): GridView {
        var current = gridFor(style)
        this.onSearch = onSearch
        onStyle = {
            PrefManager.setVal(PrefName.OfflineView, it)
            current.visibility = View.GONE
            current = gridFor(it)
            onGridChanged(current)
        }
        refresh.setOnChildScrollUpCallback { _, _ -> current.canScrollVertically(-1) }
        refresh.setOnRefreshListener {
            onRefresh()
            refresh.isRefreshing = false
        }
        return current
    }
}

/** Shows the grid, fading its items in. */
fun GridView.showWithFade() {
    visibility = View.VISIBLE
    layoutAnimation = LayoutAnimationController(AlphaAnimation(0f, 1f).apply { duration = 300 })
}
