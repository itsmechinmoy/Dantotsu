package ani.dantotsu.settings

import ani.dantotsu.bounceZoom
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.heightIn
import ani.dantotsu.ui.theme.padding
import android.content.Intent
import android.view.HapticFeedbackConstants
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row as ComposeRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.comick.Comick
import ani.dantotsu.connections.discord.Discord
import ani.dantotsu.connections.discord.RPCManager
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.currContext
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.others.CustomBottomDialog
import ani.dantotsu.settings.rows.Kind
import ani.dantotsu.settings.rows.Row
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.SettingsScreenActivity
import ani.dantotsu.settings.rows.actionRow
import ani.dantotsu.settings.rows.composedRow
import ani.dantotsu.settings.rows.switchRow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.startMainActivity
import ani.dantotsu.ui.components.NetworkImage
import io.noties.markwon.Markwon
import io.noties.markwon.SoftBreakAddsNewLinePlugin
import kotlinx.coroutines.launch

class SettingsAccountActivity : SettingsScreenActivity() {
    override val screen get() = AccountsScreen
    private var accountsVersion by mutableIntStateOf(0)

    /** On after a logout: back then restarts the main screen. */
    private val restartMainActivity = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = startMainActivity(this@SettingsAccountActivity)
    }

    override fun onScreenCreate(savedInstanceState: android.os.Bundle?) {
        onBackPressedDispatcher.addCallback(this, restartMainActivity)
    }

    override fun onResume() {
        super.onResume()
        accountsVersion++
    }

    private fun loggedOut() {
        restartMainActivity.isEnabled = true
        refresh()
        accountsVersion++
    }

    private fun showHelp() {
        val context = this
        CustomBottomDialog.newInstance().apply {
            setTitleText(context.getString(R.string.account_help))
            addView(
                TextView(context).apply {
                    val markWon = Markwon.builder(context)
                        .usePlugin(SoftBreakAddsNewLinePlugin.create()).build()
                    markWon.setMarkdown(this, context.getString(R.string.full_account_help))
                }
            )
        }.show(supportFragmentManager, "dialog")
    }

    /** One account line: brand icon, name, login/logout action and the avatar on the right. */
    @Composable
    private fun AccountLine(
        icon: Int,
        username: String?,
        actionLabel: String,
        onAction: () -> Unit,
        avatar: String?,
        onAvatarClick: (() -> Unit)? = null,
        onUsernameClick: (() -> Unit)? = null,
        showAvatar: Boolean = true,
        note: String? = null,
        nameLines: Int = 1,
        nameSize: Int = 16,
        underName: @Composable () -> Unit = {},
        trailing: @Composable () -> Unit = {},
    ) {
        ComposeRow(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            AccountMark(icon)
            Column(Modifier.weight(1f).heightIn(min = 64.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                note?.let { AccountNote(it) }
                username?.let { AccountName(it, nameLines, nameSize, onUsernameClick) }
                underName()
                if (actionLabel.isNotEmpty()) AccountAction(actionLabel, onAction)
            }
            trailing()
            if (showAvatar) AccountAvatar(avatar, onAvatarClick)
        }
    }

    /** AniList's mark was narrower than the others, with wider margins. */
    @Composable
    private fun AccountMark(icon: Int) {
        val anilistMark = icon == R.drawable.ic_anilist
        Icon(
            painterResource(icon), null, tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = if (anilistMark) 4.dp else 0.dp, end = if (anilistMark) 20.dp else 16.dp)
                .size(if (anilistMark) 24.dp else 31.dp),
        )
    }

    @Composable
    private fun AccountNote(note: String) {
        Text(note, fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().alpha(0.5f))
    }

    @Composable
    private fun AccountName(username: String, lines: Int, size: Int, onClick: (() -> Unit)?) {
        Text(
            username, color = MaterialTheme.colorScheme.secondary, fontSize = size.sp, fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontWeight = FontWeight.Bold,
            maxLines = lines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
        )
    }

    @Composable
    private fun AccountAction(label: String, onClick: () -> Unit) {
        Text(
            label, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable(onClick = onClick),
        )
    }

    @Composable
    private fun AccountAvatar(avatar: String?, onClick: (() -> Unit)?) {
        val haptic = LocalHapticFeedback.current
        val click = if (onClick == null) Modifier else Modifier.clickable {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onClick()
        }
        Box(
            Modifier.padding(top = 4.dp).size(51.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface).then(click),
            contentAlignment = Alignment.Center,
        ) {
            if (!avatar.isNullOrBlank()) {
                NetworkImage(avatar, Modifier.fillMaxSize())
            } else {
                Icon(painterResource(R.drawable.ic_round_person_24), null, tint = MaterialTheme.colorScheme.onSurface)
            }
        }
    }

    /** The account logins block (AniList card, MAL, Discord, MangaBaka, Comick). */
    @Composable
    internal fun AccountsCard() {
        @Suppress("UNUSED_VARIABLE") val version = accountsVersion
        val anilistIn = Anilist.token != null
        Column(Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, bottom = 8.dp)) {
            AnilistAccount(anilistIn)
            MalAccount(anilistIn)
            DiscordLine()
            MangaBakaAccount()
            ComickAccount()
        }
    }

    @Composable
    private fun AnilistAccount(anilistIn: Boolean) {
        Box(Modifier.padding(top = 16.dp, bottom = 8.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface)) {
            if (anilistIn) AnilistBanner()
            Column(Modifier.padding(MaterialTheme.padding.small)) {
                AccountLine(
                    icon = R.drawable.ic_anilist,
                    username = if (anilistIn) Anilist.username else null,
                    actionLabel = stringResource(if (anilistIn) R.string.logout else R.string.login),
                    onAction = { if (anilistIn) logOutAnilist() else Anilist.loginIntent(this@SettingsAccountActivity) },
                    avatar = if (anilistIn) Anilist.avatar else null,
                    onAvatarClick = if (anilistIn) anilistProfileClick() else null,
                    note = null,
                    underName = { if (anilistIn) ReconnectNote() },
                )
            }
        }
    }

    @Composable
    private fun androidx.compose.foundation.layout.BoxScope.AnilistBanner() {
        if (Anilist.bg == null) return
        NetworkImage(Anilist.bg, Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)))
    }

    @Composable
    private fun ReconnectNote() {
        val daysLeft = Anilist.getTokenExpiryDays() ?: return
        Text(
            when {
                daysLeft <= 0 -> "Reconnect Now"
                daysLeft == 1L -> "Reconnect in 1 day"
                else -> "Reconnect in $daysLeft days"
            },
            color = MaterialTheme.colorScheme.primary, fontSize = 12.sp,
            fontFamily = ani.dantotsu.ui.theme.PoppinsFamily, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clickable { Anilist.loginIntent(this@SettingsAccountActivity) },
        )
    }

    private fun logOutAnilist() {
        Anilist.removeSavedToken()
        loggedOut()
    }

    private fun anilistProfileClick(): () -> Unit = {
        openLinkInBrowser(getString(R.string.anilist_link, PrefManager.getVal<String>(PrefName.AnilistUserName)))
    }

    @Composable
    private fun MalAccount(anilistIn: Boolean) {
        val malIn = MAL.token != null
        val linked = anilistIn && malIn
        AccountLine(
            icon = R.drawable.ic_myanimelist,
            username = if (linked) MAL.username else null,
            actionLabel = malActionLabel(anilistIn, malIn),
            onAction = { if (malIn) logOutMal() else MAL.loginIntent(this@SettingsAccountActivity) },
            avatar = if (linked) MAL.avatar else null,
            onAvatarClick = if (linked) malProfileClick() else null,
            note = if (!anilistIn) stringResource(R.string.login_with_anilist) else null,
            trailing = {
                Icon(
                    painterResource(R.drawable.ic_round_help_24), null, tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { showHelp() }.padding(MaterialTheme.padding.medium),
                )
            },
        )
    }

    @Composable
    private fun malActionLabel(anilistIn: Boolean, malIn: Boolean): String =
        if (!anilistIn) "" else stringResource(if (malIn) R.string.logout else R.string.login)

    private fun logOutMal() {
        MAL.removeSavedToken()
        loggedOut()
    }

    private fun malProfileClick(): () -> Unit = {
        ani.dantotsu.profile.service.ServiceProfileActivity.open(this, ani.dantotsu.connections.MediaServiceType.MAL)
    }

    @Composable
    private fun MangaBakaAccount() {
        val context = this
        val bakaIn = MangaBaka.token != null
        AccountLine(
            icon = R.drawable.ic_mangabaka,
            username = if (bakaIn) MangaBaka.username else null,
            actionLabel = stringResource(if (bakaIn) R.string.logout else R.string.login),
            onAction = {
                if (bakaIn) {
                    MangaBaka.removeSavedToken()
                    loggedOut()
                } else MangaBaka.loginIntent(context)
            },
            avatar = if (bakaIn) MangaBaka.avatar else null,
            onAvatarClick = if (bakaIn) {
                { ani.dantotsu.profile.service.ServiceProfileActivity.open(context, ani.dantotsu.connections.MediaServiceType.MANGABAKA) }
            } else null,
        )

    }

    @Composable
    private fun ComickAccount() {
        val context = this
        val comickIn = Comick.token != null
        AccountLine(
            icon = R.drawable.ic_comick,
            username = if (comickIn) Comick.username else null,
            actionLabel = stringResource(if (comickIn) R.string.logout else R.string.login),
            onAction = {
                if (comickIn) {
                    Comick.removeSavedToken()
                    loggedOut()
                } else Comick.loginIntent(context)
            },
            avatar = if (comickIn) Comick.avatar else null,
            onAvatarClick = if (comickIn) {
                { ani.dantotsu.profile.service.ServiceProfileActivity.open(context, ani.dantotsu.connections.MediaServiceType.COMICK) }
            } else null,
        )
    }

    @Composable
    private fun DiscordLine() {
        val context = this
        val showDialog = { DiscordDialogFragment().show(supportFragmentManager, "dialog") }
        var status by remember { mutableStateOf(PrefManager.getVal<String>(PrefName.DiscordStatus)) }
        val statusIcon = when (status) {
            "idle" -> R.drawable.discord_status_idle
            "dnd" -> R.drawable.discord_status_dnd
            "invisible" -> R.drawable.discord_status_invisible
            else -> R.drawable.discord_status_online
        }
        val haptic = LocalHapticFeedback.current
        when {
            Discord.token != null -> AccountLine(
                icon = R.drawable.ic_discord,
                username = Discord.username ?: "Discord",
                nameLines = 2, nameSize = 15,
                actionLabel = stringResource(R.string.logout),
                onAction = {
                    Discord.removeSavedToken(context)
                    loggedOut()
                },
                avatar = Discord.avatar,
                onAvatarClick = Discord.userId?.let { uid -> { openLinkInBrowser(getString(R.string.discord_link, uid)) } },
                onUsernameClick = showDialog,
                trailing = {
                    Image(
                        painterResource(statusIcon), getString(R.string.discord_rich_presence),
                        modifier = Modifier.padding(MaterialTheme.padding.medium).size(24.dp).bounceZoom(status).combinedClickableStatus(
                            onClick = {
                                val next = when (status) {
                                    "online" -> "idle"
                                    "idle" -> "dnd"
                                    "dnd" -> "invisible"
                                    else -> "online"
                                }
                                status = next
                                PrefManager.setVal(PrefName.DiscordStatus, next)
                                RPCManager.refreshStatus()
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                showDialog()
                            },
                        ),
                    )
                },
            )
            RPCManager.isAvailable(context) -> AccountLine(
                icon = R.drawable.ic_discord,
                username = stringResource(R.string.discord_rpc_no_login_active),
                actionLabel = stringResource(R.string.discord_optional_login_status),
                onAction = { Discord.warning(context).show(supportFragmentManager, "dialog") },
                avatar = null,
                onAvatarClick = showDialog,
                onUsernameClick = showDialog,
                trailing = {
                    Icon(
                        painterResource(R.drawable.ic_round_settings_24), getString(R.string.discord_rich_presence),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable(onClick = showDialog).padding(MaterialTheme.padding.medium),
                    )
                },
            )
            else -> AccountLine(
                icon = R.drawable.ic_discord,
                username = stringResource(R.string.discord_app_required),
                actionLabel = stringResource(R.string.login),
                onAction = { Discord.warning(context).show(supportFragmentManager, "dialog") },
                avatar = null,
                showAvatar = false,
            )
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableStatus(onClick: () -> Unit, onLongClick: () -> Unit): Modifier =
    this.then(Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick))

object AccountsScreen : SettingsScreen("accounts", R.string.accounts, R.drawable.ic_round_person_24, R.string.accounts_desc) {

    override val activity get() = SettingsAccountActivity::class.java

    private val loggedIn = { Anilist.token != null }

    override fun sections() = listOf(
        Section(0, listOf(
            composedRow("accounts", R.string.accounts_cards, keywords = listOf(R.string.accounts_keywords)) { host, _ ->
                with(host.activity as SettingsAccountActivity) { AccountsCard() }
            },
        )),
        // Signed out, every row in this section is hidden, so ScreenItems drops the heading too.
        Section(R.string.settings_section_preferences, listOf(
            switchRow(PrefName.rpcEnabled, R.string.enable_rpc, R.string.enable_rpc_desc, R.drawable.interests_24,
                visible = { ani.dantotsu.connections.discord.Discord.token != null || currContext()?.let { RPCManager.isAvailable(it) } == true },
                onChange = { host, enabled ->
                    if (!enabled) {
                        RPCManager.clearPresence(host.activity.applicationContext)
                    }
                }),
            actionRow("discord_rpc_settings", R.string.discord_rich_presence, R.string.enable_rpc_desc, R.drawable.ic_discord,
                opensScreen = true,
                visible = { ani.dantotsu.connections.discord.Discord.token != null || currContext()?.let { RPCManager.isAvailable(it) } == true },
                onClick = { host, _ ->
                    DiscordDialogFragment().show(host.activity.supportFragmentManager, "dialog")
                }),
            actionRow("anilist_settings", R.string.anilist_settings, R.string.alsettings_desc, R.drawable.ic_anilist,
                opensScreen = true, visible = loggedIn,
                // AniList's own settings live on that screen; search finds them through this row.
                keywords = listOf(R.string.airing_notifications, R.string.display_adult_content,
                    R.string.edit_bio, R.string.restrict_messages),
                onClick = { host, _ ->
                    host.activity.lifecycleScope.launch {
                        Anilist.query.getUserData()
                        host.activity.startActivity(Intent(host.activity, AnilistSettingsActivity::class.java))
                    }
                }),
            Row(
                id = PrefName.CommentsEnabled.name, title = R.string.comments_button,
                summary = R.string.comments_button_desc, icon = R.drawable.ic_round_comment_24,
                visible = loggedIn, keys = listOf(PrefName.CommentsEnabled),
                kind = Kind.Switch(
                    get = { PrefManager.getVal<Int>(PrefName.CommentsEnabled) == 1 },
                    set = { host, on ->
                        PrefManager.setVal(PrefName.CommentsEnabled, if (on) 1 else 2)
                        snackString(host.activity.getString(R.string.restart_app_extra))
                    },
                ),
            ),
        )),
    )
}
