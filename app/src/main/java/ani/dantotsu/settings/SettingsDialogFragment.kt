package ani.dantotsu.settings

import ani.dantotsu.home.NotificationBadge
import ani.dantotsu.ui.components.SheetSurface
import androidx.compose.foundation.border
import ani.dantotsu.ui.theme.padding
import android.content.Intent
import android.view.View
import android.os.Bundle
import androidx.core.content.ContextCompat
import ani.dantotsu.MainActivity
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.comick.Comick
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.download.anime.OfflineAnimeFragment
import ani.dantotsu.download.manga.OfflineMangaFragment
import ani.dantotsu.getThemeColor
import ani.dantotsu.home.AnimeFragment
import ani.dantotsu.home.HomeFragment
import ani.dantotsu.home.LoginFragment
import ani.dantotsu.home.MangaFragment
import ani.dantotsu.home.NoInternet
import ani.dantotsu.incognitoNotification
import ani.dantotsu.snackString
import ani.dantotsu.offline.OfflineFragment
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.activity.FeedActivity
import ani.dantotsu.profile.notification.NotificationActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.startMainActivity
import ani.dantotsu.openLinkInCustomTab
import ani.dantotsu.util.customAlertDialog
import eu.kanade.tachiyomi.util.system.getSerializableCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import ani.dantotsu.ui.components.AppSwitch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch


/** Height of every button in the new account sheet: the icon tiles and the list rows. */
private val SheetButtonHeight = 48.dp

/** The account/quick-actions sheet opened from the home screens' avatar. */
class SettingsDialogFragment : ComposeBottomSheetFragment() {

