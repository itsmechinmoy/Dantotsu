package ani.dantotsu.settings

import ani.dantotsu.ui.theme.PoppinsFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import ani.dantotsu.ui.theme.padding
import android.content.Intent
import android.widget.ImageView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.ui.theme.DantotsuTheme
import eu.kanade.tachiyomi.util.system.openInBrowser
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import ani.dantotsu.R
import ani.dantotsu.copyToClipboard
import ani.dantotsu.util.TextBoxState
import ani.dantotsu.util.textBoxView
import ani.dantotsu.media.MediaType
import ani.dantotsu.parsers.ExtensionRepoMetaHelper
import ani.dantotsu.parsers.ParserTestActivity
import ani.dantotsu.restartApp
import ani.dantotsu.settings.rows.Kind
import ani.dantotsu.settings.rows.Row
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.SettingsHost
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.SettingsScreenActivity
import ani.dantotsu.settings.rows.actionRow
import ani.dantotsu.settings.rows.switchRow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.customAlertDialog
import eu.kanade.domain.base.BasePreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class SettingsExtensionsActivity : SettingsScreenActivity() {
    override val screen get() = ExtensionsScreen
}

object ExtensionsScreen : SettingsScreen("extensions", R.string.extensions, R.drawable.ic_extension, R.string.extensions_desc) {

    override val activity get() = SettingsExtensionsActivity::class.java

    private fun installer() = Injekt.get<BasePreferences>().extensionInstaller()

    override fun sections() = listOf(
        Section(R.string.settings_section_repositories, listOf(
            repoRow(MediaType.ANIME, PrefName.AnimeExtensionRepos, R.string.anime_add_repository,
                R.string.anime_add_repository_desc),
            repoRow(MediaType.MANGA, PrefName.MangaExtensionRepos, R.string.manga_add_repository,
                R.string.manga_add_repository_desc),
            repoRow(MediaType.NOVEL, PrefName.NovelExtensionRepos, R.string.novel_add_repository,
                R.string.novel_add_repository_desc),
        )),
        Section(R.string.settings_section_network, listOf(
            actionRow(PrefName.DefaultUserAgent.name, R.string.user_agent, R.string.user_agent_desc,
                R.drawable.ic_round_video_settings_24, keys = listOf(PrefName.DefaultUserAgent),
                onClick = { host, _ -> editUserAgent(host) }),
            switchRow(PrefName.EnableSocks5Proxy, R.string.proxy, R.string.proxy_desc,
                R.drawable.swap_horizontal_circle_24, onChange = { host, _ -> host.activity.restartApp() }),
            actionRow("proxy_setup", R.string.proxy_setup, R.string.proxy_setup_desc, R.drawable.lan_24,
                onClick = { host, _ -> ProxyDialogFragment().show(host.activity.supportFragmentManager, "dialog") }),
        )),
        Section(R.string.general, listOf(
            Row(
                id = "extension_installer", title = R.string.extension_installer,
                icon = R.drawable.ic_round_new_releases_24,
                kind = Kind.Choice(
                    labels = { installer().entries.map { it.titleResId } },
                    get = { installer().entries.indexOf(installer().get()) },
                    set = { host, which ->
                        installer().set(installer().entries[which])
                        host.activity.restartApp()
                    },
                ),
            ),
            switchRow(PrefName.SkipExtensionIcons, R.string.skip_loading_extension_icons,
                R.string.skip_loading_extension_icons_desc, R.drawable.ic_round_no_icon_24),
            switchRow(PrefName.NSFWExtension, R.string.NSFWExtention, R.string.NSFWExtention_desc,
                R.drawable.ic_round_nsfw_24),
            actionRow("extension_test", R.string.extension_test, R.string.extension_test_desc,
                R.drawable.ic_round_search_sources_24, opensScreen = true,
                onClick = { host, _ -> host.activity.startActivity(Intent(host.activity, ParserTestActivity::class.java)) }),
        )),
    )

