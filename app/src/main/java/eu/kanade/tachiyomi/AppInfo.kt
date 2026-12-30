package eu.kanade.tachiyomi

import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import eu.kanade.tachiyomi.source.model.SManga
import tachiyomi.core.util.system.ImageUtil

/**
 * Used by extensions.
 */
@Suppress("UNUSED")
object AppInfo {
    /**
     * Version code of the host application. May be useful for sharing as User-Agent information.
     * Note that this value differs between forks so logic should not rely on it.
     *
     * @since extension-lib 1.3
     */
    fun getVersionCode(): Int = ani.dantotsu.BuildConfig.VERSION_CODE

    /**
     * Version name of the host application. May be useful for sharing as User-Agent information.
     * Note that this value differs between forks so logic should not rely on it.
     *
     * @since extension-lib 1.3
     */
    fun getVersionName(): String = ani.dantotsu.BuildConfig.VERSION_NAME

    /**
     * A list of supported image MIME types by the reader.
     * e.g. ["image/jpeg", "image/png", ...]
     *
     * @since extension-lib 1.5
     */
    fun getSupportedImageMimeTypes(): List<String> = ImageUtil.ImageType.values().map { it.mime }

    /**
     * Highest [SManga.ContentRating] the user allows.
     *
     * @since tachiyomix 1.7
     */
    fun getMaxContentRating(): SManga.ContentRating {
        if (!PrefManager.getVal<Boolean>(PrefName.NSFWExtension)) return SManga.ContentRating.Teen
        return when (PrefManager.getVal<Int>(PrefName.ExtMaxContentRating)) {
            0 -> SManga.ContentRating.Everyone
            1 -> SManga.ContentRating.Teen
            2 -> SManga.ContentRating.Mature
            else -> SManga.ContentRating.Adults
        }
    }
}
