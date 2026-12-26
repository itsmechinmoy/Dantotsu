package ani.dantotsu

import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.Animatable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnticipateInterpolator
import android.widget.TextView
import androidx.activity.addCallback
import androidx.activity.viewModels
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.animation.doOnEnd
import androidx.core.content.ContextCompat
import androidx.core.view.doOnAttach
import androidx.core.view.updateLayoutParams
import androidx.core.view.updateMargins
import androidx.documentfile.provider.DocumentFile
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.adapter.FragmentStateAdapter
import ani.dantotsu.torrent.TorrentServerManager
import ani.dantotsu.addons.torrent.TorrentServerService
import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mapping.IdMapper
import ani.dantotsu.connections.anilist.AnilistHomeViewModel
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import ani.dantotsu.ui.components.ProgressSpinner
import androidx.compose.material3.Icon
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.ui.adaptive.LocalScreenLayout
import ani.dantotsu.ui.adaptive.ScreenLayout
import ani.dantotsu.ui.adaptive.screenLayout
import ani.dantotsu.ui.components.NavRail
import ani.dantotsu.ui.components.RailState
import ani.dantotsu.ui.components.RailTab
import ani.dantotsu.ui.components.createFloatingBottomBar
import ani.dantotsu.ui.components.railContentStart
import ani.dantotsu.home.openPageSearch
import ani.dantotsu.ui.tv.RailFocus
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.tv.keepFocusOnCurrentPage
import ani.dantotsu.ui.tv.FloatingBarFocus
import ani.dantotsu.util.TextBoxState
import ani.dantotsu.util.textBoxView
import ani.dantotsu.databinding.SplashScreenBinding
import ani.dantotsu.home.AnimeFragment
import ani.dantotsu.home.HomeFragment
import ani.dantotsu.home.LoginFragment
import ani.dantotsu.home.MangaFragment
import ani.dantotsu.home.NoInternet
import ani.dantotsu.home.SearchBottomSheet
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.media.SearchActivity
import ani.dantotsu.settings.DownloadQueueActivity
import ani.dantotsu.notifications.TaskScheduler
import ani.dantotsu.others.CustomBottomDialog
import ani.dantotsu.others.calc.CalcActivity
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.activity.FeedActivity
import ani.dantotsu.profile.notification.NotificationActivity
import ani.dantotsu.settings.AddRepositoryBottomSheet
import ani.dantotsu.settings.ExtensionsActivity
import ani.dantotsu.settings.SettingsDialogFragment
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefManager.asLiveBool
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.saving.SharedPreferenceBooleanLiveData
import ani.dantotsu.settings.saving.internal.PreferenceKeystore
import ani.dantotsu.settings.saving.internal.PreferencePackager
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.util.AudioHelper
import ani.dantotsu.util.Logger
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import eu.kanade.domain.source.service.SourcePreferences
import io.noties.markwon.Markwon
import io.noties.markwon.SoftBreakAddsNewLinePlugin
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ani.dantotsu.ui.components.BottomNavBar
import tachiyomi.core.util.lang.launchIO
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.Serializable


class MainActivity : AppCompatActivity() {
    private lateinit var binding: MainViews
    private lateinit var incognitoLiveData: SharedPreferenceBooleanLiveData
    private val scope = lifecycleScope
    private var load = false
    private var tabsStale = false
    private var suppressTabSelection = false
    private val layout by lazy { screenLayout() }


