package ani.dantotsu.settings

import android.app.AlertDialog
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.core.view.isVisible
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.remote.PhoneRemoteActivity
import ani.dantotsu.connections.remote.RemoteReceiver
import ani.dantotsu.connections.remote.RemoteStore
import ani.dantotsu.util.composeDialogView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ani.dantotsu.util.TextBoxState
import ani.dantotsu.util.textBoxView
import ani.dantotsu.download.DownloadsManager
import ani.dantotsu.initActivity
import ani.dantotsu.others.calc.BiometricPromptUtils
import ani.dantotsu.restartApp
import ani.dantotsu.savePrefsToDownloads
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.Segment
import ani.dantotsu.settings.rows.SettingsHost
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.SettingsScreenActivity
import ani.dantotsu.settings.rows.actionRow
import ani.dantotsu.settings.rows.choiceRow
import ani.dantotsu.settings.rows.segmentedRow
import ani.dantotsu.settings.rows.switchRow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.saving.internal.Location
import ani.dantotsu.settings.saving.internal.PreferenceKeystore
import ani.dantotsu.toast
import ani.dantotsu.ui.components.restoreUnpackedJsonWithProgress
import ani.dantotsu.util.LauncherWrapper
import ani.dantotsu.util.StoragePermissions
import ani.dantotsu.util.customAlertDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.UUID

class SettingsCommonActivity : SettingsScreenActivity() {
    override val screen get() = CommonScreen

