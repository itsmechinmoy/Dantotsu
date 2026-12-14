package ani.dantotsu.settings.screens

import ani.dantotsu.settings.rows.SettingsScreen

/** Every settings group drawn from rows, in the order of the settings home list. Search reads this. */
object SettingsScreens {
    val all: List<SettingsScreen> get() = listOf(
        ani.dantotsu.settings.AccountsScreen,
        ani.dantotsu.settings.NotificationScreen,
        ani.dantotsu.settings.AnimeScreen,
        ani.dantotsu.settings.MangaScreen,
        ani.dantotsu.settings.ExtensionsScreen,
        ani.dantotsu.settings.TorrentScreen,
        ani.dantotsu.settings.ThemeScreen,
        ani.dantotsu.settings.UserInterfaceScreen,
        ani.dantotsu.settings.ReaderScreen,
        ani.dantotsu.settings.CommonScreen,
        ani.dantotsu.settings.data.DataScreen,
        ani.dantotsu.settings.AboutScreen,
        ani.dantotsu.settings.PlayerHubScreen,
        ani.dantotsu.settings.PlayerInternalScreen,
        ani.dantotsu.settings.PlayerGesturesScreen,
        ani.dantotsu.settings.PlayerDecoderScreen,
        ani.dantotsu.settings.PlayerSubtitlesScreen,
        ani.dantotsu.settings.PlayerAudioScreen,
        ani.dantotsu.settings.PlayerCustomButtonsScreen,
        ani.dantotsu.settings.PlayerScriptEditorScreen,
        ani.dantotsu.settings.PlayerAdvancedScreen,
    )
}
