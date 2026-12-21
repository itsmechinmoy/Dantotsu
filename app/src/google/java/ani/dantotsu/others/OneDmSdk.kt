package ani.dantotsu.others

import android.app.Activity
import android.content.Context
import ani.dantotsu.R
import ani.dantotsu.currActivity
import ani.dantotsu.toast
import ani.dantotsu.util.Logger
import idm.internet.download.manager.sdk.OneDm
import idm.internet.download.manager.sdk.OneDmClient
import idm.internet.download.manager.sdk.OneDmRequest
import idm.internet.download.manager.sdk.OneDmResult

/**
 * Sends downloads to 1DM / 1DM+ through 1DM's SDK (https://www.apps2sd.info/idm/sdk_help.html).
 * The F-Droid build has no SDK, so its copy of this object always reports 1DM as unavailable.
 */
object OneDmSdk {
    /** Header names 1DM refuses in a request. */
    private val BLOCKED_HEADERS = setOf("host", "range", "content-length", "transfer-encoding", "connection")
    private val HEADER_VALUE = Regex("[\\t\\x20-\\x7E]*")

    /**
     * Adds [items] to 1DM, saved under [subfolder] of 1DM's download folder.
     * Calls [onUnavailable] instead when no 1DM the SDK can talk to is installed (none, too old,
     * or only ADM Lite), so the caller can fall back to the old intent.
     */
    fun add(
        context: Context,
        subfolder: String,
        items: List<ExternalDownloadItem>,
        wifiOnly: Boolean,
        onUnavailable: () -> Unit,
    ) {
        if (items.isEmpty()) return
        val client = OneDmClient.get(context.applicationContext)
        client.availability { state ->
            if (state != OneDm.READY.toLong()) {
                onUnavailable()
                return@availability
            }
            val requests = items.map { it.toRequest(subfolder, wifiOnly) }
            // With an activity the SDK shows 1DM's consent sheet and folder picker when they are needed.
            val activity = context as? Activity ?: currActivity()
            requests.chunked(OneDm.MAX_BATCH).forEach { batch ->
                val callback = OneDmClient.Callback { report(it) }
                if (activity != null && !activity.isFinishing) client.addAll(activity, batch, callback)
                else client.addAll(batch, callback)
            }
        }
    }

    private fun ExternalDownloadItem.toRequest(subfolder: String, wifiOnly: Boolean): OneDmRequest {
        val request = OneDmRequest(file.url)
            .fileName(fileName)
            .subfolder(subfolder)
            .wifiOnly(wifiOnly)
        audioUrl?.let { request.audioUrl(it) }
        // Each name once, the last value winning, as the map it came from would.
        val headers = LinkedHashMap<String, Pair<String, String>>()
        file.headers.forEach { (name, value) ->
            val key = name.trim().lowercase()
            if (key.isNotEmpty() && key !in BLOCKED_HEADERS && HEADER_VALUE.matches(value)) {
                headers[key] = name.trim() to value
            }
        }
        headers.values.forEach { (name, value) -> request.header(name, value) }
        return request
    }

    private fun report(result: OneDmResult) {
        if (result.code == OneDm.ERROR_CANCELLED) return
        if (!result.isSuccess) {
            fail(result.code)
            return
        }
        // A batch succeeds as a whole; each item still has its own answer.
        val failed = result.itemCodes?.firstOrNull { it >= 100 && it != OneDm.ERROR_ALREADY_EXISTS }
        if (failed != null) fail(failed) else toast(R.string.sent_to_1dm)
    }

    private fun fail(code: Int) {
        val reason = OneDmClient.describe(code)
        Logger.log("1DM SDK: $code $reason")
        toast(currActivity()?.getString(R.string.onedm_error, reason) ?: reason)
    }
}