    @kotlin.OptIn(DelicateCoroutinesApi::class)
    @SuppressLint("InternalInsetResource", "DiscouragedApi")
    private fun checkSecurityAndLauncher(): Boolean {
        if (!isTaskRoot && intent.hasCategory(Intent.CATEGORY_LAUNCHER) && intent.action == Intent.ACTION_MAIN) {
            finish()
            return true
        }
        ThemeManager(this).applyTheme()

        if (!CalcActivity.hasPermission) {
            val pin: String = PrefManager.getVal(PrefName.AppPassword)
            if (pin.isNotEmpty()) {
                ContextCompat.startActivity(
                    this,
                    Intent(this, CalcActivity::class.java)
                        .putExtra("code", pin)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK),
                    null
                )
                finish()
                return true
            }
        }
        return false
    }

    private fun getStatusBarOffset(): Int {
        return try {
            val statusBarHeightId = resources.getIdentifier("status_bar_height", "dimen", "android")
            resources.getDimensionPixelSize(statusBarHeightId)
        } catch (e: Exception) {
            statusBarHeight
        }
    }

    private fun syncRescueIconMargin(incognitoOn: Boolean) {
        binding.rescueStartDp = if (incognitoOn) 54 else 16
    }

    private fun observeIncognitoState(isIncognito: Boolean) {
        if (isIncognito) {
            binding.incognitoVisible = true
            if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) syncRescueIconMargin(true)
        } else {
            binding.incognitoVisible = false
            lifecycleScope.launch {
                delay(200)
                if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) syncRescueIconMargin(false)
            }
        }
    }

    private fun observeRescueState(isRescue: Boolean) {
        if (isRescue) syncRescueIconMargin(PrefManager.getVal(PrefName.Incognito))
        binding.rescueVisible = isRescue
    }

    private fun setupTopOverlayIcons() {
        // The bar lives in the Compose host and isn't attached yet at this point, so use the view we built.
        val bottomNavBar = binding.navbar
        val backgroundDrawable = bottomNavBar.background as? GradientDrawable
        if (backgroundDrawable != null) {
            val currentColor = backgroundDrawable.color?.defaultColor ?: 0
            val semiTransparentColor = (currentColor and 0x00FFFFFF) or 0xF9000000.toInt()
            backgroundDrawable.setColor(semiTransparentColor)
            bottomNavBar.background = backgroundDrawable
        }
        bottomNavBar.background = ContextCompat.getDrawable(this, R.drawable.bottom_nav_gray)

        val offset = getStatusBarOffset()
        binding.topMarginPx = 11 * offset / 12

        syncRescueIconMargin(PrefManager.getVal(PrefName.Incognito))

        incognitoLiveData = PrefManager.getLiveVal(PrefName.Incognito, false).asLiveBool()
        incognitoLiveData.observe(this) { isIncognito ->
            observeIncognitoState(isIncognito)
        }

        val rescueModeLiveData = PrefManager.getLiveVal(PrefName.RescueMode, false).asLiveBool()
        rescueModeLiveData.observe(this) { isRescue ->
            observeRescueState(isRescue)
        }
        incognitoNotification(this)
    }

    private fun setupBackPressHandler() {
        var doubleBackToExitPressedOnce = false
        onBackPressedDispatcher.addCallback(this) {
            if (doubleBackToExitPressedOnce) {
                finish()
            }
            doubleBackToExitPressedOnce = true
            snackString(this@MainActivity.getString(R.string.back_to_exit)).apply {
                this?.addCallback(object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                    override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                        super.onDismissed(transientBottomBar, event)
                        doubleBackToExitPressedOnce = false
                    }
                })
            }
        }
    }

    private fun setupSplashAnimation() {
        lifecycleScope.launch {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                val splash = SplashScreenBinding.inflate(layoutInflater)
                binding.root.addView(splash.root)
                (splash.splashImage.drawable as Animatable).start()
                delay(200)
                ObjectAnimator.ofFloat(splash.root, View.TRANSLATION_Y, 0f, -splash.root.height.toFloat()).apply {
                    interpolator = AnticipateInterpolator()
                    duration = 200L
                    doOnEnd { binding.root.removeView(splash.root) }
                    start()
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splashScreenView ->
                ObjectAnimator.ofFloat(splashScreenView, View.TRANSLATION_Y, 0f, -splashScreenView.height.toFloat()).apply {
                    interpolator = AnticipateInterpolator()
                    duration = 200L
                    doOnEnd { splashScreenView.remove() }
                    start()
                }
            }
        }
    }

    private fun determineInitialTab(fragment: String?): Int {
        val service = MediaServiceType.current()
        if (service == MediaServiceType.EXTENSIONS) {
            return 0
        }
        val shortcutTab = intent.getIntExtra("shortcut_tab", -1).takeIf { it != -1 }
            ?: intent.getStringExtra("shortcut_tab")?.toIntOrNull()
        if (shortcutTab != null && shortcutTab in 0..2) return shortcutTab
        return if (intent.getBooleanExtra("goToHome", false)) {
            1
        } else if (fragment != null) {
            when (fragment) {
                AnimeFragment::class.java.name -> 0
                HomeFragment::class.java.name -> 1
                MangaFragment::class.java.name -> if (service == MediaServiceType.MANGABAKA) 0 else 2
                else -> 1
            }
        } else {
            PrefManager.getVal(PrefName.DefaultStartUpTab)
        }
    }

    fun navigateToTabIndex(index: Int) {
        if (!::binding.isInitialized) return
        val maxIdx = (tabIds.size - 1).coerceAtLeast(0)
        val clamped = index.coerceIn(0, maxIdx)
        selectedOption = clamped
        binding.selectedTab = clamped
        binding.navbar.selectTabAt(clamped)
        binding.viewpager.setCurrentItem(clamped, false)
    }

    private fun attachNavbarTabListener(navbar: BottomNavBar, mainViewPager: androidx.viewpager2.widget.ViewPager2) {
        navbar.setOnTabSelectListener(object : BottomNavBar.OnTabSelectListener {
            override fun onTabSelected(
                lastIndex: Int,
                lastTab: BottomNavBar.Tab?,
                newIndex: Int,
                newTab: BottomNavBar.Tab
            ) {
                binding.selectedTab = newIndex
                if (suppressTabSelection) return
                navbar.animate().translationZ(12f).setDuration(200).start()
                selectedOption = newIndex
                mainViewPager.setCurrentItem(newIndex, false)
                if (newIndex != lastIndex) mainViewPager.playEntranceForPage(newIndex)
            }
        })
    }

    private fun syncNavbarTabs(navbar: BottomNavBar, selectIndex: Int) {
        val service = MediaServiceType.current()
        val tabs = mainTabs(service)
        val maxIdx = (tabs.size - 1).coerceAtLeast(0)
        if (navbar.tag == service && navbar.tabCount == tabs.size) {
            val clamped = selectIndex.coerceIn(0, maxIdx)
            navbar.selectTabAt(clamped, false)
            binding.selectedTab = clamped
            return
        }
        suppressTabSelection = true
        try {
            while (navbar.tabCount > 0) {
                navbar.removeTabAt(0)
            }
            tabIds = tabs.map { it.second }
            val desiredWidthDp = if (tabs.size > 3) 308f else 240f
            navbar.updateLayoutParams {
                width = (desiredWidthDp * resources.displayMetrics.density).toInt()
            }
            navbar.addTabs(tabs.map { (tab, id) -> navbar.createTab(tab.icon, tab.label, id) })
            binding.tabs = tabs.map { it.first }
            navbar.tag = service
            val clamped = selectIndex.coerceIn(0, maxIdx)
            navbar.selectTabAt(clamped, false)
            binding.selectedTab = clamped
        } finally {
            suppressTabSelection = false
        }
        attachNavbarTabListener(navbar, binding.viewpager)
    }

    private var tabIds: List<Int> = emptyList()

    /** The open tab's id, so the side menu's Search and profile act for that page. */
    private val currentTabId get() = tabIds.getOrNull(binding.selectedTab) ?: R.id.home

    /** The tabs of the main screen, shared by the bottom bar and the side menu. */
    private fun mainTabs(service: MediaServiceType): List<Pair<RailTab, Int>> = when (service) {
        MediaServiceType.EXTENSIONS -> listOf(
            RailTab(R.drawable.ic_round_video_library_24, R.string.ext_library) to R.id.ext_library,
            RailTab(R.drawable.ic_round_sync_24, R.string.ext_updates) to R.id.ext_updates,
            RailTab(R.drawable.ic_round_history_24, R.string.ext_history) to R.id.ext_history,
            RailTab(R.drawable.ic_extension, R.string.ext_browse) to R.id.ext_browse,
        )
        MediaServiceType.MANGABAKA -> listOf(
            RailTab(R.drawable.ic_round_import_contacts_24, R.string.manga) to R.id.manga,
            RailTab(R.drawable.ic_round_home_24, R.string.home) to R.id.home,
            RailTab(R.drawable.ic_round_menu_book_24, R.string.novel) to R.id.anime,
        )
        else -> listOf(
            RailTab(R.drawable.ic_round_movie_filter_24, R.string.anime) to R.id.anime,
            RailTab(R.drawable.ic_round_home_24, R.string.home) to R.id.home,
            RailTab(R.drawable.ic_round_import_contacts_24, R.string.manga) to R.id.manga,
        )
    }

    private fun setupBottomNavBar(fragment: String?) {
        binding.root.doOnAttach {
            initActivity(this)
            val preferences: SourcePreferences = Injekt.get()
            if (preferences.animeExtensionUpdatesCount().get() > 0 || preferences.mangaExtensionUpdatesCount().get() > 0) {
                snackString(R.string.extension_updates_available)
                    ?.setDuration(Snackbar.LENGTH_SHORT)
                    ?.setAction(R.string.review) {
                        startActivity(Intent(this, ExtensionsActivity::class.java))
                    }
            }
            window.navigationBarColor = ContextCompat.getColor(this, android.R.color.transparent)
            selectedOption = determineInitialTab(fragment)
            val navbar = binding.navbar
            bottomBar = navbar
            navbar.visibility = View.VISIBLE
            binding.loading = false
            val mainViewPager = binding.viewpager
            mainViewPager.isUserInputEnabled = false
            mainViewPager.offscreenPageLimit = 2
            mainViewPager.adapter = ViewPagerAdapter(supportFragmentManager, lifecycle)
            mainViewPager.setPageTransformer(ZoomOutPageTransformer())
            syncNavbarTabs(navbar, selectedOption)
            if (mainViewPager.currentItem != selectedOption) {
                mainViewPager.setCurrentItem(selectedOption, false)
            }
            // Lift the bar by only the part of the system nav bar the window draws under: when the
            // window already stops above it, adding navBarHeight again floated the bar ~24dp too high.
            binding.root.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                val loc = IntArray(2).also { v.getLocationInWindow(it) }
                val covered = navBarHeight - (v.rootView.height - loc[1] - v.height)
                val pad = covered.coerceIn(0, navBarHeight)
                if (binding.navbarBottomPx != pad) binding.navbarBottomPx = pad
            }
            binding.root.requestLayout()
            if (layout.isBigScreen) railFocus.takeBack(binding.root) else barFocus.takeBack()
        }
    }

    private fun handleStartupExtras(): Boolean {
        val extras = intent.extras ?: return false
        val shortcutAction = extras.getString("shortcut_action")
        if (shortcutAction != null) {
            intent.removeExtra("shortcut_action")
            launchShortcutAction(shortcutAction)
        }
        val fragmentToLoad = extras.getString("FRAGMENT_TO_LOAD")
        val mediaId = extras.getInt("mediaId", -1)
        val commentId = extras.getInt("commentId", -1)
        val activityId = extras.getInt("activityId", -1)

        if (fragmentToLoad != null && mediaId != -1 && commentId != -1) {
            val detailIntent = Intent(this, MediaDetailsActivity::class.java).apply {
                putExtra("FRAGMENT_TO_LOAD", fragmentToLoad)
                putExtra("mediaId", mediaId)
                putExtra("commentId", commentId)
            }
            startActivity(detailIntent)
            return true
        }
        val isRescue = PrefManager.getVal<Boolean>(PrefName.RescueMode)
        if (fragmentToLoad == "FEED" && activityId != -1 && !isRescue) {
            val feedIntent = Intent(this, FeedActivity::class.java).apply {
                putExtra("FRAGMENT_TO_LOAD", "NOTIFICATIONS")
                putExtra("activityId", activityId)
            }
            startActivity(feedIntent)
            return true
        }
        if (fragmentToLoad == "NOTIFICATIONS" && activityId != -1 && !isRescue) {
            Logger.log("MainActivity, onCreate: $activityId")
            val notificationIntent = Intent(this, NotificationActivity::class.java).apply {
                putExtra("activityId", activityId)
            }
            startActivity(notificationIntent)
            return true
        }
        return false
    }

    private fun showOpenLinksPermissionDialog() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!(PrefManager.getVal(PrefName.AllowOpeningLinks) as Boolean)) {
                CustomBottomDialog.newInstance().apply {
                    title = "Allow Dantotsu to automatically open Anilist & MAL Links?"
                    val md = "Open settings & click +Add Links & select Anilist & Mal urls"
                    addView(TextView(this@MainActivity).apply {
                        val markWon = Markwon.builder(this@MainActivity)
                            .usePlugin(SoftBreakAddsNewLinePlugin.create()).build()
                        markWon.setMarkdown(this, md)
                    })
                    setNegativeButton(this@MainActivity.getString(R.string.no)) {
                        PrefManager.setVal(PrefName.AllowOpeningLinks, true)
                        dismiss()
                    }
                    setPositiveButton(this@MainActivity.getString(R.string.yes)) {
                        PrefManager.setVal(PrefName.AllowOpeningLinks, true)
                        tryWith(true) {
                            startActivity(
                                Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS)
                                    .setData(Uri.parse("package:$packageName"))
                            )
                        }
                        dismiss()
                    }
                }.show(supportFragmentManager, "dialog")
            }
        }
    }

    /**
     * The title a notification or link names by id. A positive id is AniList's (or MAL's); a
     * negative one is a Comick or MangaBaka title's own id, as subscriptions and downloads of those
     * carry, and is opened from that service.
     */
    private suspend fun mediaById(id: Int, isMAL: Boolean, mediaType: String?): ani.dantotsu.media.Media? {
        if (id > 0) return Anilist.query.getMedia(id, isMAL, mediaType)
        val hid = PrefManager.getNullableCustomVal(
            ani.dantotsu.connections.comick.ComickQueries.hidKey(id), null, String::class.java
        )
        if (!hid.isNullOrBlank()) {
            val anime = ani.dantotsu.connections.comick.ComickQueries.ANIME
            val manga = ani.dantotsu.connections.comick.ComickQueries.MANGA
            val first = if (mediaType.equals("ANIME", true)) anime else manga
            return ani.dantotsu.connections.comick.Comick.query.titleBySlug(hid, first)
                ?: ani.dantotsu.connections.comick.Comick.query.titleBySlug(hid, if (first == anime) manga else anime)
        }
        val stub = ani.dantotsu.media.Media(
            id = id, origin = ani.dantotsu.connections.MediaServiceType.MANGABAKA.id,
            name = null, nameRomaji = "", userPreferredName = "", isAdult = false,
            manga = ani.dantotsu.media.manga.Manga(),
        )
        // MangaBaka hands back the same object when it has no such series.
        return ani.dantotsu.connections.mangabaka.MangaBaka.query.mediaDetails(stub).takeIf { it !== stub }
    }

    private suspend fun processIntentMedia(model: AnilistHomeViewModel) {
        val id = intent.extras?.getInt("mediaId", 0)?.takeIf { it != 0 }
            ?: intent.extras?.getInt("media", 0) ?: 0
        val isMAL = intent.extras?.getBoolean("mal") ?: false
        val cont = intent.extras?.getBoolean("continue") ?: false
        val mediaType = intent.extras?.getString("mediaType")
        if (id != 0) {
            val media = withContext(Dispatchers.IO) { mediaById(id, isMAL, mediaType) }
            if (media != null) {
                media.cameFromContinue = cont
                startActivity(
                    Intent(this, MediaDetailsActivity::class.java)
                        .putExtra("media", media as Serializable)
                )
            } else {
                snackString(getString(R.string.anilist_not_found))
            }
        }
        val username = intent.extras?.getString("username")
        if (username != null) {
            val nameInt = username.toIntOrNull()
            val targetIntent = Intent(this, ProfileActivity::class.java).apply {
                if (nameInt != null) putExtra("userId", nameInt)
                else putExtra("username", username)
            }
            startActivity(targetIntent)
        }
    }

    private fun initializeAppData(launched: Boolean) {
        val offlineMode: Boolean = PrefManager.getVal(PrefName.OfflineMode)
        val stayOffline = !isOnline(this) && !Anilist.allowOfflineCacheInMain
        if (offlineMode || stayOffline) {
            snackString(getString(R.string.no_internet_connection))
            startActivity(Intent(this, NoInternet::class.java))
            return
        }

        val model: AnilistHomeViewModel by viewModels()
        if (!load && !launched) {
            lifecycleScope.launch(Dispatchers.IO) {
                model.loadMain(this@MainActivity)
                processIntentMedia(model)
            }
            load = true
        }
        showOpenLinksPermissionDialog()
    }

    private fun startBackgroundServices() {
        if (PrefManager.getVal(PrefName.OC)) {
            AudioHelper.run(this, R.raw.audio)
            PrefManager.setVal(PrefName.OC, false)
        }
        val torrentManager = Injekt.get<TorrentServerManager>()
        if (torrentManager.isAvailable() && PrefManager.getVal(PrefName.TorrentEnabled)) {
            launchIO {
                if (!TorrentServerService.isRunning()) {
                    TorrentServerService.start()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSecurityAndLauncher()) return

        val fragment = intent.getStringExtra("FRAGMENT_CLASS_NAME")
        binding = MainViews(this)
        setContentView(binding.root)
        binding.composeHost.setContent {
            DantotsuTheme {
                MainContent(binding, mainActions())
            }
        }

        TaskScheduler.scheduleSingleWork(this)
        IdMapper.warm(this)

        if (Intent.ACTION_VIEW == intent.action) {
            handleViewIntent(intent)
        }

        setupTopOverlayIcons()
        setupBackPressHandler()
        binding.root.isMotionEventSplittingEnabled = false
        setupSplashAnimation()
        setupBottomNavBar(fragment)

        val launched = handleStartupExtras()
        initializeAppData(launched)
        startBackgroundServices()
    }

    private val barFocus by lazy { FloatingBarFocus(this, binding.navbar, { selectedOption }) { binding.viewpager } }
    private val railFocus by lazy { RailFocus(this, binding.rail) { binding.viewpager } }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val used = super.dispatchKeyEvent(event)
        return when {
            !::binding.isInitialized -> used
            layout.isBigScreen -> railFocus.dispatch(event, used)
            else -> barFocus.dispatch(event, used)
        }
    }

    private fun mainActions() = MainActions(
        onRescue = {
            MediaServiceType.select(MediaServiceType.ANILIST)
            serviceChanged()
        },
        // the big-screen pages have no header of their own, so the menu opens the open page's search and settings
        onSearch = {
            when {
                MediaServiceType.current() == MediaServiceType.EXTENSIONS -> navigateToTabIndex(3)
                currentTabId == R.id.anime -> openPageSearch(this, isAnime = true)
                currentTabId == R.id.manga -> openPageSearch(this, isAnime = false)
                else -> SearchBottomSheet.newInstance().show(supportFragmentManager, "search")
            }
        },
        onProfile = {
            val page = when (currentTabId) {
                R.id.anime -> SettingsDialogFragment.Companion.PageType.ANIME
                R.id.manga -> SettingsDialogFragment.Companion.PageType.MANGA
                else -> SettingsDialogFragment.Companion.PageType.HOME
            }
            SettingsDialogFragment.newInstance(page).show(supportFragmentManager, "dialog")
        },
        onSelectTab = { index ->
            binding.navbar.selectTabAt(index)
            // on a TV, choosing a section closes the menu and goes to it
            if (layout == ScreenLayout.TV) binding.viewpager.post { railFocus.focusPage() }
        },
    )

    override fun onRestart() {
        super.onRestart()
        window.navigationBarColor = ContextCompat.getColor(this, android.R.color.transparent)
    }

    override fun onStart() {
        // after super: fragments can only be swapped once the activity has started again
        super.onStart()
        if (tabsStale) reloadTabs()
    }

    /** The tracking service changed (AniList / MyAnimeList): rebuild the tabs in place instead of restarting. */
    fun serviceChanged() {
        tabsStale = true
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) reloadTabs()
    }

    private fun reloadTabs() {
        tabsStale = false
        if (!::binding.isInitialized || binding.viewpager.adapter == null) return
        val pager = binding.viewpager
        val service = MediaServiceType.current()
        val maxIdx = if (service == MediaServiceType.EXTENSIONS) 3 else 2
        val current = if (service == MediaServiceType.EXTENSIONS) 0 else pager.currentItem.coerceIn(0, maxIdx)
        selectedOption = current
        pager.adapter = null
        val tabs = supportFragmentManager.fragments.filter { it.tag?.matches(Regex("f\\d+")) == true }
        if (tabs.isNotEmpty()) {
            supportFragmentManager.beginTransaction().apply { tabs.forEach { remove(it) } }.commitNow()
        }
        // the tabs keep their lists in activity-scoped models; drop them so the new tabs load again
        viewModelStore.clear()
        pager.offscreenPageLimit = 2
        pager.adapter = ViewPagerAdapter(supportFragmentManager, lifecycle)
        syncNavbarTabs(binding.navbar, current)
        pager.setCurrentItem(current, false)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val margin = if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) 8 else 32
        binding.incognitoStartDp = margin
    }

    private fun isTorrentUri(uri: Uri, intent: Intent): Boolean {
        val schemeLower = uri.scheme?.lowercase() ?: ""
        return schemeLower == "magnet" || uri.toString().endsWith(".torrent", ignoreCase = true) || intent.type == "application/x-bittorrent"
    }

    private fun handleTorrentIntent(uri: Uri): Boolean {
        ani.dantotsu.torrent.DirectTorrentBottomSheet.newInstance(uri.toString())
            .show(supportFragmentManager, "DirectTorrentBottomSheet")
        return true
    }

    private fun resolveRepoPref(schemeLower: String, uri: Uri): Pair<PrefName, String> {
        return when (schemeLower) {
            "tachiyomi", "mihon" -> PrefName.MangaExtensionRepos to "Manga"
            "aniyomi" -> PrefName.AnimeExtensionRepos to "Anime"
            "novelyomi" -> PrefName.NovelExtensionRepos to "Novel"
            "dantotsu" -> {
                when (uri.getQueryParameter("type")?.lowercase()) {
                    "anime" -> PrefName.AnimeExtensionRepos to "Anime"
                    "novel" -> PrefName.NovelExtensionRepos to "Novel"
                    else -> PrefName.MangaExtensionRepos to "Manga"
                }
            }
            else -> throw Exception("Invalid scheme")
        }
    }

    private fun handleRepoImport(uri: Uri, schemeLower: String): Boolean {
        val isRepoHost = uri.host == "add-repo" || uri.host == "extension-store"
        val supportedSchemes = setOf("tachiyomi", "aniyomi", "novelyomi", "mihon", "dantotsu")
        if (!isRepoHost || schemeLower !in supportedSchemes) return false

        val url = uri.getQueryParameter("url")
        if (url.isNullOrBlank()) {
            toast("Missing repository URL")
            return true
        }
        val (prefName, name) = resolveRepoPref(schemeLower, uri)
        val savedRepos: Set<String> = PrefManager.getVal(prefName)
        val newRepos = savedRepos.toMutableSet()
        AddRepositoryBottomSheet.addRepoWarning(this) {
            newRepos.add(url)
            PrefManager.setVal(prefName, newRepos)
            toast("$name Extension Repo added")
        }
        return true
    }

    private fun handleSettingsFileImport(uri: Uri, intent: Intent) {
        if (intent.type == null) return
        val name = DocumentFile.fromSingleUri(this, uri)?.name
            ?: uri.lastPathSegment
            ?: "settings"
        val isEncrypted = name.endsWith(".sani", ignoreCase = true)
        val isPlain = name.endsWith(".ani", ignoreCase = true)
        if (!isEncrypted && !isPlain) {
            toast("Invalid file type")
            return
        }
        val jsonString = contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw Exception("Error reading file")
        if (isEncrypted) {
            unpackEncryptedSettings(jsonString)
        } else {
            unpackPlainSettings(jsonString)
        }
    }

    private fun unpackPlainSettings(jsonString: ByteArray) {
        val decryptedJson = jsonString.toString(Charsets.UTF_8)
        if (PreferencePackager.unpack(decryptedJson)) {
            val newIntent = Intent(this, this.javaClass)
            this.finish()
            startActivity(newIntent)
        }
    }

    private fun unpackEncryptedSettings(jsonString: ByteArray) {
        passwordAlertDialog { password ->
            if (password != null) {
                val salt = jsonString.copyOfRange(0, 16)
                val encrypted = jsonString.copyOfRange(16, jsonString.size)
                val decryptedJson = try {
                    PreferenceKeystore.decryptWithPassword(password, encrypted, salt)
                } catch (e: Exception) {
                    toast("Incorrect password")
                    return@passwordAlertDialog
                }
                if (PreferencePackager.unpack(decryptedJson)) {
                    val newIntent = Intent(this, this.javaClass)
                    this.finish()
                    startActivity(newIntent)
                }
            } else {
                toast("Password cannot be empty")
            }
        }
    }

    private fun handleViewIntent(intent: Intent) {
        val uri: Uri = intent.data ?: return
        try {
            if (isTorrentUri(uri, intent)) {
                handleTorrentIntent(uri)
                return
            }
            val schemeLower = uri.scheme?.lowercase() ?: ""
            if (handleRepoImport(uri, schemeLower)) {
                return
            }
            if (schemeLower == "dantotsu" || schemeLower == "dartotsu") {
                startActivity(Intent(this, ani.dantotsu.connections.anilist.UrlMedia::class.java).setData(uri))
                return
            }
            handleSettingsFileImport(uri, intent)
        } catch (e: Exception) {
            e.printStackTrace()
            toast("Error importing settings")
        }
    }

    private fun passwordAlertDialog(callback: (CharArray?) -> Unit) {
        val password = CharArray(16).apply { fill('0') }

        // Inflate the dialog layout
        val box = TextBoxState()
        val dialogView = textBoxView(box, "Password", getString(R.string.enter_password_to_decrypt_file))
        customAlertDialog().apply {
            setTitle("Enter Password")
            setCustomView(dialogView)
            setPosButton(R.string.yes) {
                if (box.text.isNotBlank()) {
                    box.text.trim().toCharArray(password)
                    callback(password)
                } else {
                    toast("Password cannot be empty")
                }
            }
            setNegButton(R.string.cancel) {
                password.fill('0')
                callback(null)
            }
            show()
        }
    }

    //ViewPager
    private class ViewPagerAdapter(fragmentManager: FragmentManager, lifecycle: Lifecycle) :
        FragmentStateAdapter(fragmentManager, lifecycle) {

        override fun getItemCount(): Int =
            if (MediaServiceType.current() == MediaServiceType.EXTENSIONS) 4 else 3

        override fun createFragment(position: Int): Fragment {
            val service = MediaServiceType.current()
            if (service == MediaServiceType.EXTENSIONS) {
                return when (position) {
                    0 -> ani.dantotsu.extensions.ui.ExtensionLibraryFragment()
                    1 -> ani.dantotsu.extensions.ui.ExtensionUpdatesFragment()
                    2 -> ani.dantotsu.extensions.ui.ExtensionHistoryFragment()
                    else -> ani.dantotsu.extensions.ui.ExtensionBrowseFragment()
                }
            }
            when (position) {
                0 -> return if (service == MediaServiceType.MANGABAKA) {
                    MangaFragment.newInstance(isNovel = false)
                } else {
                    AnimeFragment()
                }
                1 -> return when (service) {
                    MediaServiceType.MAL -> {
                        val hasMalLogin = PrefManager.getVal(PrefName.MALUserName, null as String?).let { !it.isNullOrBlank() }
                        if (hasMalLogin) HomeFragment() else LoginFragment()
                    }
                    MediaServiceType.MANGABAKA -> {
                        if (ani.dantotsu.connections.mangabaka.MangaBaka.token != null) HomeFragment() else LoginFragment()
                    }
                    MediaServiceType.COMICK -> {
                        if (ani.dantotsu.connections.comick.Comick.token != null) HomeFragment() else LoginFragment()
                    }
                    MediaServiceType.ANILIST, MediaServiceType.EXTENSIONS -> {
                        if (Anilist.token != null) HomeFragment() else LoginFragment()
                    }
                }
                2 -> return if (service == MediaServiceType.MANGABAKA) {
                    MangaFragment.newInstance(isNovel = true)
                } else {
                    MangaFragment.newInstance(isNovel = false)
                }
            }
            return LoginFragment()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("goToHome", false)) {
            selectedOption = 1
            binding.navbar.selectTabAt(1)
            binding.viewpager.setCurrentItem(1, false)
        }
        if (Intent.ACTION_VIEW == intent.action) {
            handleViewIntent(intent)
        }
        handleIncomingExtras(intent)
    }

    private fun handleIncomingExtras(targetIntent: Intent) {
        val extras = targetIntent.extras ?: return
        handleShortcutExtras(targetIntent, extras)
        if (handleNotificationExtra(extras)) return
        handleMediaOrProfileExtra(extras)
    }

    private fun launchShortcutAction(action: String) {
        when (action) {
            "search" -> startActivity(Intent(this, SearchActivity::class.java))
            "downloads" -> startActivity(Intent(this, DownloadQueueActivity::class.java))
            "remote" -> startActivity(Intent(this, ani.dantotsu.connections.remote.PhoneRemoteActivity::class.java))
        }
    }

    private fun handleShortcutExtras(targetIntent: Intent, extras: android.os.Bundle) {
        val shortcutAction = extras.getString("shortcut_action")
        if (shortcutAction != null) {
            targetIntent.removeExtra("shortcut_action")
            launchShortcutAction(shortcutAction)
        }
        val shortcutTab = extras.getInt("shortcut_tab", -1).takeIf { it != -1 }
            ?: extras.getString("shortcut_tab")?.toIntOrNull()
        if (shortcutTab != null && shortcutTab in 0..2) {
            targetIntent.removeExtra("shortcut_tab")
            selectedOption = shortcutTab
            binding.navbar.selectTabAt(shortcutTab)
            binding.viewpager.setCurrentItem(shortcutTab, false)
        }
    }

    private fun handleNotificationExtra(extras: android.os.Bundle): Boolean {
        val fragmentToLoad = extras.getString("FRAGMENT_TO_LOAD")
        val mediaId = extras.getInt("mediaId", -1)
        val commentId = extras.getInt("commentId", -1)
        val activityId = extras.getInt("activityId", -1)
        val isRescue = PrefManager.getVal<Boolean>(PrefName.RescueMode)

        return when {
            fragmentToLoad != null && mediaId != -1 && commentId != -1 -> {
                startActivity(
                    Intent(this, MediaDetailsActivity::class.java).apply {
                        putExtra("FRAGMENT_TO_LOAD", fragmentToLoad)
                        putExtra("mediaId", mediaId)
                        putExtra("commentId", commentId)
                    }
                )
                true
            }
            fragmentToLoad == "FEED" && activityId != -1 && !isRescue -> {
                startActivity(
                    Intent(this, FeedActivity::class.java).apply {
                        putExtra("FRAGMENT_TO_LOAD", "NOTIFICATIONS")
                        putExtra("activityId", activityId)
                    }
                )
                true
            }
            fragmentToLoad == "NOTIFICATIONS" && activityId != -1 && !isRescue -> {
                startActivity(
                    Intent(this, NotificationActivity::class.java).apply {
                        putExtra("activityId", activityId)
                    }
                )
                true
            }
            else -> false
        }
    }

    private fun handleMediaOrProfileExtra(extras: android.os.Bundle) {
        val id = extras.getInt("mediaId", 0).takeIf { it != 0 }
            ?: extras.getInt("media", 0)
        if (id != 0) {
            val isMAL = extras.getBoolean("mal", false)
            val cont = extras.getBoolean("continue", false)
            val mediaType = extras.getString("mediaType")
            scope.launch(Dispatchers.IO) {
                val media = mediaById(id, isMAL, mediaType)
                if (media != null) {
                    media.cameFromContinue = cont
                    startActivity(
                        Intent(this@MainActivity, MediaDetailsActivity::class.java)
                            .putExtra("media", media as java.io.Serializable)
                    )
                } else {
                    snackString(this@MainActivity.getString(R.string.anilist_not_found))
                }
            }
        }
        val username = extras.getString("username") ?: return
        val intent = Intent(this@MainActivity, ProfileActivity::class.java).apply {
            val nameInt = username.toIntOrNull()
            if (nameInt != null) putExtra("userId", nameInt) else putExtra("username", username)
        }
        startActivity(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::binding.isInitialized) {
            binding.viewpager.adapter = null
        }
        clearBottomBar()
    }
}

