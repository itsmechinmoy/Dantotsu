package ani.dantotsu.settings

import android.content.Context
import android.content.Intent
import android.os.Build.BRAND
import android.os.Build.DEVICE
import android.os.Build.SUPPORTED_ABIS
import android.os.Build.VERSION.CODENAME
import android.os.Build.VERSION.RELEASE
import android.os.Build.VERSION.SDK_INT
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.BuildConfig
import ani.dantotsu.Mapper
import ani.dantotsu.R
import ani.dantotsu.client
import ani.dantotsu.copyToClipboard
import ani.dantotsu.initActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.others.AppUpdater
import ani.dantotsu.others.CustomBottomDialog
import ani.dantotsu.settings.rows.ScreenItems
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.SettingsHomeActions
import ani.dantotsu.settings.rows.SettingsHomeContent
import ani.dantotsu.settings.rows.SettingsScreenActivity
import ani.dantotsu.settings.rows.withVersionClick
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.settings.rows.SettingsHost
import ani.dantotsu.settings.rows.SettingsIndex
import ani.dantotsu.settings.rows.actionRow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.screens.SettingsScreens
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.startMainActivity
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.toast
import ani.dantotsu.util.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.random.Random


class SettingsActivity : AppCompatActivity(), SettingsHost {
    override val activity: AppCompatActivity get() = this

    /** The home list has no state of its own to re-read. */
    override fun refresh() {}

    private var cursedCounter = 0
    private var query by mutableStateOf("")
    private var versionText by mutableStateOf("")
    private var outdated by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        versionText = getString(R.string.version_current, BuildConfig.VERSION_NAME)
        checkIfOutdated()