    /** Opens the repository sheet; the saved repositories are listed under the row. */
    private fun repoRow(type: MediaType, key: PrefName, title: Int, summary: Int) = actionRow(
        "repos_${type.name.lowercase()}", title, summary, R.drawable.ic_github, keys = listOf(key),
        extra = { _, box -> listRepos(box, key) },
        onClick = { host, _ ->
            AddRepositoryBottomSheet.newInstance(
                type,
                PrefManager.getVal<Set<String>>(key).toList(),
                onRepositoryAdded = { input, mediaType ->
                    AddRepositoryBottomSheet.addRepo(input, mediaType)
                    host.refresh()
                },
                onRepositoryRemoved = { item, mediaType ->
                    AddRepositoryBottomSheet.removeRepo(item, mediaType)
                    host.refresh()
                }
            ).show(host.activity.supportFragmentManager, "add_repo")
        },
    )

    private fun listRepos(box: ViewGroup, key: PrefName) {
        box.removeAllViews()
        val repos = PrefManager.getVal<Set<String>>(key).toList()
        if (repos.isNotEmpty()) {
            box.addView(ComposeView(box.context).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent { DantotsuTheme { Column { repos.forEach { RepoRow(it) } } } }
            })
        }
        box.visibility = if (repos.isNotEmpty()) android.view.View.VISIBLE else android.view.View.GONE
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun RepoRow(item: String) {
        val context = LocalContext.current
        val view = LocalView.current
        var meta by remember(item) { mutableStateOf(ExtensionRepoMetaHelper.getCachedMeta(item)) }
        LaunchedEffect(item) { meta = ExtensionRepoMetaHelper.getMeta(item) }
        val cleanUrl = ExtensionRepoMetaHelper.cleanShownUrl(item)
        val name = meta?.name?.takeIf { it.isNotBlank() } ?: meta?.shortName?.takeIf { it.isNotBlank() } ?: cleanUrl
        val pageUrl = ExtensionRepoMetaHelper.getRepoPageUrl(item, meta)
        val displayUrl = pageUrl?.removePrefix("https://")?.removePrefix("http://") ?: cleanUrl
        val website = meta?.website?.takeIf { it.isNotBlank() && it != pageUrl && it != "$pageUrl/" }
        val discord = meta?.discord?.takeIf { it.isNotBlank() }
        Row(
            Modifier.fillMaxWidth().padding(bottom = 8.dp).combinedClickable(
                onClick = {},
                onLongClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    copyToClipboard(item, true)
                },
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AndroidView(
                { ctx -> ImageView(ctx).apply { setImageResource(R.drawable.ic_label_24) } },
                Modifier.padding(end = 8.dp).size(24.dp).clip(RoundedCornerShape(8.dp)),
                update = { ExtensionRepoMetaHelper.bindRepoIcon(it, item, meta) },
            )
            Column(Modifier.weight(1f).padding(end = 4.dp)) {
                Text(
                    name, color = MaterialTheme.colorScheme.onBackground, fontSize = 13.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold,
                )
                Text(
                    displayUrl, color = MaterialTheme.colorScheme.onBackground, fontSize = 11.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.alpha(0.66f),
                )
            }
            @Composable
            fun Link(icon: Int, url: String) {
                Icon(
                    painterResource(icon), null, tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 2.dp).size(26.dp).clickable { context.openInBrowser(url) }.padding(MaterialTheme.padding.extraSmall),
                )
            }
            if (discord != null) Link(R.drawable.ic_discord, discord)
            if (website != null) Link(R.drawable.ic_globe_24, website)
            if (pageUrl != null) Link(R.drawable.ic_github, pageUrl)
        }
    }

    private fun editUserAgent(host: SettingsHost) = with(host.activity) {
        val box = TextBoxState(PrefManager.getVal<String>(PrefName.DefaultUserAgent))
        val dialogView = textBoxView(box, getString(R.string.user_agent))
        customAlertDialog().apply {
            setTitle(R.string.user_agent)
            setCustomView(dialogView)
            setPosButton(R.string.ok) {
                PrefManager.setVal(PrefName.DefaultUserAgent, box.text)
            }
            setNeutralButton(R.string.reset) {
                PrefManager.removeVal(PrefName.DefaultUserAgent)
                box.text = ""
            }
            setNegButton(R.string.cancel)
        }.show()
    }
}