/** The views the screen is made of; the pager and the nav bar are created up front because the tabs drive them directly. */
internal class MainViews(context: android.content.Context) {
    val root = android.widget.FrameLayout(context)
    val composeHost = ComposeView(context)
    val viewpager = ViewPager2(context).also { it.keepFocusOnCurrentPage() }
    val navbar = context.createFloatingBottomBar(R.menu.bottom_navbar_menu, 240).apply {
        id = R.id.navbar
        visibility = View.GONE
    }
    val navbarContainer = android.widget.FrameLayout(context).apply { addView(navbar) }

    var loading by mutableStateOf(true)
    var incognitoVisible by mutableStateOf(false)
    var rescueVisible by mutableStateOf(false)
    var incognitoStartDp by mutableIntStateOf(16)
    var rescueStartDp by mutableIntStateOf(16)
    var topMarginPx by mutableIntStateOf(0)
    var navbarBottomPx by mutableIntStateOf(0)

    // the side menu that stands in for the bottom bar on tablets and TVs
    val rail = RailState()
    var tabs by mutableStateOf(emptyList<RailTab>())
    var selectedTab by mutableIntStateOf(0)

    init {
        root.addView(
            composeHost,
            android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT),
        )
    }
}

/** What the main screen's own controls do, so the layouts don't each need the activity. */
internal class MainActions(
    val onRescue: () -> Unit,
    val onSearch: () -> Unit,
    val onProfile: () -> Unit,
    val onSelectTab: (Int) -> Unit,
)

