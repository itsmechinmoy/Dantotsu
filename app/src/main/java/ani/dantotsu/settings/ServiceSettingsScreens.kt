package ani.dantotsu.settings

import android.app.Activity
import android.content.Intent
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.comick.Comick
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.settings.rows.Kind
import ani.dantotsu.settings.rows.Row
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.SettingsScreenActivity
import ani.dantotsu.settings.rows.actionRow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MalSettingsActivity : SettingsScreenActivity() {
    override val screen get() = MalScreen
}

class MangaBakaSettingsActivity : SettingsScreenActivity() {
    override val screen get() = MangaBakaScreen
}

class ComickSettingsActivity : SettingsScreenActivity() {
    override val screen get() = ComickScreen
}

internal data class ServiceSettingsConfig(
    val id: String,
    val service: ani.dantotsu.connections.MediaServiceType,
    val titleRes: Int,
    val iconRes: Int,
    val descRes: Int,
    val loginTitleRes: Int,
    val logoutTitleRes: Int,
    val hasVideoStats: Boolean,
    val activityClass: Class<out SettingsScreenActivity>,
    val isLoggedIn: () -> Boolean,
    val username: () -> String?,
    val profileUrl: (Activity) -> String?,
    val episodesRead: () -> Int?,
    val chaptersRead: () -> Int?,
    val login: (Activity) -> Unit,
    val logout: () -> Unit,
    val refreshRemote: suspend () -> Boolean,
)

abstract class BaseServiceScreen internal constructor(
    private val config: ServiceSettingsConfig,
) : SettingsScreen(config.id, config.titleRes, config.iconRes, config.descRes) {

    override val activity get() = config.activityClass

    override fun sections() = listOf(
        Section(
            R.string.anime_manga,
            listOf(
                Row(
                    id = "${config.id}_adult_only",
                    title = R.string.adult_only_content,
                    summary = R.string.adult_only_content_desc,
                    icon = R.drawable.ic_round_nsfw_24,
                    kind = Kind.Switch(
                        get = { PrefManager.getVal(PrefName.AdultOnly) },
                        set = { _, checked ->
                            PrefManager.setVal(PrefName.AdultOnly, checked)
                            Refresh.all()
                        },
                    ),
                ),
                actionRow(
                    id = "${config.id}_ui_layout",
                    title = R.string.home_layout_show,
                    summary = null,
                    icon = R.drawable.ic_round_home_24,
                ) { host, _ ->
                    // This service's own sections, in a sheet on this page.
                    UserInterfaceScreen.showHomeLayoutDialog(host.activity, config.service)
                },
            ),
        ),
        Section(
            R.string.accounts,
            listOf(
                actionRow(
                    id = "${config.id}_login",
                    title = config.loginTitleRes,
                    summary = config.descRes,
                    icon = config.iconRes,
                    visible = { !config.isLoggedIn() },
                ) { host, _ ->
                    config.login(host.activity)
                },
                actionRow(
                    id = "${config.id}_profile",
                    title = R.string.service_profile,
                    icon = R.drawable.ic_round_person_24,
                    current = { config.username() },
                    visible = { config.isLoggedIn() },
                ) { host, _ ->
                    val url = config.profileUrl(host.activity)
                    if (!url.isNullOrBlank()) {
                        openLinkInBrowser(url)
                    } else {
                        host.activity.startActivity(
                            Intent(host.activity, SettingsAccountActivity::class.java)
                        )
                    }
                },
                actionRow(
                    id = "${config.id}_episodes_watched",
                    title = R.string.episodes_watched,
                    icon = R.drawable.ic_round_movie_filter_24,
                    current = { config.episodesRead()?.toString() ?: "—" },
                    visible = { config.hasVideoStats && config.isLoggedIn() },
                    onClick = null,
                ),
                actionRow(
                    id = "${config.id}_chapters_read",
                    title = R.string.chapters_read,
                    icon = R.drawable.ic_round_menu_book_24,
                    current = { config.chaptersRead()?.toString() ?: "—" },
                    visible = { config.isLoggedIn() },
                    onClick = null,
                ),
                actionRow(
                    id = "${config.id}_refresh",
                    title = R.string.refresh_account_data,
                    summary = R.string.refresh_account_data_desc,
                    icon = R.drawable.ic_round_refresh_24,
                    visible = { config.isLoggedIn() },
                ) { host, _ ->
                    host.activity.lifecycleScope.launch {
                        val ok = withContext(Dispatchers.IO) { config.refreshRemote() }
                        Refresh.all()
                        snackString(if (ok) R.string.success else R.string.error)
                        host.refresh()
                    }
                },
                actionRow(
                    id = "${config.id}_logout",
                    title = config.logoutTitleRes,
                    icon = config.iconRes,
                    visible = { config.isLoggedIn() },
                ) { host, _ ->
                    config.logout()
                    Refresh.all()
                    snackString(R.string.success)
                    host.refresh()
                },
            ),
        ),
    )
}

