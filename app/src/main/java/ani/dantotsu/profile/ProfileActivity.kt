package ani.dantotsu.profile

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.draggable
import ani.dantotsu.others.ImageViewDialog
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.statusBarHeight
import ani.dantotsu.blurImage
import com.flaviofaria.kenburnsview.KenBurnsView
import android.widget.ImageView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.derivedStateOf
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.saveable.rememberSaveable
import android.content.Intent
import android.os.Bundle
import android.widget.FrameLayout
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import ani.dantotsu.ui.components.ProgressSpinner
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.copyToClipboard
import ani.dantotsu.initActivity
import ani.dantotsu.util.TextBoxState
import ani.dantotsu.util.customAlertDialog
import ani.dantotsu.util.textBoxView
import ani.dantotsu.media.user.ListActivity
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.profile.activity.ActivityFragment
import ani.dantotsu.profile.activity.ActivityFragment.Companion.ActivityType
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.toast
import ani.dantotsu.ui.components.FragmentTabsHost
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.createAppBottomBar
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.util.customAlertDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ani.dantotsu.ui.components.BottomNavBar

class ProfileActivity : AppCompatActivity() {
    private var selected by mutableIntStateOf(0)
    private val viewModel: UserProfileViewModel by viewModels()

    /** The bottom tab bar; profile fragments read it to keep their content above it. */
    lateinit var navBar: BottomNavBar
    lateinit var navBarContainer: FrameLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        if (savedInstanceState != null) {
            selected = savedInstanceState.getInt("selectedTab", 0)
        }
        setupNavBarTabs()
        setContent {
            DantotsuTheme {
                val profileState by viewModel.state.collectAsState()
                val profile = profileState.user
                val body: @Composable (Modifier) -> Unit = { modifier ->
                    if (profile == null) {
                        Box(modifier, contentAlignment = Alignment.Center) { ProgressSpinner() }
                    } else {
                        ProfileBody(profile, modifier)
                    }
                }
                if (landscape) {
                    // as layout-land had it: the content beside a full-height vertical bar
                    Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        body(Modifier.weight(1f).fillMaxHeight())
                        Box(Modifier.fillMaxHeight().background(MaterialTheme.colorScheme.surface).navigationBarsPadding()) {
                            if (profile != null) AndroidView({ navBarContainer }, Modifier.fillMaxHeight().width(72.dp))
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        body(Modifier.weight(1f).fillMaxWidth())
                        Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding()) {
                            if (profile != null) AndroidView({ navBarContainer }, Modifier.fillMaxWidth().height(64.dp))
                        }
                    }
                }
            }
        }
        viewModel.load(
            intent.getIntExtra("userId", -1),
            intent.getStringExtra("username") ?: "",
        ) {
            toast("User not found")
            finish()
        }
    }

    /** Switches to the Feed tab, for the profile's activity heatmap heading. */
    fun openFeedTab() {
        if (!::navBar.isInitialized) return
        navBar.selectTabAt(1)
        selected = 1
    }

    private val landscape: Boolean
        get() = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

    private fun setupNavBarTabs() {
        navBar = createAppBottomBar().apply {
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            if (landscape) isVerticalBar = true
            addTab(createTab(R.drawable.ic_round_person_24, "Profile"))
            addTab(createTab(R.drawable.ic_round_filter_24, "Feed"))
            addTab(createTab(R.drawable.ic_stats_24, "Stats"))
            selectTabAt(selected, false)
            setOnTabSelectListener(object : BottomNavBar.OnTabSelectListener {
                override fun onTabSelected(lastIndex: Int, lastTab: BottomNavBar.Tab?, newIndex: Int, newTab: BottomNavBar.Tab) {
                    selected = newIndex
                }
            })
        }
        navBarContainer = FrameLayout(this).apply { addView(navBar) }
    }

    @Composable
    private fun ProfileBody(user: Query.UserProfile, modifier: Modifier) {
        // The header collapses as the tab's list scrolls (its views dispatch nested scrolls to us).
        var headerPx by rememberSaveable { mutableIntStateOf(0) }
        var offsetPx by rememberSaveable { mutableFloatStateOf(0f) }
        val connection = remember {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (available.y >= 0f) return Offset.Zero
                    val new = (offsetPx + available.y).coerceIn(-headerPx.toFloat(), 0f)
                    val consumed = new - offsetPx
                    offsetPx = new
                    return Offset(0f, consumed)
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (available.y <= 0f) return Offset.Zero
                    val new = (offsetPx + available.y).coerceIn(-headerPx.toFloat(), 0f)
                    val used = new - offsetPx
                    offsetPx = new
                    return Offset(0f, used)
                }
            }
        }
        Column(modifier.fillMaxWidth().nestedScroll(connection)) {
            Box(
                // the old AppBarLayout also scrolled when the header itself was dragged
                Modifier.fillMaxWidth().draggable(
                    rememberDraggableState { offsetPx = (offsetPx + it).coerceIn(-headerPx.toFloat(), 0f) },
                    Orientation.Vertical,
                ).clipToBounds().layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
                    headerPx = placeable.height
                    val visible = (placeable.height + offsetPx.toInt()).coerceAtLeast(0)
                    layout(placeable.width, visible) { placeable.place(0, offsetPx.toInt()) }
                },
            ) {
                // old onOffsetChanged: past 65% collapsed the header content slides off to the right
                val collapsed by remember { derivedStateOf { headerPx > 0 && -offsetPx * 100 / headerPx >= 65 } }
                ProfileHeader(user, collapsed)
            }
            FragmentTabsHost(supportFragmentManager, 3, selected, Modifier.weight(1f).fillMaxWidth()) { i ->
                createTab(i, user)
            }
        }
    }

    private fun createTab(position: Int, user: Query.UserProfile): Fragment = when (position) {
        0 -> ProfileFragment.newInstance(user)
        1 -> ActivityFragment.newInstance(ActivityType.OTHER_USER, user.id)
        2 -> StatsFragment.newInstance(user)
        else -> ProfileFragment.newInstance(user)
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun ProfileHeader(user: Query.UserProfile, collapsed: Boolean) {
        val profileState by viewModel.state.collectAsState()
        val context = this
        var menuOpen by rememberSaveable { mutableStateOf(false) }
        val statusBar = with(LocalDensity.current) { statusBarHeight.toDp() }
        val animated = remember { PrefManager.getVal<Boolean>(PrefName.BannerAnimations) }
        val speed = remember { PrefManager.getVal<Float>(PrefName.AnimationSpeed) }
        val slide by animateFloatAsState(if (collapsed) 1f else 0f, tween((200 * speed).toInt()), label = "profileSlide")
        val slideOut = Modifier.graphicsLayer { translationX = slide * resources.displayMetrics.widthPixels }
        val banner = user.bannerImage ?: user.avatar?.medium
        Column(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(200.dp + statusBar)) {
                AndroidView(
                    factory = { ctx ->
                        (if (animated) KenBurnsView(ctx) else ImageView(ctx)).apply {
                            scaleType = ImageView.ScaleType.CENTER_CROP
                            blurImage(this, banner)
                        }
                    },
                    update = { (it as? KenBurnsView)?.run { if (collapsed) pause() else resume() } },
                    modifier = Modifier.fillMaxSize().clipToBounds(),
                )
                Box(
                    Modifier.fillMaxSize()
                        .background(
                            Brush.verticalGradient(listOf(colorResource(R.color.nav_bg_inv), MaterialTheme.colorScheme.background))
                        )
                        .combinedClickable(
                            interactionSource = null, indication = null, onClick = {},
                            onLongClick = { ImageViewDialog.newInstance(context, getString(R.string.banner, user.name), banner ?: "") },
                        )
                )
                Column(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).then(slideOut),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(82.dp).clip(ani.dantotsu.ui.components.avatarShape()).combinedClickable(
                            onClick = {},
                            onLongClick = {
                                ImageViewDialog.newInstance(context, getString(R.string.avatar, user.name), user.avatar?.medium ?: "")
                            },
                        )
                    ) {
                        NetworkImage(user.avatar?.medium, Modifier.fillMaxSize())
                    }
                    Text(
                        user.name, color = MaterialTheme.colorScheme.primary,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
                        modifier = Modifier.padding(top = 10.dp).clickable { copyToClipboard(user.name, true) },
                    )
                    if (user.id != Anilist.userid && Anilist.userid != null) {
                        OutlinedButton(
                            onClick = {
                                if (viewModel.requiresFollowRequestNote(user)) {
                                    val noteState = TextBoxState()
                                    customAlertDialog().apply {
                                        setTitle(R.string.request_to_follow)
                                        setCustomView(textBoxView(noteState, getString(R.string.follow_request_note_hint), singleLine = false))
                                        setPosButton(R.string.send_request) {
                                            viewModel.onFollowClick(user, noteState.text.trim().ifBlank { null })
                                        }
                                        setNegButton(R.string.cancel)
                                        show()
                                    }
                                } else {
                                    viewModel.onFollowClick(user)
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.onPrimary,
                                contentColor = colorResource(R.color.bg_opp),
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onPrimary),
                        ) {
                            Text(
                                stringResource(profileState.followLabel),
                                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                            )
                        }
                        user.followRequestNote?.trim()?.takeIf { it.isNotEmpty() }?.let { note ->
                            Text(
                                "\"$note\"",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = TextStyle(fontFamily = PoppinsFamily, fontSize = 12.sp),
                                maxLines = 2,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp, start = 24.dp, end = 24.dp),
                            )
                        }
                    }
                }
                Box(
                    Modifier.statusBarsPadding().padding(20.dp).size(32.dp).clip(CircleShape)
                        .background(colorResource(R.color.nav_bg)).clickable { onBackPressedDispatcher.onBackPressed() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_round_close_24), null, tint = colorResource(R.color.bg_opp), modifier = Modifier.size(24.dp))
                }
                Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 20.dp, end = 16.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_round_dots_vertical_24), null, tint = colorResource(R.color.bg_opp),
                        modifier = Modifier.size(32.dp).clickable { menuOpen = true },
                    )
                    ani.dantotsu.ui.components.AppDropdownMenu(menuOpen, { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.view_on_anilist)) },
                            onClick = { menuOpen = false; openLinkInBrowser(getString(R.string.anilist_link, user.name)) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.share_profile)) },
                            onClick = {
                                menuOpen = false
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, getString(R.string.anilist_link, user.name))
                                }
                                startActivity(Intent.createChooser(share, "Share Profile"))
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.copy_user_id)) },
                            onClick = { menuOpen = false; copyToClipboard(user.id.toString(), true) },
                        )
                        DropdownMenuItem(text = { Text("Block User") }, onClick = { menuOpen = false; confirmBlock(user) })
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 2.dp).then(slideOut),
            ) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    Counter(profileState.followerCount, stringResource(R.string.followers), Modifier.weight(1f)) {
                        ContextCompat.startActivity(
                            context,
                            Intent(context, FollowActivity::class.java).putExtra("title", getString(R.string.followers)).putExtra("userId", user.id),
                            null
                        )
                    }
                    CounterDivider()
                    Counter(profileState.followingCount, stringResource(R.string.following), Modifier.weight(1f)) {
                        ContextCompat.startActivity(
                            context,
                            Intent(context, FollowActivity::class.java).putExtra("title", "Following").putExtra("userId", user.id),
                            null
                        )
                    }
                    CounterDivider()
                    Counter(user.statistics?.anime?.count ?: 0, stringResource(R.string.anime), Modifier.weight(1f)) {
                        ContextCompat.startActivity(
                            context,
                            Intent(context, ListActivity::class.java).putExtra("anime", true).putExtra("userId", user.id).putExtra("username", user.name),
                            null
                        )
                    }
                    CounterDivider()
                    Counter(user.statistics?.manga?.count ?: 0, stringResource(R.string.manga), Modifier.weight(1f)) {
                        ContextCompat.startActivity(
                            context,
                            Intent(context, ListActivity::class.java).putExtra("anime", false).putExtra("userId", user.id).putExtra("username", user.name),
                            null
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun CounterDivider() {
        Box(Modifier.width(3.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
    }

    @Composable
    private fun Counter(count: Int, label: String, modifier: Modifier, onClick: () -> Unit) {
        val style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Column(modifier.clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(count.toString(), color = MaterialTheme.colorScheme.primary, style = style)
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = style)
        }
    }

    private fun confirmBlock(user: Query.UserProfile) {
        if (user.id == Anilist.userid) {
            snackString("Cannot block yourself")
            return
        }
        customAlertDialog().apply {
            setTitle(R.string.warning)
            setMessage("Toggle block status for ${user.name}?")
            setPosButton(R.string.ok) {
                lifecycleScope.launch(Dispatchers.IO) {
                    val success = Anilist.mutation.toggleBlock(user.id)
                    withContext(Dispatchers.Main) {
                        snackString(if (success) "Updated block status" else "Failed to update block status")
                    }
                }
            }
            setNegButton(R.string.cancel)
            show()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("selectedTab", selected)
    }

    override fun onResume() {
        if (this::navBar.isInitialized) {
            navBar.selectTabAt(selected)
        }
        super.onResume()
    }
}
