package ani.dantotsu.connections

import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.FuzzyDate
import ani.dantotsu.connections.comick.Comick
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.mal.MALQueries
import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.media.Media
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Where list writes go.
 *
 * What the app *shows* comes from the active service only. What the user *changes* is synced
 * everywhere: a save, a progress update or a removal goes to the active service first, then to
 * every other service the user is signed in to that the title maps to (AniList through
 * [Media.anilistId], MAL through [Media.idMAL], MangaBaka and Comick through their own id lookups).
 *
 * AniList and MAL keep their own write paths (rescue-mode queueing, custom lists, dates and so on),
 * so for them this object only adds the MangaBaka / Comick copies. When Comick or MangaBaka is
 * active, this object does the whole fan-out.
 */
object ServiceWrites {

    /**
     * List fields beyond status, progress and score, from the full list editor. A null field was
     * not shown in the editor and is left as it is everywhere; an empty one was cleared there.
     * MangaBaka saves all of them, Comick only the volume.
     */
    data class ListExtras(
        val volumes: Int? = null,
        val rereads: Int? = null,
        val notes: String? = null,
        val isPrivate: Boolean? = null,
        val start: FuzzyDate? = null,
        val end: FuzzyDate? = null,
        /** MangaBaka only: list priority (10, 20, 30). */
        val priority: Int? = null,
        /** MangaBaka only: the ids of the user's lists the entry is on; null leaves its lists alone. */
        val lists: List<Long>? = null,
        /** Dates the user cleared in the editor (MAL clears only these). */
        val malClears: MALQueries.MalClears = MALQueries.MalClears(),
        /** The notes, when the user changed them; MAL keeps them as comments. */
        val changedNotes: String? = null,
    )

    /**
     * A request body as a JSON string. NiceHttp drops null values when it encodes a map itself, and
     * a null is how MangaBaka and Comick clear a field, so their writes send this string instead.
     */
    fun jsonBody(fields: Map<String, Any?>): String = toJson(fields).toString()

    private fun toJson(value: Any?): JsonElement = when (value) {
        null -> JsonNull
        is JsonElement -> value
        is Number -> JsonPrimitive(value)
        is Boolean -> JsonPrimitive(value)
        is Map<*, *> -> JsonObject(value.entries.associate { (k, v) -> k.toString() to toJson(v) })
        is Iterable<*> -> JsonArray(value.map { toJson(it) })
        else -> JsonPrimitive(value.toString())
    }

    /** MangaBaka's "considering" list state, as an editor status. */
    const val CONSIDERING = "CONSIDERING"

    /** The active service when it is Comick or MangaBaka, else null. */
    fun isolatedService(): MediaServiceType? =
        MediaServiceType.current().takeIf { it == MediaServiceType.MANGABAKA || it == MediaServiceType.COMICK }

    /**
     * [isolatedService] for this title: MangaBaka has no anime, so an anime opened while MangaBaka
     * is active is written the AniList way.
     */
    fun isolatedFor(media: Media): MediaServiceType? =
        isolatedService()?.takeUnless { it == MediaServiceType.MANGABAKA && media.anime != null }

    private fun alId(media: Media): Int? = media.anilistId?.takeIf { Anilist.token != null }