        // Settings groups, split into Account, Content and App sections.
        val items = ScreenItems.build(homeSections(), emptySet())
        val density = resources.displayMetrics.density
        val actions = SettingsHomeActions(
            onBack = ::backFromSearch,
            onLogoClick = ::onLogoClick,
            onLogoLongClick = if (BuildConfig.FLAVOR.contains("fdroid")) null else { {
                lifecycleScope.launch(Dispatchers.IO) { AppUpdater.check(this@SettingsActivity, true) }
                Unit
            } },
            onCoffee = ::openCoffee,
            onDiscord = { openLinkInBrowser(getString(R.string.discord)) },
            onForgejo = { openLinkInBrowser(getString(R.string.github)) },
            onVersionClick = null,
            onResultClick = { item ->
                startActivity(
                    Intent(this, item.targetActivity)
                        .putExtra(SettingsScreenActivity.EXTRA_ROW, item.rowId)
                )
            },
            onVersionLongClick = {
                copyToClipboard(getDeviceInfo(), false)
                toast(getString(R.string.copied_device_info))
            },
        )
        setContent {
            DantotsuTheme {
                val results = remember(query) {
                    val q = query.trim()
                    if (q.isEmpty()) emptyList() else searchSettings(this, q)
                }
                SettingsHomeContent(
                    items = items,
                    host = this,
                    query = query,
                    onQueryChange = { query = it },
                    results = results,
                    versionText = versionText,
                    topInset = (statusBarHeight / density).dp,
                    bottomInset = (navBarHeight / density).dp,
                    actions = if (outdated) actions.withVersionClick {
                        openLinkInBrowser("https://github.com/itsmechinmoy/dantotsu-updater/releases/latest")
                    } else actions,
                )
            }
        }
        maybeAskForDonation()
    }

    private fun backFromSearch() {
        if (query.isNotBlank()) {
            query = ""
        } else if (PrefManager.getCustomVal("reload", false)) {
            startMainActivity(this)
            PrefManager.setCustomVal("reload", false)
        } else {
            finish()
        }
    }

    private fun openCoffee() = openLinkInBrowser(getString(R.string.coffee))

    private fun onLogoClick() {
        cursedCounter++
        if (cursedCounter % 16 == 0) {
            val oldVal: Boolean = PrefManager.getVal(PrefName.OC)
            toast(if (!oldVal) R.string.omega_cursed else R.string.omega_freed)
            PrefManager.setVal(PrefName.OC, !oldVal)
        } else {
            val array = resources.getStringArray(R.array.tips)
            snackString(array[(Math.random() * array.size).toInt()], this)
        }
    }

    private fun maybeAskForDonation() {
        lifecycleScope.launch(Dispatchers.IO) {
            delay(2000)
            runOnUiThread {
                if (Random.nextInt(0, 100) > 69) {
                    CustomBottomDialog.newInstance().apply {
                        title = this@SettingsActivity.getString(R.string.enjoying_app)
                        addView(TextView(this@SettingsActivity).apply {
                            text = this@SettingsActivity.getString(R.string.consider_donating)
                        })
                        setNegativeButton(this@SettingsActivity.getString(R.string.no_moners)) {
                            snackString(R.string.you_be_rich)
                            dismiss()
                        }
                        setPositiveButton(this@SettingsActivity.getString(R.string.donate)) {
                            openCoffee()
                            dismiss()
                        }
                        show(supportFragmentManager, "dialog")
                    }
                }
            }
        }
    }

    private fun checkIfOutdated() {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val res = client.get("https://api.github.com/repos/itsmechinmoy/dantotsu-updater/releases/latest")
                if (res.code == 200) {
                    val json = Mapper.json.parseToJsonElement(res.text).jsonObject
                    val tagName = json["tag_name"]?.jsonPrimitive?.contentOrNull
                    if (tagName != null && isOutdated(tagName, BuildConfig.VERSION_NAME)) {
                        withContext(Dispatchers.Main) {
                            versionText = getString(
                                R.string.version_current_outdated,
                                BuildConfig.VERSION_NAME
                            )
                            outdated = true
                        }
                    }
                }
            } catch (e: Exception) {
                Logger.log("Failed to check dantotsu-updater releases: ${e.message}")
            }
        }
    }

    private fun isOutdated(latestTag: String, currentVersion: String): Boolean =
        ani.dantotsu.util.VersionUtil.isOutdated(latestTag, currentVersion)

    companion object {
        fun getDeviceInfo(): String {
            return """
                dantotsu Version: ${BuildConfig.VERSION_NAME}
                Device: $BRAND $DEVICE
                Architecture: ${getArch()}
                OS Version: $CODENAME $RELEASE ($SDK_INT)
            """.trimIndent()
        }

        private fun getArch(): String {
            SUPPORTED_ABIS.forEach {
                when (it) {
                    "arm64-v8a" -> return "aarch64"
                    "armeabi-v7a" -> return "arm"
                    "x86_64" -> return "x86_64"
                    "x86" -> return "i686"
                }
            }
            return System.getProperty("os.arch") ?: System.getProperty("os.product.cpu.abi")
            ?: "Unknown Architecture"
        }
    }

    override fun onResume() {
        ThemeManager(this).applyTheme()
        super.onResume()
    }

    /** Groups on the settings home, in order; each opens its screen. Keep [SettingsScreens.all] in step. */
    private fun homeSections() = listOf(
        Section(R.string.settings_section_account, listOf(
            home("accounts", R.string.accounts, R.string.accounts_desc, R.drawable.ic_round_person_24, SettingsAccountActivity::class.java),
            home("notifications", R.string.notifications, R.string.notifications_desc, R.drawable.ic_round_notifications_none_24,
                SettingsNotificationActivity::class.java),
        )),
        Section(R.string.settings_section_content, listOf(
            home("anime", R.string.anime, R.string.anime_desc, R.drawable.ic_round_movie_filter_24, SettingsAnimeActivity::class.java),
            home("manga", R.string.manga, R.string.manga_desc, R.drawable.ic_round_import_contacts_24, SettingsMangaActivity::class.java),
            home("extensions", R.string.extensions, R.string.extensions_desc, R.drawable.ic_extension, SettingsExtensionsActivity::class.java),
            home("torrent", R.string.torrent_settings, R.string.torrent_settings_desc, R.drawable.ic_round_dns_24, TorrentSettingsActivity::class.java),
        )),
        Section(R.string.app, listOf(
            home("theme", R.string.theme, R.string.theme_desc, R.drawable.ic_palette, SettingsThemeActivity::class.java),
            home("common", R.string.common, R.string.common_desc, R.drawable.ic_lightbulb_24, SettingsCommonActivity::class.java),
            home("data", R.string.label_data_storage, R.string.label_data_storage_desc, R.drawable.ic_round_folder_24,
                ani.dantotsu.settings.data.SettingsDataActivity::class.java),
            home("about", R.string.about, R.string.about_desc, R.drawable.ic_round_info_24, SettingsAboutActivity::class.java),
        )),
    )

    private fun home(id: String, title: Int, summary: Int, icon: Int, target: Class<out android.app.Activity>) =
        actionRow("home_$id", title, summary, icon, opensScreen = true) { host, _ ->
            host.activity.startActivity(Intent(host.activity, target))
        }

    /** Hits come from the rows of every screen in [SettingsScreens.all]. */
    private fun searchSettings(context: Context, query: String): List<ani.dantotsu.settings.search.SearchableSetting> =
        SettingsIndex.search(context, query).map {
            ani.dantotsu.settings.search.SearchableSetting(
                title = it.title,
                desc = it.summary,
                icon = it.icon,
                breadcrumbs = it.breadcrumbs,
                targetActivity = it.entry.screen.activity,
                rowId = it.entry.row.id,
            )
        }
}