    private lateinit var launcher: LauncherWrapper
    private lateinit var openDocumentLauncher: ActivityResultLauncher<Array<String>>
    private var savedBackupSelections: BooleanArray? = null
    private var backupDialogOpen: Boolean = false

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        savedBackupSelections?.let { outState.putBooleanArray(KEY_BACKUP_SELECTIONS, it) }
        outState.putBoolean(KEY_BACKUP_DIALOG_OPEN, backupDialogOpen)
    }

    override fun onScreenCreate(savedInstanceState: Bundle?) {
        savedBackupSelections = savedInstanceState?.getBooleanArray(KEY_BACKUP_SELECTIONS)
        backupDialogOpen = savedInstanceState?.getBoolean(KEY_BACKUP_DIALOG_OPEN, false) ?: false
        openDocumentLauncher =
            registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    try {
                        val jsonString =
                            contentResolver.openInputStream(uri)?.readBytes()
                                ?: throw Exception("Error reading file")
                        val name = DocumentFile.fromSingleUri(this, uri)?.name ?: "settings"
                        // .sani is encrypted, .ani is not
                        if (name.endsWith(".sani")) {
                            passwordAlertDialog(false) { password ->
                                if (password != null) {
                                    val salt = jsonString.copyOfRange(0, 16)
                                    val encrypted = jsonString.copyOfRange(16, jsonString.size)
                                    val decryptedJson =
                                        try {
                                            PreferenceKeystore.decryptWithPassword(
                                                password,
                                                encrypted,
                                                salt,
                                            )
                                        } catch (e: Exception) {
                                            toast(getString(R.string.incorrect_password))
                                            return@passwordAlertDialog
                                        }
                                    restoreUnpackedJsonWithProgress(getString(R.string.restore_backup), decryptedJson) { restartApp() }
                                } else {
                                    toast(getString(R.string.password_cannot_be_empty))
                                }
                            }
                        } else if (name.endsWith(".ani")) {
                            val decryptedJson = jsonString.toString(Charsets.UTF_8)
                            restoreUnpackedJsonWithProgress(getString(R.string.restore_backup), decryptedJson) { restartApp() }
                        } else {
                            toast(getString(R.string.unknown_file_type))
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                        toast(getString(R.string.error_importing_settings))
                    }
                }
            }
        val contract = ActivityResultContracts.OpenDocumentTree()
        launcher = LauncherWrapper(this, contract)
        if (backupDialogOpen) {
            window.decorView.post { if (!isFinishing && !isDestroyed) showBackupRestoreDialog() }
        }
    }

    private fun passwordAlertDialog(
        isExporting: Boolean,
        callback: (CharArray?) -> Unit,
    ) {
        val password = CharArray(16).apply { fill('0') }

        lateinit var dialog: AlertDialog
        val box = TextBoxState()
        fun handleOkAction() {
            if (box.text.isNotBlank()) {
                box.text.trim().toCharArray(password)
                dialog.dismiss()
                callback(password)
            } else {
                toast(getString(R.string.password_cannot_be_empty))
            }
        }
        val dialogView = textBoxView(
            box,
            getString(R.string.password),
            getString(if (isExporting) R.string.exporting_requires_encryption else R.string.enter_password_to_decrypt_file),
            singleLine = true,
            onDone = ::handleOkAction,
        )

        dialog =
            AlertDialog
                .Builder(this, R.style.MyPopup)
                .setTitle(getString(R.string.enter_password))
                .setView(dialogView)
                .setPositiveButton(R.string.ok, null)
                .setNegativeButton(R.string.cancel) { dialog, _ ->
                    password.fill('0')
                    dialog.dismiss()
                    callback(null)
                }.create()

        dialog.window?.apply {
            setDimAmount(0.8f)
            attributes.windowAnimations = android.R.style.Animation_Dialog
        }
        dialog.show()

        // Override the positive button here
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            handleOkAction()
        }
    }
    internal fun showAppLockDialog() {
        customAlertDialog().apply {
            val passwordBox = TextBoxState()
            val confirmBox = TextBoxState()
            val canAuthenticate =
                BiometricManager.from(applicationContext).canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
                ) == BiometricManager.BIOMETRIC_SUCCESS
            val biometric = androidx.compose.runtime.mutableStateOf(PrefManager.getVal(PrefName.BiometricToken, "").isNotEmpty())
            val forgot = androidx.compose.runtime.mutableStateOf(PrefManager.getVal<Boolean>(PrefName.OverridePassword))
            val numberPassword = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword,
            )
            val view = composeDialogView {
                androidx.compose.foundation.layout.Column(
                    androidx.compose.ui.Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp),
                ) {
                    androidx.compose.material3.TextField(
                        colors = ani.dantotsu.util.underlineFieldColors(),
                        value = passwordBox.text, onValueChange = { if (it.length <= 32) passwordBox.text = it },
                        keyboardOptions = numberPassword,
                        placeholder = { androidx.compose.material3.Text(stringResource(R.string.enter_password)) },
                        singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
                    )
                    androidx.compose.material3.TextField(
                        colors = ani.dantotsu.util.underlineFieldColors(),
                        value = confirmBox.text, onValueChange = { if (it.length <= 32) confirmBox.text = it },
                        keyboardOptions = numberPassword,
                        placeholder = { androidx.compose.material3.Text(stringResource(R.string.confirm_password)) },
                        singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
                    )
                    if (canAuthenticate) CheckLine(stringResource(R.string.enable_biometric), biometric)
                    CheckLine(stringResource(R.string.enable_forgot_password), forgot)
                }
            }
            setTitle(R.string.app_lock)
            setCustomView(view)
            setPosButton(R.string.ok) {
                if (forgot.value) {
                    PrefManager.setVal(PrefName.OverridePassword, true)
                }
                val password = passwordBox.text
                val confirmPassword = confirmBox.text
                if (password == confirmPassword && password.isNotEmpty()) {
                    PrefManager.setVal(PrefName.AppPassword, password)
                    if (biometric.value) {
                        val canBiometricPrompt =
                            BiometricManager.from(applicationContext)
                                .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
                                BiometricManager.BIOMETRIC_SUCCESS

                        if (canBiometricPrompt) {
                            val biometricPrompt =
                                BiometricPromptUtils.createBiometricPrompt(this@SettingsCommonActivity) { _ ->
                                    val token = UUID.randomUUID().toString()
                                    PrefManager.setVal(PrefName.BiometricToken, token)
                                    toast(R.string.success)
                                }
                            val promptInfo = BiometricPromptUtils.createPromptInfo(this@SettingsCommonActivity)
                            biometricPrompt.authenticate(promptInfo)
                        }
                    } else {
                        PrefManager.setVal(PrefName.BiometricToken, "")
                        toast(R.string.success)
                    }
                } else {
                    toast(R.string.password_mismatch)
                }
            }
            setNegButton(R.string.cancel)
            setNeutralButton(R.string.remove) {
                PrefManager.setVal(PrefName.AppPassword, "")
                PrefManager.setVal(PrefName.BiometricToken, "")
                PrefManager.setVal(PrefName.OverridePassword, false)
                toast(R.string.success)
            }
            show()
        }
    }

    internal fun showBackupRestoreDialog() {
        val context = this
        StoragePermissions.downloadsPermission(context)
        val filteredLocations = Location.entries.filter { it.exportable }
        val restored = savedBackupSelections
        val selectedArray = if (restored != null && restored.size == filteredLocations.size) {
            restored.copyOf()
        } else {
            BooleanArray(filteredLocations.size) { false }
        }
        savedBackupSelections = selectedArray
        backupDialogOpen = true
        context.customAlertDialog().apply {
            setTitle(R.string.backup_restore)
            multiChoiceItems(
                filteredLocations.map { it.name }.toTypedArray(),
                selectedArray
            ) { updatedSelection ->
                for (i in updatedSelection.indices) {
                    selectedArray[i] = updatedSelection[i]
                }
                savedBackupSelections = selectedArray.copyOf()
            }
            setPosButton(R.string.button_restore) {
                backupDialogOpen = false
                savedBackupSelections = null
                openDocumentLauncher.launch(arrayOf("*/*"))
            }
            setNegButton(R.string.button_backup) {
                backupDialogOpen = false
                savedBackupSelections = null
                if (!selectedArray.contains(true)) {
                    toast(R.string.no_location_selected)
                    return@setNegButton
                }
                val selected = filteredLocations.filterIndexed { index, _ -> selectedArray[index] }
                if (selected.contains(Location.Protected)) {
                    passwordAlertDialog(true) { password ->
                        if (password != null) {
                            savePrefsToDownloads(
                                "DantotsuSettings",
                                PrefManager.exportAllPrefs(selected),
                                context,
                                password
                            )
                        } else {
                            toast(R.string.password_cannot_be_empty)
                        }
                    }
                } else {
                    savePrefsToDownloads(
                        "DantotsuSettings",
                        PrefManager.exportAllPrefs(selected),
                        context,
                        null
                    )
                }
            }
            setNeutralButton(R.string.cancel) {
                backupDialogOpen = false
                savedBackupSelections = null
            }
            onDismiss {
                if (!isChangingConfigurations) {
                    backupDialogOpen = false
                    savedBackupSelections = null
                }
            }
            show()
        }
    }

    companion object {
        private const val KEY_BACKUP_SELECTIONS = "backup_location_selections"
        private const val KEY_BACKUP_DIALOG_OPEN = "backup_dialog_open"
    }

    internal fun showChangeDownloadLocationDialog() {
        val context = this
        context.customAlertDialog().apply {
            setTitle(R.string.change_download_location)
            setMessage(R.string.download_location_msg)
            setPosButton(R.string.ok) {
                val oldUri = PrefManager.getVal<String>(PrefName.DownloadsDir)
                launcher.registerForCallback { success ->
                    if (success) {
                        toast(getString(R.string.please_wait))
                        val newUri = PrefManager.getVal<String>(PrefName.DownloadsDir)
                        lifecycleScope.launch(Dispatchers.IO) {
                            Injekt.get<DownloadsManager>().moveDownloadsDir(
                                context,
                                Uri.parse(oldUri),
                                Uri.parse(newUri)
                            ) { finished, message ->
                                if (finished) {
                                    toast(getString(R.string.success))
                                } else {
                                    toast(message)
                                }
                            }
                        }
                    } else {
                        toast(getString(R.string.error))
                    }
                }
                launcher.launch()
            }
            setNegButton(R.string.cancel)
            show()
        }
    }

    internal fun showRebuildDownloadIndexDialog() {
        customAlertDialog().apply {
            setTitle(R.string.rebuild_download_index)
            setMessage(R.string.rebuild_download_index_msg)
            setPosButton(R.string.ok) {
                toast(getString(R.string.please_wait))
                lifecycleScope.launch(Dispatchers.IO) {
                    val recovered = Injekt.get<DownloadsManager>().rebuildIndexFromDisk()
                    withContext(Dispatchers.Main) {
                        toast(getString(R.string.rebuild_download_index_done, recovered))
                    }
                }
            }
            setNegButton(R.string.cancel)
            show()
        }
    }
}