    private lateinit var pageType: PageType
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pageType = arguments?.getSerializableCompat("pageType") as? PageType ?: PageType.HOME
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        dialog?.window?.apply {
            statusBarColor = android.graphics.Color.CYAN
            navigationBarColor = requireContext().getThemeColor(com.google.android.material.R.attr.colorSurface)
        }
    }

    @Composable
    override fun Content() {
        // old bottom_sheet_background: the theme surface, not the window's background.
        // The new layout gets the theme-coloured drag handle; the classic one stays as the XML had it.
        val classic = ani.dantotsu.ui.components.rememberInfoLayout().classic
        SheetSurface(handle = !classic) { Body() }
    }

    @Composable
    private fun Body() {
        val service = remember { MediaServiceType.current() }
        val isAnilist = service == MediaServiceType.ANILIST
        val loggedIn = remember { isServiceLoggedIn(service) }
        val unread = remember { if (isAnilist) Anilist.unreadNotificationCount else 0 }
        var incognito by remember { mutableStateOf(PrefManager.getVal<Boolean>(PrefName.Incognito)) }
        var offline by remember { mutableStateOf(PrefManager.getVal<Boolean>(PrefName.OfflineMode)) }
        val scope = rememberCoroutineScope()
        val serviceName = stringResource(
            when (service) {
                MediaServiceType.ANILIST -> R.string.anilist
                MediaServiceType.MAL -> R.string.myanimelist
                MediaServiceType.MANGABAKA -> R.string.mangabaka
                MediaServiceType.COMICK -> R.string.comick
                MediaServiceType.EXTENSIONS -> R.string.extensions
            }
        )
        val serviceIcon = when (service) {
            MediaServiceType.ANILIST -> R.drawable.ic_anilist
            MediaServiceType.MAL -> R.drawable.ic_myanimelist
            MediaServiceType.MANGABAKA -> R.drawable.ic_mangabaka
            MediaServiceType.COMICK -> R.drawable.ic_comick
            MediaServiceType.EXTENSIONS -> R.drawable.ic_extension
        }
        val card = colorResource(R.color.nav_bg_inv)
        val look = ani.dantotsu.ui.components.rememberInfoLayout()

        if (!look.classic) {
            CompactBody(service, isAnilist, loggedIn, unread, serviceName, serviceIcon, look.containers,
                incognito, offline, onIncognito = {
                    incognito = !incognito
                    PrefManager.setVal(PrefName.Incognito, incognito)
                    if (isAdded) incognitoNotification(requireContext())
                }, onOffline = {
                    offline = !offline
                    val checked = offline
                    scope.launch {
                        delay(300)
                        val currentActivity = activity
                        if (currentActivity != null && isAdded) {
                            startActivity(buildOfflineSwitchIntent(currentActivity))
                            dismiss()
                            PrefManager.setVal(PrefName.OfflineMode, checked)
                        }
                    }
                })
            return
        }

        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            AccountHeader(service, loggedIn, unread, card)
            MenuRow(R.drawable.ic_incognito_24, stringResource(R.string.incognito_mode), toggle = incognito) {
                incognito = !incognito
                PrefManager.setVal(PrefName.Incognito, incognito)
                if (isAdded) incognitoNotification(requireContext())
            }
            MenuRow(serviceIcon, stringResource(R.string.switch_service_label, serviceName), tint = false) {
                val act = activity ?: return@MenuRow
                dismiss()
                ServiceSwitcherDialog.show(act)
            }
            MenuRow(R.drawable.ic_download_24, stringResource(R.string.offline_mode), toggle = offline) {
                offline = !offline
                val checked = offline
                scope.launch {
                    delay(300)
                    val currentActivity = activity
                    if (currentActivity != null && isAdded) {
                        startActivity(buildOfflineSwitchIntent(currentActivity))
                        dismiss()
                        PrefManager.setVal(PrefName.OfflineMode, checked)
                    }
                }
            }
            if (isAnilist) {
                MenuRow(R.drawable.inbox_empty, stringResource(R.string.activities), tint = false) {
                    if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
                        snackString(getString(R.string.rescue_mode_active))
                        return@MenuRow
                    }
                    startActivity(Intent(activity, FeedActivity::class.java))
                    dismiss()
                }
            }
            MenuRow(R.drawable.ic_extension, stringResource(R.string.extension_settings), tint = false) {
                startActivity(Intent(activity, ExtensionsActivity::class.java)); dismiss()
            }
            MenuRow(R.drawable.ic_download_24, stringResource(R.string.download_queue), tint = false) {
                startActivity(Intent(activity, DownloadQueueActivity::class.java)); dismiss()
            }
            MenuRow(R.drawable.ic_round_groups_24, stringResource(R.string.watch_rooms), tint = false) {
                startActivity(Intent(activity, ani.dantotsu.together.WatchRoomActivity::class.java)); dismiss()
            }
            MenuRow(R.drawable.ic_round_settings_24, stringResource(R.string.settings), tint = false, bottomGap = true) {
                startActivity(Intent(activity, SettingsActivity::class.java)); dismiss()
            }
        }
    }

    @Composable
    private fun AccountHeader(service: MediaServiceType, loggedIn: Boolean, unread: Int, card: Color) {
        Row(Modifier.fillMaxWidth().padding(MaterialTheme.padding.medium)) {
            Box(
                Modifier.padding(MaterialTheme.padding.extraSmall).size(52.dp).clip(CircleShape).background(card)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    .clickable { openActiveServiceProfile(service) },
                contentAlignment = Alignment.Center,
            ) {
                if (service == MediaServiceType.EXTENSIONS) {
                    Icon(painterResource(R.drawable.ic_extension), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                } else if (loggedIn) {
                    NetworkImage(serviceAvatarUrl(service), Modifier.size(52.dp))
                } else {
                    Icon(painterResource(R.drawable.ic_round_person_24), null, tint = MaterialTheme.colorScheme.onSurface)
                }
            }
            Column(Modifier.weight(1f).padding(start = 16.dp).height(64.dp), verticalArrangement = Arrangement.Center) {
                if (loggedIn) {
                    Text(
                        serviceDisplayName(service).orEmpty(),
                        color = MaterialTheme.colorScheme.onSurface,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                    )
                }
                Text(
                    stringResource(
                        when {
                            service == MediaServiceType.EXTENSIONS -> R.string.extension_settings
                            loggedIn -> R.string.logout
                            else -> R.string.login
                        }
                    ),
                    color = MaterialTheme.colorScheme.secondary,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                    modifier = Modifier.clickable {
                        if (loggedIn) promptLogout(service) else { dismiss(); startServiceLogin(service) }
                    }.padding(vertical = 4.dp),
                )
            }
            if (service == MediaServiceType.ANILIST) NotificationBell(unread, card)
        }
    }

    @Composable
    private fun NotificationBell(unread: Int, card: Color) {
        Box(Modifier.padding(top = 4.dp, end = 16.dp)) {
            Box(
                Modifier.size(52.dp).clip(CircleShape).background(card).clickable {
                    if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
                        snackString(getString(R.string.rescue_mode_active))
                    } else {
                        startActivity(Intent(activity, NotificationActivity::class.java))
                        dismiss()
                    }
                },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(
                        if (unread > 0) R.drawable.ic_round_notifications_active_24
                        else R.drawable.ic_round_notifications_none_24
                    ),
                    null,
                    tint = colorResource(R.color.bg_opp),
                )
            }
            if (unread > 0) NotificationBadge(unread, Modifier.align(Alignment.BottomEnd))
        }
    }

    /**
     * The new sheet: the header, three icon tiles (Incognito, service switch, Offline), then the
     * places as one list of full-width rows. Same actions as the classic rows below, which
     * "Classic layout" brings back.
     */
    @Composable
    private fun CompactBody(
        service: MediaServiceType, isAnilist: Boolean, loggedIn: Boolean, unread: Int,
        serviceName: String, serviceIcon: Int, @Suppress("UNUSED_PARAMETER") containers: Boolean,
        incognito: Boolean, offline: Boolean, onIncognito: () -> Unit, onOffline: () -> Unit,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
            CompactHeader(service, loggedIn, unread)
            Row(Modifier.padding(top = 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QuickTile(R.drawable.ic_incognito_24, stringResource(R.string.sheet_incognito), Modifier.weight(1f), toggle = incognito, onClick = onIncognito)
                // the old "Service: X" row: opens the same switcher, with the service's own logo
                QuickTile(serviceIcon, serviceName, Modifier.weight(1f), tint = false) {
                    val act = activity ?: return@QuickTile
                    dismiss(); ServiceSwitcherDialog.show(act)
                }
                QuickTile(R.drawable.ic_round_wifi_off_24, stringResource(R.string.sheet_offline), Modifier.weight(1f), toggle = offline, onClick = onOffline)
            }
            val places = buildList<Triple<Int, Int, () -> Unit>> {
                if (isAnilist) add(Triple(R.drawable.inbox_empty, R.string.activities) {
                    if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
                        snackString(getString(R.string.rescue_mode_active))
                    } else {
                        startActivity(Intent(activity, FeedActivity::class.java)); dismiss()
                    }
                })
                add(Triple(R.drawable.ic_extension, R.string.extension_settings) { startActivity(Intent(activity, ExtensionsActivity::class.java)); dismiss() })
                add(Triple(R.drawable.ic_download_24, R.string.download_queue) { startActivity(Intent(activity, DownloadQueueActivity::class.java)); dismiss() })
                add(Triple(R.drawable.ic_round_groups_24, R.string.watch_rooms) { startActivity(Intent(activity, ani.dantotsu.together.WatchRoomActivity::class.java)); dismiss() })
                add(Triple(R.drawable.ic_round_settings_24, R.string.settings) { startActivity(Intent(activity, SettingsActivity::class.java)); dismiss() })
            }
            // one list: rounded outer corners, small inner ones, a 2dp gap between rows
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                places.forEachIndexed { i, (icon, text, click) ->
                    val top = if (i == 0) 12.dp else 4.dp
                    val bottom = if (i == places.lastIndex) 12.dp else 4.dp
                    SheetTile(
                        icon, stringResource(text), Modifier.fillMaxWidth(), height = SheetButtonHeight,
                        shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
                        onClick = click,
                    )
                }
            }
        }
    }

    @Composable
    private fun CompactHeader(service: MediaServiceType, loggedIn: Boolean, unread: Int) {
        val bold = { size: Int -> TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = size.sp) }
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    .clickable { openActiveServiceProfile(service) },
                contentAlignment = Alignment.Center,
            ) {
                if (service == MediaServiceType.EXTENSIONS) {
                    Icon(painterResource(R.drawable.ic_extension), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                } else if (loggedIn) {
                    NetworkImage(serviceAvatarUrl(service), Modifier.size(42.dp))
                } else {
                    Icon(painterResource(R.drawable.ic_round_person_24), null, tint = MaterialTheme.colorScheme.onSurface)
                }
            }
            // the service switch moved to the icon tiles below. Logout sits under the name, as in
            // the XML sheet, so it is not next to the bell.
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                if (loggedIn) Text(
                    serviceDisplayName(service).orEmpty(), color = MaterialTheme.colorScheme.onSurface, style = bold(15), maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(
                        when {
                            service == MediaServiceType.EXTENSIONS -> R.string.extension_settings
                            loggedIn -> R.string.logout
                            else -> R.string.login
                        }
                    ), color = MaterialTheme.colorScheme.secondary,
                    style = bold(13),
                    modifier = Modifier.clip(RoundedCornerShape(6.dp))
                        .clickable { if (loggedIn) promptLogout(service) else { dismiss(); startServiceLogin(service) } }
                        .padding(vertical = 2.dp),
                )
            }
            if (service == MediaServiceType.ANILIST) Box(Modifier.padding(start = 8.dp)) {
                Box(
                    Modifier.size(38.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable {
                        if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
                            snackString(getString(R.string.rescue_mode_active))
                        } else {
                            startActivity(Intent(activity, NotificationActivity::class.java)); dismiss()
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(if (unread > 0) R.drawable.ic_round_notifications_active_24 else R.drawable.ic_round_notifications_none_24),
                        null, tint = colorResource(R.color.bg_opp), modifier = Modifier.size(20.dp),
                    )
                }
                if (unread > 0) NotificationBadge(unread, Modifier.align(Alignment.BottomEnd))
            }
        }
    }

    /**
     * An icon-only tile as tall as the list rows. [text] is what screen readers say. A mode that is
     * on gets the theme colour behind it and on its icon, so the state reads at a glance.
     */
    @Composable
    private fun QuickTile(icon: Int, text: String, modifier: Modifier, toggle: Boolean? = null, tint: Boolean = true, onClick: () -> Unit) {
        val on = toggle == true
        val primary = MaterialTheme.colorScheme.primary
        val state = when (toggle) {
            null -> null
            true -> stringResource(R.string.sheet_state_on)
            false -> stringResource(R.string.sheet_state_off)
        }
        val shape = RoundedCornerShape(12.dp)
        Box(
            modifier.height(SheetButtonHeight).clip(shape)
                .background(if (on) primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh)
                .then(if (on) Modifier.border(1.dp, primary, shape) else Modifier)
                .clickable(onClick = onClick)
                .semantics { if (state != null) stateDescription = state },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(icon), text,
                tint = if (!tint) Color.Unspecified else if (on || toggle == null) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }

    /** A small tile (38dp by default): icon and label, with a small on/off pill for the modes or an arrow. */
    @Composable
    private fun SheetTile(
        icon: Int, text: String, modifier: Modifier, toggle: Boolean? = null, chevron: Boolean = false,
        height: androidx.compose.ui.unit.Dp = 38.dp, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(9.dp),
        onClick: () -> Unit,
    ) {
        val on = toggle == true
        val primary = MaterialTheme.colorScheme.primary
        Row(
            modifier.height(height).clip(shape)
                .background(if (on) primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(onClick = onClick).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(icon), null, tint = primary, modifier = Modifier.size(18.dp))
            androidx.compose.foundation.text.BasicText(
                text, Modifier.weight(1f).padding(start = 8.dp), maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface),
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.sp, stepSize = 0.5.sp),
            )
            if (toggle != null) {
                // a small switch: track and thumb, the state reads at a glance
                Box(
                    Modifier.padding(start = 6.dp).size(width = 26.dp, height = 15.dp).clip(CircleShape)
                        .background(if (on) primary else Color.Transparent)
                        .border(1.5.dp, if (on) primary else MaterialTheme.colorScheme.outline, CircleShape)
                        .padding(2.5.dp),
                    contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
                ) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.outline))
                }
            }
            if (chevron) Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp)
        }
    }

    /** One 64dp menu line: icon, bold text and, for toggles, a switch. */
    @Composable
    private fun MenuRow(icon: Int, text: String, toggle: Boolean? = null, tint: Boolean = true, bottomGap: Boolean = false, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().height(64.dp).clickable(onClick = onClick).padding(horizontal = 32.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val iconModifier = Modifier.padding(end = 16.dp).size(24.dp)
            // MaterialButton's text-button style tints its icon with colorPrimary, so every row follows the theme
            Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary, modifier = iconModifier)
            Text(
                text,
                color = MaterialTheme.colorScheme.onBackground,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                modifier = Modifier.weight(1f),
            )
            toggle?.let { AppSwitch(checked = it, onCheckedChange = null, colors = ani.dantotsu.ui.components.switchColors()) }
        }
        if (bottomGap) Box(Modifier.height(16.dp))
    }

    private fun buildOfflineSwitchIntent(currentActivity: android.app.Activity): Intent {
        val (targetClass, fragmentName) = when (pageType) {
            PageType.MANGA -> NoInternet::class.java to OfflineMangaFragment::class.java.name
            PageType.ANIME -> NoInternet::class.java to OfflineAnimeFragment::class.java.name
            PageType.HOME -> NoInternet::class.java to OfflineFragment::class.java.name
            PageType.OfflineMANGA -> MainActivity::class.java to MangaFragment::class.java.name
            PageType.OfflineHOME -> MainActivity::class.java to
                if (Anilist.token != null) HomeFragment::class.java.name else LoginFragment::class.java.name
            PageType.OfflineANIME -> MainActivity::class.java to AnimeFragment::class.java.name
        }
        return Intent(currentActivity, targetClass).putExtra("FRAGMENT_CLASS_NAME", fragmentName)
    }

    companion object {
        enum class PageType {
            MANGA, ANIME, HOME, OfflineMANGA, OfflineANIME, OfflineHOME
        }

        fun newInstance(pageType: PageType): SettingsDialogFragment {
            val fragment = SettingsDialogFragment()
            val args = Bundle()
            args.putSerializable("pageType", pageType)
            fragment.arguments = args
            return fragment
        }
    }

    private fun isServiceLoggedIn(service: MediaServiceType): Boolean = when (service) {
        MediaServiceType.ANILIST -> Anilist.token != null
        MediaServiceType.MAL -> MAL.token != null
        MediaServiceType.MANGABAKA -> MangaBaka.token != null
        MediaServiceType.COMICK -> Comick.token != null
        MediaServiceType.EXTENSIONS -> true
    }

    private fun serviceDisplayName(service: MediaServiceType): String? = when (service) {
        MediaServiceType.ANILIST -> Anilist.username
        MediaServiceType.MAL -> MAL.username ?: "MAL User"
        MediaServiceType.MANGABAKA -> MangaBaka.username ?: "MangaBaka User"
        MediaServiceType.COMICK -> Comick.username ?: "Comick User"
        MediaServiceType.EXTENSIONS -> getString(R.string.extensions)
    }

    private fun serviceAvatarUrl(service: MediaServiceType): String? = when (service) {
        MediaServiceType.ANILIST -> Anilist.avatar
        MediaServiceType.MAL -> MAL.avatar
        MediaServiceType.MANGABAKA -> MangaBaka.avatar
        MediaServiceType.COMICK -> Comick.avatar
        MediaServiceType.EXTENSIONS -> null
    }

    private fun promptLogout(service: MediaServiceType) {
        if (service == MediaServiceType.EXTENSIONS) {
            openActiveServiceProfile(service)
            dismiss()
            return
        }
        requireContext().customAlertDialog().apply {
            setTitle(R.string.logout)
            setMessage(R.string.logout_confirm)
            setPosButton(R.string.yes) {
                when (service) {
                    MediaServiceType.ANILIST -> Anilist.removeSavedToken()
                    MediaServiceType.MAL -> MAL.removeSavedToken()
                    MediaServiceType.MANGABAKA -> MangaBaka.removeSavedToken()
                    MediaServiceType.COMICK -> Comick.removeSavedToken()
                    MediaServiceType.EXTENSIONS -> Unit
                }
                startMainActivity(requireActivity())
            }
            setNegButton(R.string.no)
            show()
        }
    }

    private fun startServiceLogin(service: MediaServiceType) {
        val act = requireActivity()
        when (service) {
            MediaServiceType.ANILIST -> Anilist.loginIntent(act)
            MediaServiceType.MAL -> MAL.loginIntent(act)
            MediaServiceType.MANGABAKA -> MangaBaka.loginIntent(act)
            MediaServiceType.COMICK -> Comick.loginIntent(act)
            MediaServiceType.EXTENSIONS -> act.startActivity(Intent(act, ExtensionsActivity::class.java))
        }
    }

    private fun openActiveServiceProfile(service: MediaServiceType) {
        when (service) {
            MediaServiceType.MAL -> if (!MAL.username.isNullOrBlank()) {
                ani.dantotsu.profile.service.ServiceProfileActivity.open(requireContext(), service)
            } else snackString(getString(R.string.not_signed_in))
            MediaServiceType.MANGABAKA -> if (MangaBaka.token != null) {
                ani.dantotsu.profile.service.ServiceProfileActivity.open(requireContext(), service)
            } else snackString(getString(R.string.not_signed_in))
            MediaServiceType.COMICK -> if (Comick.token != null) {
                ani.dantotsu.profile.service.ServiceProfileActivity.open(requireContext(), service)
            } else snackString(getString(R.string.not_signed_in))
            MediaServiceType.ANILIST -> ContextCompat.startActivity(
                requireContext(),
                Intent(requireContext(), ProfileActivity::class.java).putExtra("userId", Anilist.userid),
                null
            )
            MediaServiceType.EXTENSIONS -> ContextCompat.startActivity(
                requireContext(),
                Intent(requireContext(), ExtensionsActivity::class.java),
                null
            )
        }
    }
}