object MalScreen : BaseServiceScreen(
    ServiceSettingsConfig(
        id = "mal_settings",
        service = ani.dantotsu.connections.MediaServiceType.MAL,
        titleRes = R.string.mal_settings,
        iconRes = R.drawable.ic_myanimelist,
        descRes = R.string.mal_desc,
        loginTitleRes = R.string.mal_login,
        logoutTitleRes = R.string.mal_logout,
        hasVideoStats = true,
        activityClass = MalSettingsActivity::class.java,
        isLoggedIn = { MAL.token != null },
        username = { MAL.username },
        profileUrl = { activity ->
            MAL.username?.takeIf { it.isNotBlank() }
                ?.let { activity.getString(R.string.myanilist_link, it) }
        },
        episodesRead = { MAL.episodesWatched },
        chaptersRead = { MAL.chaptersRead },
        login = { activity -> MAL.loginIntent(activity) },
        logout = { MAL.removeSavedToken() },
        refreshRemote = { MAL.query.getUserData() },
    )
)

object MangaBakaScreen : BaseServiceScreen(
    ServiceSettingsConfig(
        id = "mangabaka_settings",
        service = ani.dantotsu.connections.MediaServiceType.MANGABAKA,
        titleRes = R.string.mangabaka_settings,
        iconRes = R.drawable.ic_mangabaka,
        descRes = R.string.mangabaka_desc,
        loginTitleRes = R.string.mangabaka_login,
        logoutTitleRes = R.string.mangabaka_logout,
        hasVideoStats = false,
        activityClass = MangaBakaSettingsActivity::class.java,
        isLoggedIn = { MangaBaka.token != null },
        username = { MangaBaka.username },
        profileUrl = {
            MangaBaka.userId?.takeIf { it.isNotBlank() }?.let { "https://mangabaka.org/u/$it" }
        },
        episodesRead = { null },
        chaptersRead = { MangaBaka.chaptersRead },
        login = { activity -> MangaBaka.loginIntent(activity) },
        logout = { MangaBaka.removeSavedToken() },
        refreshRemote = { MangaBaka.query.getUserData() },
    )
)

object ComickScreen : BaseServiceScreen(
    ServiceSettingsConfig(
        id = "comick_settings",
        service = ani.dantotsu.connections.MediaServiceType.COMICK,
        titleRes = R.string.comick_settings,
        iconRes = R.drawable.ic_comick,
        descRes = R.string.comick_desc,
        loginTitleRes = R.string.comick_login,
        logoutTitleRes = R.string.comick_logout,
        hasVideoStats = false,
        activityClass = ComickSettingsActivity::class.java,
        isLoggedIn = { Comick.token != null },
        username = { Comick.username },
        profileUrl = { activity ->
            Comick.username?.takeIf { it.isNotBlank() }
                ?.let { activity.getString(R.string.comick_link, it) }
        },
        episodesRead = { null },
        chaptersRead = { Comick.chaptersRead },
        login = { activity -> Comick.loginIntent(activity) },
        logout = { Comick.removeSavedToken() },
        refreshRemote = { Comick.query.getUserData() },
    )
)
