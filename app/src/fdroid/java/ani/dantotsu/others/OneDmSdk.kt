package ani.dantotsu.others

import android.content.Context

/**
 * 1DM's SDK ships only as a prebuilt AAR, so the F-Droid build leaves it out and always uses
 * the old 1DM intent.
 */
object OneDmSdk {
    @Suppress("UNUSED_PARAMETER")
    fun add(
        context: Context,
        subfolder: String,
        items: List<ExternalDownloadItem>,
        wifiOnly: Boolean,
        onUnavailable: () -> Unit,
    ) = onUnavailable()
}
