package ani.dantotsu.profile.notification

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.ui.components.FragmentTabsHost
import ani.dantotsu.ui.components.createAppBottomBar
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.initActivity
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.COMMENT
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.MEDIA
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.ONE
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.SUBSCRIPTION
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.USER
import ani.dantotsu.profile.notification.NotificationFragment.Companion.newInstance
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import nl.joery.animatedbottombar.AnimatedBottomBar

class NotificationActivity : AppCompatActivity() {
    private var selected: Int = 0
    lateinit var navBar: AnimatedBottomBar
    private val CommentsEnabled = PrefManager.getVal<Int>(PrefName.CommentsEnabled) == 1
    private var userCount: Int = 0
    private var mediaCount: Int = 0
    private var subsCount: Int = 0
    private var commentCount: Int = 0
    private var userTab: AnimatedBottomBar.Tab? = null
    private var mediaTab: AnimatedBottomBar.Tab? = null
    private var subsTab: AnimatedBottomBar.Tab? = null
    private var commentTab: AnimatedBottomBar.Tab? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        navBar = createAppBottomBar()

        updateCounts()

        val tabs = mutableListOf(
            Pair(R.drawable.ic_round_person_24, "User"),
            Pair(R.drawable.ic_round_movie_filter_24, "Media"),
            Pair(R.drawable.ic_round_notifications_active_24, "Subs")
        )
        if (CommentsEnabled) {
            tabs.add(Pair(R.drawable.ic_round_comment_24, "Comments"))
        }

        tabs.forEachIndexed { index, (icon, title) ->
            val tab = navBar.createTab(icon, title)
            when (index) {
                0 -> {
                    userTab = tab
                    if (userCount > 0) tab.badge = AnimatedBottomBar.Badge("$userCount")
                }
                1 -> {
                    mediaTab = tab
                    if (mediaCount > 0) tab.badge = AnimatedBottomBar.Badge("$mediaCount")
                }
                2 -> {
                    subsTab = tab
                    if (subsCount > 0) tab.badge = AnimatedBottomBar.Badge("$subsCount")
                }
                3 -> {
                    commentTab = tab
                    if (commentCount > 0) tab.badge = AnimatedBottomBar.Badge("$commentCount")
                }
            }
            navBar.addTab(tab)
        }

        val getOne = intent.getIntExtra("activityId", -1)
        if (getOne != -1) navBar.isVisible = false
        val countResetCallback: (NotificationFragment.Companion.NotificationType, Boolean) -> Unit = { type, reset ->
            if (reset) {
                when (type) {
                    USER -> {
                        userCount = 0
                        userTab?.badge = null
                    }
                    MEDIA -> {
                        mediaCount = 0
                        mediaTab?.badge = null
                    }
                    SUBSCRIPTION -> {
                        subsCount = 0
                        subsTab?.badge = null
                    }
                    COMMENT -> {
                        commentCount = 0
                        if (CommentsEnabled) commentTab?.badge = null
                    }
                    ONE -> {}
                }
                saveCounts()
            }
        }
        navBar.selectTabAt(selected)
        navBar.setOnTabSelectListener(object : AnimatedBottomBar.OnTabSelectListener {
            override fun onTabSelected(
                lastIndex: Int,
                lastTab: AnimatedBottomBar.Tab?,
                newIndex: Int,
                newTab: AnimatedBottomBar.Tab
            ) {
                selected = newIndex
                tabState.intValue = newIndex
            }
        })
        setContent {
            DantotsuTheme {
                val current = tabState.intValue
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).navigationBarsPadding()) {
                    Box(Modifier.fillMaxWidth().statusBarsPadding().height(48.dp)) {
                        Icon(
                            painterResource(R.drawable.ic_round_arrow_back_ios_new_24), null,
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.align(Alignment.CenterStart).padding(start = 12.dp).clickable { onBackPressedDispatcher.onBackPressed() },
                        )
                        Text(
                            getString(R.string.notifications),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp),
                            modifier = Modifier.align(Alignment.CenterStart).padding(start = 44.dp),
                        )
                    }
                    FragmentTabsHost(
                        supportFragmentManager,
                        tabCount = if (getOne != -1) 1 else if (CommentsEnabled) 4 else 3,
                        selected = current,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        onShown = { position, _ -> fragments[position]?.onVisible() },
                    ) { position ->
                        val fragment = when (position) {
                            0 -> newInstance(if (getOne != -1) ONE else USER, getOne, countResetCallback)
                            1 -> newInstance(MEDIA, countResetCallback = countResetCallback)
                            2 -> newInstance(SUBSCRIPTION, countResetCallback = countResetCallback)
                            3 -> newInstance(COMMENT, countResetCallback = countResetCallback)
                            else -> newInstance(MEDIA, countResetCallback = countResetCallback)
                        }
                        fragments[position] = fragment
                        fragment
                    }
                    AndroidView(factory = { navBar }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }

    private val tabState = androidx.compose.runtime.mutableIntStateOf(0)

    private fun updateCounts() {
        userCount = PrefManager.getVal(PrefName.UnreadUserNotifications, 0)
        mediaCount = PrefManager.getVal(PrefName.UnreadMediaNotifications, 0)
        subsCount = PrefManager.getVal(PrefName.UnreadSubscriptionNotifications, 0)
        commentCount = PrefManager.getVal(PrefName.UnreadCommentNotifications, 0)
    }

    private fun saveCounts() {
        PrefManager.setVal(PrefName.UnreadUserNotifications, userCount)
        PrefManager.setVal(PrefName.UnreadMediaNotifications, mediaCount)
        PrefManager.setVal(PrefName.UnreadSubscriptionNotifications, subsCount)
        PrefManager.setVal(PrefName.UnreadCommentNotifications, commentCount)
        Anilist.unreadNotificationCount = subsCount + commentCount
    }

    override fun onResume() {
        super.onResume()
        if (this::navBar.isInitialized) {
            updateCounts()
            if (userCount > 0) userTab?.badge = AnimatedBottomBar.Badge("$userCount") else userTab?.badge = null
            if (mediaCount > 0) mediaTab?.badge = AnimatedBottomBar.Badge("$mediaCount") else mediaTab?.badge = null
            if (subsCount > 0) subsTab?.badge = AnimatedBottomBar.Badge("$subsCount") else subsTab?.badge = null
            if (CommentsEnabled) {
                if (commentCount > 0) commentTab?.badge = AnimatedBottomBar.Badge("$commentCount") else commentTab?.badge = null
            }
            navBar.selectTabAt(selected)
        }
    }
    val fragments = mutableMapOf<Int, NotificationFragment>()
}
