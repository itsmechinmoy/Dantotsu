package ani.dantotsu.settings

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.MainActivity
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.comick.Comick
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.databinding.BottomSheetSettingsBinding
import ani.dantotsu.download.anime.OfflineAnimeFragment
import ani.dantotsu.download.manga.OfflineMangaFragment
import ani.dantotsu.getThemeColor
import ani.dantotsu.home.AnimeFragment
import ani.dantotsu.home.HomeFragment
import ani.dantotsu.home.LoginFragment
import ani.dantotsu.home.MangaFragment
import ani.dantotsu.home.NoInternet
import ani.dantotsu.incognitoNotification
import ani.dantotsu.loadImage
import ani.dantotsu.snackString
import ani.dantotsu.offline.OfflineFragment
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.activity.FeedActivity
import ani.dantotsu.profile.notification.NotificationActivity
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.startMainActivity
import ani.dantotsu.openLinkInCustomTab
import ani.dantotsu.util.customAlertDialog
import eu.kanade.tachiyomi.util.system.getSerializableCompat

class SettingsDialogFragment : BottomSheetDialogFragment() {
    private var _binding: BottomSheetSettingsBinding? = null
    private val binding get() = _binding!!

    private lateinit var pageType: PageType
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pageType = arguments?.getSerializableCompat("pageType") as? PageType ?: PageType.HOME
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        dialog?.window?.apply {
            statusBarColor = Color.CYAN
            navigationBarColor = requireContext().getThemeColor(com.google.android.material.R.attr.colorSurface)
        }
        val isRescueModeEarly: Boolean = PrefManager.getVal(PrefName.RescueMode)
        setupNotificationBadge(isRescueModeEarly)
        setupLoginAndUserHeader(isRescueModeEarly)
        setupIncognitoAndService(isRescueModeEarly)
        setupMenuNavigationActions()
        setupDownloadsSwitch()
    }

    private fun setupNotificationBadge(isRescueMode: Boolean) {
        val isAnilist = MediaServiceType.current() == MediaServiceType.ANILIST
        val notificationIcon = if (isAnilist && Anilist.unreadNotificationCount > 0) {
            R.drawable.ic_round_notifications_active_24
        } else {
            R.drawable.ic_round_notifications_none_24
        }
        binding.settingsNotification.setImageResource(notificationIcon)
        if (!isAnilist) binding.settingsNotification.visibility = View.GONE
    }

    private fun setupIncognitoAndService(isRescueMode: Boolean) {
        binding.settingsIncognito.isChecked = PrefManager.getVal(PrefName.Incognito)
        binding.settingsIncognito.setOnCheckedChangeListener { _, isChecked ->
            if (isAdded) {
                PrefManager.setVal(PrefName.Incognito, isChecked)
                incognitoNotification(requireContext())
            }
        }

        val currentService = MediaServiceType.current()
        val activeServiceName = getString(
            when (currentService) {
                MediaServiceType.ANILIST -> R.string.anilist
                MediaServiceType.MAL -> R.string.myanimelist
                MediaServiceType.MANGABAKA -> R.string.mangabaka
                MediaServiceType.COMICK -> R.string.comick
            }
        )
        binding.settingsSwitchService.text = getString(R.string.switch_service_label, activeServiceName)
        binding.settingsSwitchService.setIconResource(
            when (currentService) {
                MediaServiceType.ANILIST -> R.drawable.ic_anilist
                MediaServiceType.MAL -> R.drawable.ic_myanimelist
                MediaServiceType.MANGABAKA -> R.drawable.ic_mangabaka
                MediaServiceType.COMICK -> R.drawable.ic_comick
            }
        )
        binding.settingsSwitchService.setSafeOnClickListener {
            val act = activity ?: return@setSafeOnClickListener
            dismiss()
            ServiceSwitcherDialog.show(act)
        }
    }

    private fun setupMenuNavigationActions() {
        binding.settingsExtensionSettings.setSafeOnClickListener {
            startActivity(Intent(activity, ExtensionsActivity::class.java))
            dismiss()
        }
        binding.settingsDownloadQueue.setSafeOnClickListener {
            startActivity(Intent(activity, DownloadQueueActivity::class.java))
            dismiss()
        }
        binding.settingsWatchRooms.setSafeOnClickListener {
            startActivity(Intent(activity, ani.dantotsu.together.WatchRoomActivity::class.java))
            dismiss()
        }
        binding.settingsSettings.setSafeOnClickListener {
            startActivity(Intent(activity, SettingsActivity::class.java))
            dismiss()
        }
        binding.settingsActivity.setSafeOnClickListener {
            if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
                snackString(getString(R.string.rescue_mode_active))
                return@setSafeOnClickListener
            }
            startActivity(Intent(activity, FeedActivity::class.java))
            dismiss()
        }
        binding.settingsNotification.setOnClickListener {
            if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
                snackString(getString(R.string.rescue_mode_active))
                return@setOnClickListener
            }
            startActivity(Intent(activity, NotificationActivity::class.java))
            dismiss()
        }
    }

    private fun setupDownloadsSwitch() {
        binding.settingsDownloads.isChecked = PrefManager.getVal(PrefName.OfflineMode)
        binding.settingsDownloads.setOnCheckedChangeListener { _, isChecked ->
            binding.root.postDelayed({
                val currentActivity = activity
                if (currentActivity != null && isAdded) {
                    startActivity(buildOfflineSwitchIntent(currentActivity))
                    dismiss()
                    PrefManager.setVal(PrefName.OfflineMode, isChecked)
                }
            }, 300)
        }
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

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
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
    private fun setupLoginAndUserHeader(isRescueModeEarly: Boolean) {
        val currentService = MediaServiceType.current()
        val hasServiceLogin = when (currentService) {
            MediaServiceType.ANILIST -> Anilist.token != null
            MediaServiceType.MAL -> MAL.token != null
            MediaServiceType.MANGABAKA -> MangaBaka.token != null
            MediaServiceType.COMICK -> Comick.token != null
        }
        if (hasServiceLogin) {
            binding.settingsLogin.setText(R.string.logout)
            binding.settingsLogin.setOnClickListener {
                requireContext().customAlertDialog().apply {
                    setTitle(R.string.logout)
                    setMessage(R.string.logout_confirm)
                    setPosButton(R.string.yes) {
                        when (currentService) {
                            MediaServiceType.ANILIST -> Anilist.removeSavedToken()
                            MediaServiceType.MAL -> MAL.removeSavedToken()
                            MediaServiceType.MANGABAKA -> MangaBaka.removeSavedToken()
                            MediaServiceType.COMICK -> Comick.removeSavedToken()
                        }
                        startMainActivity(requireActivity())
                    }
                    setNegButton(R.string.no)
                    show()
                }
            }
            binding.settingsUsername.text = when (currentService) {
                MediaServiceType.ANILIST -> Anilist.username
                MediaServiceType.MAL -> MAL.username ?: "MAL User"
                MediaServiceType.MANGABAKA -> MangaBaka.username ?: "MangaBaka User"
                MediaServiceType.COMICK -> Comick.username ?: "Comick User"
            }
            binding.settingsUserAvatar.loadImage(
                when (currentService) {
                    MediaServiceType.ANILIST -> Anilist.avatar
                    MediaServiceType.MAL -> MAL.avatar
                    MediaServiceType.MANGABAKA -> MangaBaka.avatar
                    MediaServiceType.COMICK -> Comick.avatar
                }
            )
        } else {
            binding.settingsUsername.visibility = View.GONE
            binding.settingsLogin.setText(R.string.login)
            binding.settingsLogin.setOnClickListener {
                dismiss()
                when (currentService) {
                    MediaServiceType.ANILIST -> Anilist.loginIntent(requireActivity())
                    MediaServiceType.MAL -> MAL.loginIntent(requireActivity())
                    MediaServiceType.MANGABAKA -> MangaBaka.loginIntent(requireActivity())
                    MediaServiceType.COMICK -> Comick.loginIntent(requireActivity())
                }
            }
        }
        binding.settingsNotificationCount.isVisible = currentService == MediaServiceType.ANILIST && Anilist.unreadNotificationCount > 0
        binding.settingsNotificationCount.text = Anilist.unreadNotificationCount.toString()
        if (currentService != MediaServiceType.ANILIST) {
            binding.settingsActivity.visibility = View.GONE
        }
        binding.settingsUserAvatar.setOnClickListener {
            when (currentService) {
                MediaServiceType.MAL -> {
                    val malUsername = MAL.username
                    if (!malUsername.isNullOrBlank()) {
                        openLinkInCustomTab("https://myanimelist.net/profile/$malUsername")
                    } else {
                        snackString(getString(R.string.not_signed_in))
                    }
                    return@setOnClickListener
                }
                MediaServiceType.MANGABAKA -> {
                    openLinkInCustomTab("https://mangabaka.org")
                    return@setOnClickListener
                }
                MediaServiceType.COMICK -> {
                    val u = Comick.username
                    if (!u.isNullOrBlank()) {
                        openLinkInCustomTab(getString(R.string.comick_link, u))
                    } else {
                        snackString(getString(R.string.not_signed_in))
                    }
                    return@setOnClickListener
                }
                MediaServiceType.ANILIST -> Unit
            }
            ContextCompat.startActivity(
                requireContext(), Intent(requireContext(), ProfileActivity::class.java)
                    .putExtra("userId", Anilist.userid), null
            )
        }
    }

}
