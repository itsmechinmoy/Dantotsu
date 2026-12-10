package ani.dantotsu.media

import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.getAppString
import ani.dantotsu.snackString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Whether [v] is an empty or in-range whole number for a counter capped at [max]. */
internal fun acceptsCount(v: String, max: Int?): Boolean {
    if (v.isEmpty()) return true
    val n = v.toIntOrNull() ?: return false
    return n in 0..(max ?: Int.MAX_VALUE) && v.length <= (max ?: 99999).toString().length
}

/** Whether [v] is an empty or valid 0..10 score text. */
internal fun acceptsScore(v: String): Boolean {
    if (v.isEmpty()) return true
    val n = v.toDoubleOrNull() ?: return false
    return n in 0.0..10.0 && v.length <= 4
}

/** Removes [media] from the user's list, reporting the outcome; [onDeleted] runs on success. */
internal suspend fun deleteListEntry(media: Media, scope: CoroutineScope, onDeleted: () -> Unit) {
    media.deleteFromList(scope, onSuccess = {
        Refresh.all()
        snackString(getAppString(R.string.deleted_from_list))
        onDeleted()
    }, onError = { e ->
        withContext(Dispatchers.Main) {
            snackString(ani.dantotsu.currContext()?.getString(R.string.delete_fail_reason, e.message))
        }
    }, onNotFound = {
        snackString(getAppString(R.string.no_list_id))
    })
}
