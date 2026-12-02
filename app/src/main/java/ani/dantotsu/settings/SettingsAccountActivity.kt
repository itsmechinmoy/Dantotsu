package ani.dantotsu.settings

import android.content.Intent
import android.content.res.ColorStateList
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.TextView
import android.view.animation.AnimationUtils
import androidx.activity.OnBackPressedCallback
import androidx.core.widget.ImageViewCompat
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.getThemeColor
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.comick.Comick
import ani.dantotsu.connections.discord.Discord
import ani.dantotsu.connections.discord.RPCManager
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.currContext
import ani.dantotsu.databinding.ItemSettingsAccountsBinding
import ani.dantotsu.loadImage
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.others.CustomBottomDialog
import ani.dantotsu.settings.rows.Kind
import ani.dantotsu.settings.rows.Row
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.SettingsScreenActivity
import ani.dantotsu.settings.rows.actionRow
import ani.dantotsu.settings.rows.customRow
import ani.dantotsu.settings.rows.switchRow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.startMainActivity
import io.noties.markwon.Markwon
import io.noties.markwon.SoftBreakAddsNewLinePlugin
import kotlinx.coroutines.launch

class SettingsAccountActivity : SettingsScreenActivity() {
    override val screen get() = AccountsScreen
    private var reloadAccountsCard: (() -> Unit)? = null

