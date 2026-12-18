package ani.dantotsu.media

import android.os.Bundle
import android.view.Window
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.getThemeColor
import ani.dantotsu.hideSystemBarsExtendView
import ani.dantotsu.media.user.ListAction
import ani.dantotsu.media.user.ListShell
import ani.dantotsu.media.user.ListViewPagerAdapter
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.theme.DantotsuTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CalendarActivity : AppCompatActivity() {
    private val scope = lifecycleScope
    private var selectedTabIdx by mutableIntStateOf(1)
    private var showOnlyLibrary by mutableStateOf(false)
    private var showOnlyDubbed by mutableStateOf(false)
    private val comick = ani.dantotsu.connections.MediaServiceType.current() == ani.dantotsu.connections.MediaServiceType.COMICK
    private var tabTitles by mutableStateOf<List<String>>(emptyList())
    private var pagerAdapter by mutableStateOf<ListViewPagerAdapter?>(null)
    private var loading by mutableStateOf(true)
    private val model: OtherDetailsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()

        val surfaceColor = getThemeColor(com.google.android.material.R.attr.colorSurface)
        window.statusBarColor = surfaceColor
        window.navigationBarColor = surfaceColor
        val immersive = PrefManager.getVal(PrefName.ImmersiveMode) as Boolean
        if (!immersive) {
            window.statusBarColor = ContextCompat.getColor(this, R.color.nav_bg_inv)
        } else {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            hideSystemBarsExtendView()
        }

        setContent {
            DantotsuTheme {
                ListShell(
                    title = getString(R.string.release_calendar),
                    actions = listOfNotNull(
                        ListAction(
                            if (showOnlyLibrary) R.drawable.ic_round_collections_bookmark_24 else R.drawable.ic_round_library_books_24,
                            getString(R.string.listed_in_library),
                        ) {
                            showOnlyLibrary = !showOnlyLibrary
                            scope.launch { model.loadCalendar(showOnlyLibrary, showOnlyDubbed) }
                        },
                        // The dub schedule is keyed by AniList and MAL ids, which Comick's schedule lacks.
                        if (comick) null else ListAction(
                            R.drawable.ic_round_mic_24, getString(R.string.filter_dubbed), if (showOnlyDubbed) 1f else 0.6f
                        ) {
                            showOnlyDubbed = !showOnlyDubbed
                            loading = true
                            ani.dantotsu.snackString(
                                getString(if (showOnlyDubbed) R.string.dub_calendar_on else R.string.dub_calendar_off)
                            )
                            scope.launch { model.loadCalendar(showOnlyLibrary, showOnlyDubbed) }
                        },
                    ),
                    tabs = tabTitles,
                    selectedTab = selectedTabIdx,
                    onTabSelected = { selectedTabIdx = it },
                    adapter = pagerAdapter,
                    loading = loading,
                    // edge-to-edge is forced on new Android, so the bar is padded in both modes
                    topInset = true,
                )
            }
        }

        model.getCalendar().observe(this) {
            if (it != null) {
                loading = false
                val keys = it.keys.toList()
                val values = it.values.toList()
                tabTitles = keys.indices.map { i -> "${keys[i]} (${values[i].size})" }
                if (it.isNotEmpty()) selectedTabIdx = selectedTabIdx.coerceIn(0, it.size - 1)
                pagerAdapter = ListViewPagerAdapter(it.size, true, this, showOnlyDubbed)
            }
        }

        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(true) }
        live.observe(this) {
            if (it) {
                scope.launch {
                    withContext(Dispatchers.IO) { model.loadCalendar(showOnlyLibrary, showOnlyDubbed) }
                    live.postValue(false)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        Refresh.activity.remove(this.hashCode())
    }
}