@androidx.compose.runtime.Composable
private fun MainContent(views: MainViews, actions: MainActions) {
    val layout = LocalScreenLayout.current
    // the badges sit beside the side menu, not on it
    val badgeShift = if (layout.isBigScreen) railContentStart(layout) else 0.dp
    Box(Modifier.fillMaxSize()) {
        if (views.loading) ProgressSpinner(Modifier.align(Alignment.Center))
        if (layout.isBigScreen) BigScreenFrame(views, layout, actions) else PhoneFrame(views)
        val top = with(LocalDensity.current) { views.topMarginPx.toDp() }
        OverlayBadge(
            visible = views.incognitoVisible, start = badgeShift + views.incognitoStartDp.dp, top = top,
            container = colorResource(R.color.bg_opp), content = colorResource(R.color.bg),
            icon = R.drawable.ic_incognito_24, onClick = null,
        )
        OverlayBadge(
            visible = views.rescueVisible, start = badgeShift + views.rescueStartDp.dp, top = top,
            container = androidx.compose.material3.MaterialTheme.colorScheme.primaryContainer,
            content = androidx.compose.material3.MaterialTheme.colorScheme.onPrimaryContainer,
            icon = R.drawable.ic_myanimelist, onClick = actions.onRescue,
        )
    }
}

