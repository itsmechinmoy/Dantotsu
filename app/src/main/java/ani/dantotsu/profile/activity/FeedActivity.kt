package ani.dantotsu.profile.activity

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.Fragment
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.initActivity
import ani.dantotsu.profile.activity.ActivityFragment.Companion.ActivityType
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.components.FragmentTabsHost
import ani.dantotsu.ui.components.createAppBottomBar
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import nl.joery.animatedbottombar.AnimatedBottomBar

class FeedActivity : AppCompatActivity() {
    private var selected: Int = 0
    lateinit var navBar: AnimatedBottomBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        val getOne = intent.getIntExtra("activityId", -1)
        navBar = createAppBottomBar().apply {
            listOf(
                Pair(R.drawable.ic_round_person_24, "Following"),
                Pair(R.drawable.ic_globe_24, "Global"),
                Pair(R.drawable.ic_round_comment_24, "Forum"),
            ).forEach { (icon, title) -> addTab(createTab(icon, title)) }
            if (getOne != -1) visibility = android.view.View.GONE
            selectTabAt(selected)
            setOnTabSelectListener(object : AnimatedBottomBar.OnTabSelectListener {
                override fun onTabSelected(
                    lastIndex: Int,
                    lastTab: AnimatedBottomBar.Tab?,
                    newIndex: Int,
                    newTab: AnimatedBottomBar.Tab
                ) {
                    if (newIndex == 2) {
                        startActivity(Intent(this@FeedActivity, ani.dantotsu.forum.ForumActivity::class.java))
                        selectTabAt(lastIndex, false)
                    } else {
                        selected = newIndex
                        tabState.value = newIndex
                    }
                }

                override fun onTabReselected(index: Int, tab: AnimatedBottomBar.Tab) {
                    if (index == 2) {
                        startActivity(Intent(this@FeedActivity, ani.dantotsu.forum.ForumActivity::class.java))
                    }
                }
            })
        }
        setContent {
            DantotsuTheme {
                val current by tabState
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).navigationBarsPadding()) {
                    Box(Modifier.fillMaxWidth().statusBarsPadding().height(48.dp)) {
                        Icon(
                            painterResource(R.drawable.ic_round_arrow_back_ios_new_24), null,
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.align(Alignment.CenterStart).padding(start = 12.dp).clickable { onBackPressedDispatcher.onBackPressed() },
                        )
                        Text(
                            getString(R.string.activities),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp),
                            modifier = Modifier.align(Alignment.CenterStart).padding(start = 44.dp),
                        )
                    }
                    FragmentTabsHost(
                        supportFragmentManager,
                        tabCount = if (getOne != -1) 1 else 2,
                        selected = current,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) { position -> createTab(position, getOne) }
                    AndroidView(factory = { navBar }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }

    private val tabState = mutableStateOf(0)

    private fun createTab(position: Int, activityId: Int): Fragment = when (position) {
        0 -> ActivityFragment.newInstance(
            if (activityId != -1) ActivityType.ONE else ActivityType.USER,
            userId = if (activityId != -1) null else Anilist.userid,
            activityId = activityId
        )
        else -> ActivityFragment.newInstance(ActivityType.GLOBAL, userId = Anilist.userid)
    }

    override fun onResume() {
        super.onResume()
        navBar.selectTabAt(selected)
    }
}
