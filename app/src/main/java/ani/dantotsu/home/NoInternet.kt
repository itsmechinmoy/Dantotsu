package ani.dantotsu.home

import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnAttach
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.download.anime.OfflineAnimeFragment
import ani.dantotsu.download.manga.OfflineMangaFragment
import ani.dantotsu.initActivity
import ani.dantotsu.offline.LocalFragment
import ani.dantotsu.offline.OfflineFragment
import ani.dantotsu.selectedOption
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.components.FragmentTabsHost
import ani.dantotsu.ui.components.createFloatingBottomBar
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.tv.FloatingBarFocus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import nl.joery.animatedbottombar.AnimatedBottomBar

class NoInternet : AppCompatActivity() {
    private val tabState = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()

        var doubleBackToExitPressedOnce = false
        onBackPressedDispatcher.addCallback(this) {
            if (doubleBackToExitPressedOnce) {
                finishAffinity()
            }
            doubleBackToExitPressedOnce = true
            snackString(this@NoInternet.getString(R.string.back_to_exit))
            lifecycleScope.launch {
                delay(2000)
                doubleBackToExitPressedOnce = false
            }
        }

        val navbar = createFloatingBottomBar(R.menu.bottom_navbar_offline_menu, 300)
        ani.dantotsu.bottomBar = navbar
        navbar.setOnTabSelectListener(object : AnimatedBottomBar.OnTabSelectListener {
            override fun onTabSelected(
                lastIndex: Int,
                lastTab: AnimatedBottomBar.Tab?,
                newIndex: Int,
                newTab: AnimatedBottomBar.Tab
            ) {
                navbar.animate().translationZ(12f).setDuration(200).start()
                selectedOption = newIndex
                tabState.intValue = newIndex
            }
        })

        setContent {
            DantotsuTheme {
                Box(Modifier.fillMaxSize()) {
                    FragmentTabsHost(
                        supportFragmentManager,
                        tabCount = 3,
                        selected = tabState.intValue,
                        modifier = Modifier.fillMaxSize(),
                    ) { position -> createTab(position) }
                    AndroidView(
                        factory = { ctx -> FrameLayout(ctx).apply { addView(navbar) } },
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding(),
                    )
                }
            }
        }

        findViewById<android.view.View>(android.R.id.content).doOnAttach {
            initActivity(this)
            selectedOption = PrefManager.getVal(PrefName.DefaultStartUpTab)
            tabState.intValue = selectedOption
            navbar.selectTabAt(selectedOption)
            barFocus = FloatingBarFocus(this, navbar, { selectedOption }) { findViewById(R.id.tabsFragmentContainer) }
            barFocus?.takeBack()
        }
    }

    private var barFocus: FloatingBarFocus? = null

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val used = super.dispatchKeyEvent(event)
        return barFocus?.dispatch(event, used) ?: used
    }

    override fun onDestroy() {
        super.onDestroy()
        ani.dantotsu.clearBottomBar()
    }

    private fun createTab(position: Int): Fragment = when (position) {
        0 -> OfflineAnimeFragment()
        1 -> LocalFragment()
        2 -> OfflineMangaFragment()
        else -> OfflineFragment()
    }
}