    /** On after a logout: back then restarts the main screen. */
    private val restartMainActivity = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = startMainActivity(this@SettingsAccountActivity)
    }

    override fun onScreenCreate(savedInstanceState: android.os.Bundle?) {
        onBackPressedDispatcher.addCallback(this, restartMainActivity)
    }

    override fun onResume() {
        super.onResume()
        reloadAccountsCard?.invoke()
    }

    /** Fills the account logins block (AniList card, MAL, Discord, MangaBaka, Comick). */
    internal fun bindAccounts(b: ItemSettingsAccountsBinding) {
        val context = this
        b.apply {
            settingsAccountHelp.setOnClickListener {
                CustomBottomDialog.newInstance().apply {
                    setTitleText(context.getString(R.string.account_help))
                    addView(
                        TextView(it.context).apply {
                            val markWon = Markwon.builder(it.context)
                                .usePlugin(SoftBreakAddsNewLinePlugin.create()).build()
                            markWon.setMarkdown(this, context.getString(R.string.full_account_help))
                        }
                    )
                }.show(supportFragmentManager, "dialog")
            }

            fun reload() {
                if (Anilist.token != null) {
                    settingsAnilistLogin.setText(R.string.logout)
                    settingsAnilistLogin.contentDescription = getString(R.string.log_out_of, getString(R.string.anilist))
                    settingsAnilistLogin.setOnClickListener {
                        Anilist.removeSavedToken()
                        restartMainActivity.isEnabled = true
                        refresh()
                    }
                    settingsAnilistUsername.visibility = View.VISIBLE
                    settingsAnilistUsername.text = Anilist.username
                    settingsAnilistAvatar.loadImage(Anilist.avatar)
                    settingsAnilistAvatar.setOnClickListener {
                        it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        val anilistLink = getString(
                            R.string.anilist_link,
                            PrefManager.getVal<String>(PrefName.AnilistUserName)
                        )
                        openLinkInBrowser(anilistLink)
                    }

                    if (Anilist.bg != null) {
                        settingsAnilistBanner.visibility = View.VISIBLE
                        settingsAnilistScrim.visibility = View.VISIBLE
                        settingsAnilistBanner.loadImage(Anilist.bg)
                    } else {
                        settingsAnilistBanner.visibility = View.GONE
                        settingsAnilistScrim.visibility = View.GONE
                    }
                
                    val daysLeft = Anilist.getTokenExpiryDays()
                    if (daysLeft != null) {
                        settingsAnilistTokenExpiry.visibility = View.VISIBLE
                        settingsAnilistTokenExpiry.text = when {
                            daysLeft <= 0 -> "Reconnect Now"
                            daysLeft == 1L -> "Reconnect in 1 day"
                            else -> "Reconnect in $daysLeft days"
                        }
                        settingsAnilistTokenExpiry.setOnClickListener {
                            Anilist.loginIntent(context)
                        }
                    } else {
                        settingsAnilistTokenExpiry.visibility = View.GONE
                    }

                    settingsMALLoginRequired.visibility = View.GONE
                    settingsMALLogin.visibility = View.VISIBLE
                    settingsMALUsername.visibility = View.VISIBLE

                    if (MAL.token != null) {
                        settingsMALLogin.setText(R.string.logout)
                        settingsMALLogin.contentDescription = getString(R.string.log_out_of, getString(R.string.myanimelist))
                        settingsMALLogin.setOnClickListener {
                            MAL.removeSavedToken()
                            restartMainActivity.isEnabled = true
                            refresh()
                        }
                        settingsMALUsername.visibility = View.VISIBLE
                        settingsMALUsername.text = MAL.username
                        settingsMALAvatar.loadImage(MAL.avatar)
                        settingsMALAvatar.setOnClickListener {
                            it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            openLinkInBrowser(getString(R.string.myanilist_link, MAL.username))
                        }
                    } else {
                        settingsMALAvatar.setImageResource(R.drawable.ic_round_person_24)
                        settingsMALUsername.visibility = View.GONE
                        settingsMALLogin.setText(R.string.login)
                        settingsMALLogin.contentDescription = getString(R.string.log_in_to, getString(R.string.myanimelist))
                        settingsMALLogin.setOnClickListener {
                            MAL.loginIntent(context)
                        }
                    }
                } else {
                    settingsAnilistAvatar.setImageResource(R.drawable.ic_round_person_24)
                    settingsAnilistUsername.visibility = View.GONE
                    settingsAnilistTokenExpiry.visibility = View.GONE
                    settingsAnilistBanner.visibility = View.GONE
                    settingsAnilistScrim.visibility = View.GONE
                    settingsAnilistLogin.setText(R.string.login)
                    settingsAnilistLogin.contentDescription = getString(R.string.log_in_to, getString(R.string.anilist))
                    settingsAnilistLogin.setOnClickListener {
                        Anilist.loginIntent(context)
                    }
                    settingsMALLoginRequired.visibility = View.VISIBLE
                    settingsMALLogin.visibility = View.GONE
                    settingsMALUsername.visibility = View.GONE
                }

                bindDiscordAccountRow(b, reloadAction = { reload() })
                bindMangaBakaAccountRow(b)
                bindComickAccountRow(b)
            }
            reloadAccountsCard = { reload() }
            reload()
        }
    }

    private fun bindDiscordStatusSwitcher(b: ItemSettingsAccountsBinding) {
        val context = this
        b.settingsPresenceSwitcher.visibility = View.VISIBLE
        ImageViewCompat.setImageTintList(b.settingsPresenceSwitcher, null)
        var currentStatus = when (PrefManager.getVal<String>(PrefName.DiscordStatus)) {
            "online" -> R.drawable.discord_status_online
            "idle" -> R.drawable.discord_status_idle
            "dnd" -> R.drawable.discord_status_dnd
            "invisible" -> R.drawable.discord_status_invisible
            else -> R.drawable.discord_status_online
        }
        b.settingsPresenceSwitcher.setImageResource(currentStatus)
        b.settingsPresenceSwitcher.contentDescription = getString(R.string.discord_rich_presence)
        val zoomIn = AnimationUtils.loadAnimation(context, R.anim.bounce_zoom)
        b.settingsPresenceSwitcher.setOnClickListener {
            val (nextStatus, nextIcon) = when (currentStatus) {
                R.drawable.discord_status_online -> "idle" to R.drawable.discord_status_idle
                R.drawable.discord_status_idle -> "dnd" to R.drawable.discord_status_dnd
                R.drawable.discord_status_dnd -> "invisible" to R.drawable.discord_status_invisible
                else -> "online" to R.drawable.discord_status_online
            }
            currentStatus = nextIcon
            PrefManager.setVal(PrefName.DiscordStatus, nextStatus)
            b.settingsPresenceSwitcher.setImageResource(currentStatus)
            b.settingsPresenceSwitcher.startAnimation(zoomIn)
            RPCManager.refreshStatus()
        }
        b.settingsPresenceSwitcher.setOnLongClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            DiscordDialogFragment().show(supportFragmentManager, "dialog")
            true
        }
    }

    private fun bindDiscordAccountRow(b: ItemSettingsAccountsBinding, reloadAction: () -> Unit) {
        val context = this
        if (Discord.token != null) {
            b.settingsDiscordAvatarContainer.visibility = View.VISIBLE
            b.settingsDiscordUsername.visibility = View.VISIBLE
            b.settingsDiscordUsername.text = Discord.username ?: "Discord"
            if (!Discord.avatar.isNullOrBlank()) {
                b.settingsDiscordAvatar.loadImage(Discord.avatar)
            } else {
                b.settingsDiscordAvatar.setImageResource(R.drawable.ic_round_person_24)
            }
            b.settingsDiscordAvatar.setOnClickListener {
                val uid = Discord.userId ?: return@setOnClickListener
                it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                openLinkInBrowser(getString(R.string.discord_link, uid))
            }
            b.settingsDiscordUsername.setOnClickListener {
                DiscordDialogFragment().show(supportFragmentManager, "dialog")
            }
            b.settingsDiscordLogin.visibility = View.VISIBLE
            b.settingsDiscordLogin.setText(R.string.logout)
            b.settingsDiscordLogin.setOnClickListener {
                Discord.removeSavedToken(context)
                restartMainActivity.isEnabled = true
                refresh()
                reloadAction()
            }
            bindDiscordStatusSwitcher(b)
        } else if (RPCManager.isAvailable(context)) {
            b.settingsDiscordAvatarContainer.visibility = View.VISIBLE
            b.settingsDiscordAvatar.setImageResource(R.drawable.ic_round_person_24)
            b.settingsDiscordAvatar.setOnClickListener {
                DiscordDialogFragment().show(supportFragmentManager, "dialog")
            }
            b.settingsDiscordUsername.visibility = View.VISIBLE
            b.settingsDiscordUsername.setText(R.string.discord_rpc_no_login_active)
            b.settingsDiscordUsername.setOnClickListener {
                DiscordDialogFragment().show(supportFragmentManager, "dialog")
            }
            b.settingsDiscordLogin.visibility = View.VISIBLE
            b.settingsDiscordLogin.setText(R.string.discord_optional_login_status)
            b.settingsDiscordLogin.setOnClickListener {
                Discord.warning(context).show(supportFragmentManager, "dialog")
            }
            // Official Social SDK / binder IPC does not expose online/idle/DND switching;
            // show RPC settings instead of the Gateway-only status cycler.
            b.settingsPresenceSwitcher.visibility = View.VISIBLE
            b.settingsPresenceSwitcher.setImageResource(R.drawable.ic_round_settings_24)
            ImageViewCompat.setImageTintList(
                b.settingsPresenceSwitcher,
                ColorStateList.valueOf(getThemeColor(androidx.appcompat.R.attr.colorPrimary))
            )
            b.settingsPresenceSwitcher.contentDescription = getString(R.string.discord_rich_presence)
            b.settingsPresenceSwitcher.setOnClickListener {
                DiscordDialogFragment().show(supportFragmentManager, "dialog")
            }
            b.settingsPresenceSwitcher.setOnLongClickListener(null)
        } else {
            b.settingsDiscordAvatarContainer.visibility = View.GONE
            b.settingsDiscordUsername.visibility = View.VISIBLE
            b.settingsDiscordUsername.setText(R.string.discord_app_required)
            b.settingsPresenceSwitcher.visibility = View.GONE
            b.settingsDiscordLogin.visibility = View.VISIBLE
            b.settingsDiscordLogin.setText(R.string.login)
            b.settingsDiscordLogin.setOnClickListener {
                Discord.warning(context).show(supportFragmentManager, "dialog")
            }
        }
    }

    private fun bindMangaBakaAccountRow(b: ItemSettingsAccountsBinding) {
        val context = this
        if (MangaBaka.token != null) {
            b.settingsMangaBakaLogin.setText(R.string.logout)
            b.settingsMangaBakaLogin.contentDescription = getString(R.string.log_out_of, getString(R.string.mangabaka))
            b.settingsMangaBakaLogin.setOnClickListener {
                MangaBaka.removeSavedToken()
                restartMainActivity.isEnabled = true
                refresh()
            }
            b.settingsMangaBakaUsername.visibility = View.VISIBLE
            b.settingsMangaBakaUsername.text = MangaBaka.username
            b.settingsMangaBakaAvatar.loadImage(MangaBaka.avatar)
        } else {
            b.settingsMangaBakaAvatar.setImageResource(R.drawable.ic_round_person_24)
            b.settingsMangaBakaUsername.visibility = View.GONE
            b.settingsMangaBakaLogin.setText(R.string.login)
            b.settingsMangaBakaLogin.contentDescription = getString(R.string.log_in_to, getString(R.string.mangabaka))
            b.settingsMangaBakaLogin.setOnClickListener {
                MangaBaka.loginIntent(context)
            }
        }
    }

    private fun bindComickAccountRow(b: ItemSettingsAccountsBinding) {
        val context = this
        if (Comick.token != null) {
            b.settingsComickLogin.setText(R.string.logout)
            b.settingsComickLogin.contentDescription = getString(R.string.log_out_of, getString(R.string.comick))
            b.settingsComickLogin.setOnClickListener {
                Comick.removeSavedToken()
                restartMainActivity.isEnabled = true
                refresh()
            }
            b.settingsComickUsername.visibility = View.VISIBLE
            b.settingsComickUsername.text = Comick.username
            b.settingsComickAvatar.loadImage(Comick.avatar)
            b.settingsComickAvatar.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                openLinkInBrowser(getString(R.string.comick_link, Comick.username))
            }
        } else {
            b.settingsComickAvatar.setImageResource(R.drawable.ic_round_person_24)
            b.settingsComickUsername.visibility = View.GONE
            b.settingsComickLogin.setText(R.string.login)
            b.settingsComickLogin.contentDescription = getString(R.string.log_in_to, getString(R.string.comick))
            b.settingsComickLogin.setOnClickListener {
                Comick.loginIntent(context)
            }
        }
    }
}

object AccountsScreen : SettingsScreen("accounts", R.string.accounts, R.drawable.ic_round_person_24, R.string.accounts_desc) {

    override val activity get() = SettingsAccountActivity::class.java

    private val loggedIn = { Anilist.token != null }

    override fun sections() = listOf(
        Section(0, listOf(
            customRow("accounts", R.string.accounts_cards, R.layout.item_settings_accounts,
                keywords = listOf(R.string.accounts_keywords)) { host, view ->
                (host.activity as SettingsAccountActivity).bindAccounts(ItemSettingsAccountsBinding.bind(view))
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