    /**
     * Comick / MangaBaka active: saves there, then copies the change to AniList, MAL and the other
     * one. Returns null when AniList or MAL is active (the caller does its own write), otherwise
     * whether the save on the active service worked. [score] is out of 100.
     */
    suspend fun saveIsolated(
        media: Media, editorStatus: String?, progress: Int?, score: Int?, extras: ListExtras? = null,
    ): Boolean? {
        val active = isolatedFor(media) ?: return null
        val ok = when (active) {
            MediaServiceType.MANGABAKA -> MangaBaka.query.editList(media, editorStatus, progress, score, extras)
            else -> Comick.query.editList(media, editorStatus, progress, score, extras?.volumes, volumeShown = extras != null && media.manga != null)
        }
        // "Considering" is MangaBaka's own; every other service gets Planning.
        val status = if (editorStatus == CONSIDERING) "PLANNING" else editorStatus
        alId(media)?.let { id ->
            runCatching {
                Anilist.mutation.editList(
                    id, progress = progress, progressVolumes = extras?.volumes, score = score,
                    repeat = extras?.rereads, notes = extras?.notes, status = status,
                    startedAt = extras?.start, completedAt = extras?.end,
                )
            }
        }
        runCatching {
            MAL.query.editList(
                media.idMAL, media.anime != null, progress, score, status ?: "CURRENT",
                rewatch = extras?.rereads, start = extras?.start, end = extras?.end,
                clear = extras?.malClears ?: MALQueries.MalClears(),
                volumes = extras?.volumes, comments = extras?.changedNotes,
            )
        }
        mirrorSave(media, status, progress, score, skip = active, extras = extras)
        return ok
    }

    /** Progress counterpart of [saveIsolated]. */
    suspend fun progressIsolated(media: Media, progress: Int): Boolean? {
        val active = isolatedFor(media) ?: return null
        val ok = when (active) {
            MediaServiceType.MANGABAKA -> MangaBaka.query.updateProgress(media, progress)
            else -> Comick.query.updateProgress(media, progress)
        }
        // As on MangaBaka and Comick: progress keeps a reread or a finished entry as it is.
        val status = when (media.userStatus) {
            "REPEATING", "COMPLETED" -> media.userStatus!!
            else -> "CURRENT"
        }
        alId(media)?.let { id -> runCatching { Anilist.mutation.editList(id, progress, status = status) } }
        runCatching { MAL.query.editList(media.idMAL, media.anime != null, progress, null, status) }
        mirrorProgress(media, progress, skip = active)
        return ok
    }

    /** Removal counterpart of [saveIsolated]. */
    suspend fun deleteIsolated(media: Media): Boolean? {
        val active = isolatedFor(media) ?: return null
        val ok = when (active) {
            MediaServiceType.MANGABAKA -> MangaBaka.query.deleteList(media)
            else -> Comick.query.deleteList(media)
        }
        alId(media)?.let { id ->
            runCatching {
                val listId = Anilist.query.userMediaDetails(media.copy(id = id)).userListId
                if (listId != null) Anilist.mutation.deleteList(listId)
            }
        }
        runCatching { MAL.query.deleteList(media.anime != null, media.idMAL) }
        mirrorDelete(media, skip = active)
        return ok
    }

    /** Copies a save to MangaBaka (manga only) and Comick when signed in, except [skip]. */
    suspend fun mirrorSave(
        media: Media, status: String?, progress: Int?, score: Int?,
        skip: MediaServiceType? = null, extras: ListExtras? = null,
    ) {
        if (skip != MediaServiceType.MANGABAKA && media.anime == null && MangaBaka.token != null) {
            runCatching { MangaBaka.query.editList(media, status, progress, score, extras) }
        }
        if (skip != MediaServiceType.COMICK && Comick.token != null) {
            runCatching { Comick.query.editList(media, status, progress, score, extras?.volumes, volumeShown = extras != null && media.manga != null) }
        }
    }

    suspend fun mirrorProgress(media: Media, progress: Int, skip: MediaServiceType? = null) {
        if (skip != MediaServiceType.MANGABAKA && media.anime == null && MangaBaka.token != null) {
            runCatching { MangaBaka.query.updateProgress(media, progress) }
        }
        if (skip != MediaServiceType.COMICK && Comick.token != null) {
            runCatching { Comick.query.updateProgress(media, progress) }
        }
    }

    suspend fun mirrorDelete(media: Media, skip: MediaServiceType? = null) {
        if (skip != MediaServiceType.MANGABAKA && media.anime == null && MangaBaka.token != null) {
            runCatching { MangaBaka.query.deleteList(media) }
        }
        if (skip != MediaServiceType.COMICK && Comick.token != null) {
            runCatching { Comick.query.deleteList(media) }
        }
    }
}