object CommonScreen : SettingsScreen("common", R.string.common, R.drawable.ic_lightbulb_24, R.string.common_desc) {

    override val activity get() = SettingsCommonActivity::class.java

    private val DNS = listOf(
        "None", "Cloudflare", "Google", "AdGuard", "Quad9", "AliDNS", "DNSPod",
        "360", "Quad101", "Mullvad", "Controld", "Njalla", "Shecan", "Libre",
    )
    private val MANAGERS = listOf("Default", "1DM", "ADM")

    private fun common(host: SettingsHost) = host.activity as SettingsCommonActivity

    override fun sections() = listOf(
        Section(R.string.general, listOf(
            segmentedRow(PrefName.DefaultStartUpTab, R.string.startUpTab, R.drawable.ic_round_home_24,
                options = listOf(
                    Segment(R.drawable.ic_round_movie_filter_24, R.string.anime),
                    Segment(R.drawable.ic_round_home_24, R.string.home),
                    Segment(R.drawable.ic_round_import_contacts_24, R.string.manga),
                ),
                onChange = { host, _ -> initActivity(host.activity) }),
            actionRow("ui_settings", R.string.ui_settings, R.string.ui_settings_desc,
                R.drawable.ic_round_auto_awesome_24, opensScreen = true,
                onClick = { host, _ ->
                    host.activity.startActivity(android.content.Intent(host.activity, UserInterfaceSettingsActivity::class.java))
                }),
            choiceRow(PrefName.DohProvider, R.string.selected_dns, R.drawable.ic_round_dns_24,
                labels = { DNS }, onChange = { host, _ -> host.activity.restartApp() }),
            switchRow(PrefName.WebViewProxyEnabled, R.string.webview_proxy, R.string.webview_proxy_desc,
                R.drawable.ic_round_dns_24),
            switchRow(PrefName.ContinueMedia, R.string.always_continue_content, R.string.always_continue_content_desc,
                R.drawable.ic_round_delete_24),
            switchRow(PrefName.SearchSources, R.string.search_source_list, R.string.search_source_list_desc,
                R.drawable.ic_round_search_sources_24),
            switchRow(PrefName.RecentlyListOnly, R.string.recentlyListOnly, R.string.recentlyListOnly_desc,
                R.drawable.ic_round_new_releases_24),
        )),
        Section(R.string.downloads, listOf(
            choiceRow(PrefName.DownloadManager, R.string.download_manager_select, R.drawable.ic_download_24,
                summary = R.string.download_manager_select_desc, labels = { MANAGERS }),
            choiceRow(PrefName.MaxParallelDownloads, R.string.max_parallel_downloads, R.drawable.ic_download_24,
                summary = R.string.max_parallel_downloads_desc,
                labels = { c -> listOf(c.getString(R.string.max_parallel_downloads_off)) + (1..10).map { it.toString() } }),
            switchRow(PrefName.DownloadWifiOnly, R.string.download_wifi_only, R.string.download_wifi_only_desc,
                R.drawable.lan_24),
            switchRow(PrefName.DownloadMangaAsCbz, R.string.download_manga_cbz, R.string.download_manga_cbz_desc,
                R.drawable.ic_download_24),
            actionRow("change_download_location", R.string.change_download_location,
                R.string.change_download_location_desc, R.drawable.ic_round_source_24,
                onClick = { host, _ -> common(host).showChangeDownloadLocationDialog() }),
            actionRow("rebuild_download_index", R.string.rebuild_download_index, R.string.rebuild_download_index_desc,
                R.drawable.ic_download_24, onClick = { host, _ -> common(host).showRebuildDownloadIndexDialog() }),
        )),
        Section(R.string.remote_section, listOf(
            switchRow(PrefName.PhoneRemoteReceiver, R.string.remote_receiver, R.string.remote_receiver_desc,
                R.drawable.ic_round_cast_24, refresh = true, onChange = { _, _ -> RemoteReceiver.refresh() }),
            actionRow("remote_forget", R.string.remote_forget, R.string.remote_forget_desc,
                R.drawable.ic_round_cast_24, visible = { RemoteStore.phones.count > 0 },
                onClick = { host, _ ->
                    RemoteStore.phones.forgetAll()
                    // drops whoever is connected right now too
                    PrefManager.setVal(PrefName.PhoneRemoteReceiver, false)
                    RemoteReceiver.refresh()
                    host.activity.recreate()
                }),
            actionRow("phone_remote", R.string.remote_title, R.string.remote_title_desc,
                R.drawable.ic_round_cast_24, opensScreen = true,
                onClick = { host, _ ->
                    host.activity.startActivity(
                        android.content.Intent(host.activity, PhoneRemoteActivity::class.java))
                }),
        )),
        Section(R.string.settings_section_privacy_security, listOf(
            actionRow("app_lock", R.string.app_lock, R.string.app_lock_desc, R.drawable.ic_round_lock_open_24,
                keys = listOf(PrefName.AppPassword, PrefName.BiometricToken, PrefName.OverridePassword),
                onClick = { host, _ -> common(host).showAppLockDialog() }),
            switchRow(PrefName.HidePrivate, R.string.hide_private, R.string.hide_private_desc,
                R.drawable.ic_round_remove_red_eye_24, onChange = { host, _ -> host.activity.restartApp() }),
            switchRow(PrefName.AdultOnly, R.string.adult_only_content, R.string.adult_only_content_desc,
                R.drawable.ic_round_nsfw_24, visible = { Anilist.adult },
                onChange = { host, _ -> host.activity.restartApp() }),
        )),
        Section(R.string.settings_section_data_backup, listOf(
            actionRow("data_storage", R.string.label_data_storage, R.string.label_data_storage_desc,
                R.drawable.ic_round_folder_24, opensScreen = true,
                onClick = { host, _ ->
                    host.activity.startActivity(
                        android.content.Intent(host.activity, ani.dantotsu.settings.data.SettingsDataActivity::class.java))
                }),
            actionRow("backup_restore", R.string.backup_restore, R.string.backup_restore_desc, R.drawable.backup_restore,
                onClick = { host, _ -> common(host).showBackupRestoreDialog() }),
        )),
    )
}


@androidx.compose.runtime.Composable
private fun CheckLine(text: String, state: androidx.compose.runtime.MutableState<Boolean>) {
    androidx.compose.foundation.layout.Row(
        androidx.compose.ui.Modifier.fillMaxWidth().clickable { state.value = !state.value },
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Checkbox(checked = state.value, onCheckedChange = null)
        androidx.compose.material3.Text(text, modifier = androidx.compose.ui.Modifier.padding(start = 8.dp))
    }
}