/** The phone layout: the pages with the bottom bar floating over them. */
@androidx.compose.runtime.Composable
private fun PhoneFrame(views: MainViews) {
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize()) {
        AndroidView({ views.viewpager }, Modifier.fillMaxSize())
        AndroidView(
            { views.navbarContainer },
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = with(density) { views.navbarBottomPx.toDp() }),
        )
    }
}

/** Tablets and TVs: the pages beside the side menu. */
@androidx.compose.runtime.Composable
private fun BigScreenFrame(views: MainViews, layout: ScreenLayout, actions: MainActions) {
    Box(Modifier.fillMaxSize()) {
        AndroidView({ views.viewpager }, Modifier.fillMaxSize().padding(start = railContentStart(layout)))
        NavRail(
            state = views.rail,
            tabs = views.tabs,
            selected = views.selectedTab,
            layout = layout,
            onSelect = actions.onSelectTab,
            onSearch = actions.onSearch,
            onProfile = actions.onProfile,
        )
    }
}

@androidx.compose.runtime.Composable
private fun OverlayBadge(
    visible: Boolean, start: androidx.compose.ui.unit.Dp, top: androidx.compose.ui.unit.Dp,
    container: Color, content: Color, icon: Int, onClick: (() -> Unit)?,
) {
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(tween(200)) { -it * 2 },
            exit = slideOutVertically(tween(200)) { -it * 2 },
            modifier = Modifier.align(Alignment.TopStart).padding(start = start, top = top + 0.dp),
        ) {
            Box(
                Modifier.size(30.dp).clip(CircleShape).background(container)
                    .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(icon), null, tint = content, modifier = Modifier.size(24.dp))
            }
        }
    }
}
