package ani.dantotsu.profile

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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import nl.joery.animatedbottombar.AnimatedBottomBar

class ProfileActivity : AppCompatActivity() {
    private var selected by mutableIntStateOf(0)
    private var user by mutableStateOf<Query.UserProfile?>(null)
    private var followerCount by mutableIntStateOf(0)
    private var followingCount by mutableIntStateOf(0)
    private var followLabel by mutableStateOf("")

    /** The bottom tab bar; profile fragments read it to keep their content above it. */
    lateinit var navBar: AnimatedBottomBar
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
                val profile = user
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    if (profile == null) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    } else {
                        ProfileBody(profile, Modifier.weight(1f))
                    }
                    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding()) {
                        if (profile != null) AndroidView({ navBarContainer }, Modifier.fillMaxWidth().height(64.dp))
                    }
                }
            }
        }
        loadUserProfile()
    }

    private fun setupNavBarTabs() {
        navBar = createAppBottomBar().apply {
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            addTab(createTab(R.drawable.ic_round_person_24, "Profile"))
            addTab(createTab(R.drawable.ic_round_filter_24, "Feed"))
            addTab(createTab(R.drawable.ic_stats_24, "Stats"))
            selectTabAt(selected, false)
            setOnTabSelectListener(object : AnimatedBottomBar.OnTabSelectListener {
                override fun onTabSelected(lastIndex: Int, lastTab: AnimatedBottomBar.Tab?, newIndex: Int, newTab: AnimatedBottomBar.Tab) {
                    selected = newIndex
                }
            })
        }
        navBarContainer = FrameLayout(this).apply { addView(navBar) }
    }

    private fun loadUserProfile() {
        lifecycleScope.launch(Dispatchers.IO) {
            val userid = intent.getIntExtra("userId", -1)
            val username = intent.getStringExtra("username") ?: ""
            val respond = when {
                userid > 0 -> Anilist.query.getUserProfile(userid)
                    ?: username.takeIf { it.isNotBlank() }?.let { Anilist.query.getUserProfile(it) }
                username.isNotBlank() -> Anilist.query.getUserProfile(username)
                else -> null
            }
            val loaded = respond?.data?.user
            if (loaded == null) {
                toast("User not found")
                finish()
                return@launch
            }
            withContext(Dispatchers.Main) {
                followerCount = respond.data.followerPage?.pageInfo?.total ?: 0
                followingCount = respond.data.followingPage?.pageInfo?.total ?: 0
                followLabel = followText(loaded)
                user = loaded
            }
        }
    }

    private fun followText(user: Query.UserProfile): String = getString(
        when {
            user.isFollowing && user.isFollower -> R.string.mutual
            user.isFollowing -> R.string.unfollow
            user.isFollowRequested -> R.string.requested_follow
            user.isFollower -> R.string.follows_you
            user.privacy == "FOLLOWER_REQUESTS" || user.isLocked -> R.string.request_to_follow
            else -> R.string.follow
        }
    )

    private fun onFollowClick(user: Query.UserProfile) {
        lifecycleScope.launch(Dispatchers.IO) {
            if (user.isFollowRequested) {
                val cancelled = Anilist.mutation.cancelFollowRequest(user.id)
                if (cancelled != null) {
                    withContext(Dispatchers.Main) {
                        snackString(R.string.success)
                        user.isFollowing = cancelled.isFollowing
                        user.isFollowRequested = cancelled.isFollowRequested
                        followLabel = followText(user)
                    }
                }
            } else {
                val res = Anilist.mutation.toggleFollow(user.id)
                if (res?.data?.toggleFollow != null) {
                    withContext(Dispatchers.Main) {
                        snackString(R.string.success)
                        user.isFollowing = res.data.toggleFollow.isFollowing
                        user.isFollowRequested = res.data.toggleFollow.isFollowRequested
                        followLabel = followText(user)
                    }
                }
            }
        }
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
                Modifier.fillMaxWidth().clipToBounds().layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
                    headerPx = placeable.height
                    val visible = (placeable.height + offsetPx.toInt()).coerceAtLeast(0)
                    layout(placeable.width, visible) { placeable.place(0, offsetPx.toInt()) }
                },
            ) { ProfileHeader(user) }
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

    @Composable
    private fun ProfileHeader(user: Query.UserProfile) {
        val context = this
        var menuOpen by rememberSaveable { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(200.dp + 28.dp)) {
                NetworkImage(user.bannerImage ?: user.avatar?.medium, Modifier.fillMaxSize())
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.background.copy(alpha = 0.9f)))
                    )
                )
                Box(
                    Modifier.statusBarsPadding().padding(start = 20.dp, top = 20.dp).size(32.dp).clip(CircleShape)
                        .background(colorResource(R.color.bg_opp)).clickable { onBackPressedDispatcher.onBackPressed() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_round_close_24), null, tint = colorResource(R.color.bg), modifier = Modifier.size(24.dp))
                }
                Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 20.dp, end = 16.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_round_dots_vertical_24), null, tint = colorResource(R.color.bg_opp),
                        modifier = Modifier.size(32.dp).clickable { menuOpen = true },
                    )
                    DropdownMenu(menuOpen, { menuOpen = false }) {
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
                Column(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(82.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface)) {
                        NetworkImage(user.avatar?.medium, Modifier.fillMaxSize())
                    }
                    Text(
                        user.name, color = MaterialTheme.colorScheme.onBackground, fontSize = 18.sp,
                        modifier = Modifier.padding(top = 10.dp).clickable { copyToClipboard(user.name, true) },
                    )
                    if (user.id != Anilist.userid && Anilist.userid != null) {
                        Button(onClick = { onFollowClick(user) }, modifier = Modifier.padding(top = 4.dp)) { Text(followLabel) }
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 4.dp).offset28(),
            ) {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Counter(followerCount, stringResource(R.string.followers), Modifier.weight(1f)) {
                        ContextCompat.startActivity(
                            context,
                            Intent(context, FollowActivity::class.java).putExtra("title", getString(R.string.followers)).putExtra("userId", user.id),
                            null
                        )
                    }
                    Counter(followingCount, stringResource(R.string.following), Modifier.weight(1f)) {
                        ContextCompat.startActivity(
                            context,
                            Intent(context, FollowActivity::class.java).putExtra("title", "Following").putExtra("userId", user.id),
                            null
                        )
                    }
                    Counter(user.statistics?.anime?.count ?: 0, stringResource(R.string.anime), Modifier.weight(1f)) {
                        ContextCompat.startActivity(
                            context,
                            Intent(context, ListActivity::class.java).putExtra("anime", true).putExtra("userId", user.id).putExtra("username", user.name),
                            null
                        )
                    }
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

    /** The counters card overlaps the banner's bottom edge by 28dp. */
    private fun Modifier.offset28(): Modifier = this.layout { measurable, constraints ->
        val p = measurable.measure(constraints)
        val up = 28.dp.roundToPx()
        layout(p.width, p.height - up) { p.place(0, -up) }
    }

    @Composable
    private fun Counter(count: Int, label: String, modifier: Modifier, onClick: () -> Unit) {
        Column(modifier.clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                count.toString(), color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
            )
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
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
