package ani.dantotsu.settings.saving

import ani.dantotsu.media.MediaType

/**
 * Saves whether extension installs of a media type go to the private app storage instead of the
 * Android Package Manager. Anime and manga are stored separately; novels are not supported.
 */
object PrivateExtensionInstall {
    private const val ANIME_KEY = "pref_private_extension_install_anime"
    private const val MANGA_KEY = "pref_private_extension_install_manga"

    fun isEnabled(type: MediaType): Boolean {
        val key = keyOf(type) ?: return false
        return PrefManager.getCustomVal(key, false)
    }

    fun setEnabled(type: MediaType, enabled: Boolean) {
        val key = keyOf(type) ?: return
        PrefManager.setCustomVal(key, enabled)
    }

    private fun keyOf(type: MediaType): String? = when (type) {
        MediaType.ANIME -> ANIME_KEY
        MediaType.MANGA -> MANGA_KEY
        else -> null
    }
}
