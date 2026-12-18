package ani.dantotsu.connections.mangabaka

import ani.dantotsu.client
import ani.dantotsu.media.Media
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.tryWithSuspend
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.io.Serializable
import java.net.URLEncoder

/** A stack as lists show it: title, owner, counts and up to a few cover images. */
data class MangaBakaStack(
    val id: Long,
    val title: String,
    val url: String,
    val kind: String,
    val ownerName: String?,
    val ownerUsername: String?,
    val entryCount: Int,
    val voteCount: Int,
    val saveCount: Int,
    val isSpoiler: Boolean,
    val isAdult: Boolean,
    val covers: List<String>,
    val visibility: String? = null,
) : Serializable

/** One title in a stack, in its rank, with the curator's note. */
data class MangaBakaStackEntry(val rank: Int, val note: String?, val media: Media)

/** A stack with its description and entries. */
data class MangaBakaStackDetail(
    val stack: MangaBakaStack,
    val description: String?,
    val entries: List<MangaBakaStackEntry>,
    /** Entries the API withheld (for example over the content filter). */
    val hiddenCount: Int,
)

/** The user's vote / save / follow state on a stack. */
data class MangaBakaStackStatus(val voted: Boolean, val saved: Boolean, val followed: Boolean)

/** One of the user's own stacks, with whether [Media] can still be added to it. */
data class MangaBakaOwnStack(val id: Long, val title: String, val entryCount: Int, val canAdd: Boolean)

/**
 * One entry of a stack being edited. [media] is null when the API withheld the series (for
 * example over the content filter): it is still saved back, so editing never drops it.
 */
data class MangaBakaStackEditEntry(val seriesId: Long, val note: String?, val media: Media?)

/** Everything `PUT /my/stacks/{id}` replaces, plus the [token] that guards against a stale edit. */
data class MangaBakaStackDraft(
    val title: String,
    val description: String?,
    val contentRating: String,
    val isSpoiler: Boolean,
    val commentsEnabled: Boolean,
    val visibility: String,
    val token: String,
    val entries: List<MangaBakaStackEditEntry>,
)

/** What saving an edited stack did. */
enum class StackSaveResult { SAVED, STALE, FAILED }

/** A page of stacks and whether another follows. */
data class MangaBakaStackPage(val stacks: List<MangaBakaStack>, val hasNext: Boolean)

/**
 * MangaBaka Stacks: curated, ranked lists of series made by users. Reading public stacks needs no
 * login; the user's own, saved and followed stacks need `stack.read`, and changing anything needs
 * `stack.write` (see [MangaBaka.hasScope]).
 */
class MangaBakaStacks {
    private val host = MangaBaka.apiHost.removeSuffix("/v1") + "/v2"
    private val q get() = MangaBaka.query

    private fun adultParam(): String =
        if (PrefManager.getVal<Boolean>(PrefName.AdultOnly)) "" else "&content_rating=safe&content_rating=suggestive"

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Newest public stacks. */
    suspend fun browse(page: Int = 1): MangaBakaStackPage = list("$host/stacks?page=$page&limit=20${adultParam()}")

    /** Stacks whose title matches [query]. */
    suspend fun search(query: String, page: Int = 1): MangaBakaStackPage =
        list("$host/stacks/search?q=${enc(query)}&page=$page&limit=20${adultParam()}")

    /** Public stacks that include the series. */
    suspend fun forSeries(seriesId: Long, page: Int = 1): MangaBakaStackPage =
        list("$host/series/$seriesId/stacks?page=$page&limit=20${adultParam()}")

    /** A user's public stacks. */
    suspend fun forUser(username: String, page: Int = 1): MangaBakaStackPage =
        list("$host/users/${enc(username)}/stacks?page=$page&limit=20${adultParam()}")

    /** The signed-in user's own stacks, drafts included. */
    suspend fun mine(page: Int = 1): MangaBakaStackPage = list("$host/my/stacks?page=$page&limit=20", authed = true)

    suspend fun saved(page: Int = 1): MangaBakaStackPage = list("$host/my/stacks/saved?page=$page&limit=20", authed = true)

    suspend fun followed(page: Int = 1): MangaBakaStackPage = list("$host/my/stacks/followed?page=$page&limit=20", authed = true)

    private suspend fun list(url: String, authed: Boolean = false): MangaBakaStackPage = tryWithSuspend {
        if (authed && !MangaBaka.hasScope("stack.read")) return@tryWithSuspend null
        val res = if (authed || MangaBaka.token != null) q.getWithRefresh(url, fallbackPublic = !authed) else client.get(url)
        if (res.code !in 200..299) return@tryWithSuspend null
        val root = Json.parseToJsonElement(res.text) as? JsonObject ?: return@tryWithSuspend null
        val stacks = (root["data"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(::mapStack) }.orEmpty()
        val next = (root["pagination"] as? JsonObject)?.str("next")
        MangaBakaStackPage(stacks.filter { allowAdult() || !it.isAdult }, !next.isNullOrBlank())
    } ?: MangaBakaStackPage(emptyList(), false)

    /** A stack with its entries; the user's own stacks come from `/my` so drafts open too. */
    suspend fun detail(id: Long, own: Boolean = false): MangaBakaStackDetail? = tryWithSuspend {
        val url = if (own && MangaBaka.hasScope("stack.read")) "$host/my/stacks/$id" else "$host/stacks/$id"
        val res = if (MangaBaka.token != null) q.getWithRefresh(url, fallbackPublic = true) else client.get(url)
        if (res.code !in 200..299) return@tryWithSuspend null
        val data = (Json.parseToJsonElement(res.text) as? JsonObject)?.get("data") as? JsonObject
            ?: return@tryWithSuspend null
        val stack = mapStack(data)
        var hidden = 0
        val entries = (data["entries"] as? JsonArray)?.mapNotNull { elem ->
            val e = elem as? JsonObject ?: return@mapNotNull null
            val series = e["series"] as? JsonObject
            if (series == null) { hidden++; return@mapNotNull null }
            val media = q.mapProfileSeries(series) ?: return@mapNotNull null
            if (!allowAdult() && media.isAdult) { hidden++; return@mapNotNull null }
            MangaBakaStackEntry(e.int("rank") ?: 0, e.str("note")?.takeIf { it.isNotBlank() }, media)
        }.orEmpty().sortedBy { it.rank }
        MangaBakaStackDetail(stack, data.str("description")?.takeIf { it.isNotBlank() }, entries, hidden)
    }

    /** Whether the user has voted for, saved or followed the stack. */
    suspend fun status(id: Long): MangaBakaStackStatus? = tryWithSuspend {
        if (!MangaBaka.hasScope("stack.read")) return@tryWithSuspend null
        val res = q.getWithRefresh("$host/my/stacks/status?id=$id")
        if (res.code !in 200..299) return@tryWithSuspend null
        val row = ((Json.parseToJsonElement(res.text) as? JsonObject)?.get("data") as? JsonArray)
            ?.firstOrNull() as? JsonObject ?: return@tryWithSuspend null
        MangaBakaStackStatus(row.bool("has_voted"), row.bool("has_saved"), row.bool("has_followed"))
    }

    suspend fun setVoted(id: Long, on: Boolean) = toggle("votes", id, on)
    suspend fun setSaved(id: Long, on: Boolean) = toggle("saved", id, on)
    suspend fun setFollowed(id: Long, on: Boolean) = toggle("followed", id, on)

    private suspend fun toggle(kind: String, id: Long, on: Boolean): Boolean =
        write(if (on) "PUT" else "DELETE", "$host/my/stacks/$kind/$id", null)

    /** The user's own stacks, each saying whether the series can still be added to it. */
    suspend fun mineForSeries(seriesId: Long): List<MangaBakaOwnStack> = tryWithSuspend {
        if (!MangaBaka.hasScope("stack.read")) return@tryWithSuspend null
        val res = q.getWithRefresh("$host/my/series/$seriesId/stacks")
        if (res.code !in 200..299) return@tryWithSuspend null
        ((Json.parseToJsonElement(res.text) as? JsonObject)?.get("data") as? JsonArray)?.mapNotNull { elem ->
            val o = elem as? JsonObject ?: return@mapNotNull null
            MangaBakaOwnStack(
                o.long("id") ?: return@mapNotNull null, o.str("title") ?: "Stack",
                o.int("entry_count") ?: 0, o.bool("can_add"),
            )
        }
    }.orEmpty()

    /** Adds the series to the end of one of the user's stacks. */
    suspend fun addEntry(stackId: Long, seriesId: Long, note: String? = null): Boolean =
        write("POST", "$host/my/stacks/$stackId/entries", mapOf("series_id" to seriesId, "note" to note))

    /**
     * Creates a stack (MangaBaka starts it as a draft) holding [seriesIds] in order.
     * Returns the new stack's id, or null on failure.
     */
    suspend fun create(title: String, description: String?, seriesIds: List<Long>): Long? = tryWithSuspend {
        if (!MangaBaka.hasScope("stack.write")) return@tryWithSuspend null
        val body = mapOf(
            "title" to title,
            "description" to description,
            "content_rating" to "safe",
            "is_spoiler" to false,
            "is_comments_enabled" to true,
            "entries" to seriesIds.map { mapOf("series_id" to it, "note" to null) },
        )
        val res = send("POST", "$host/my/stacks", body)
        if (res == null || res.code !in 200..299) return@tryWithSuspend null
        ((Json.parseToJsonElement(res.text) as? JsonObject)?.get("data") as? JsonObject)?.long("id")
    }

    /** The user's stack with every entry (withheld ones included) and its edit token. */
    suspend fun forEditing(id: Long): MangaBakaStackDraft? = tryWithSuspend {
        if (!MangaBaka.hasScope("stack.read")) return@tryWithSuspend null
        val res = q.getWithRefresh("$host/my/stacks/$id")
        if (res.code !in 200..299) return@tryWithSuspend null
        val d = (Json.parseToJsonElement(res.text) as? JsonObject)?.get("data") as? JsonObject
            ?: return@tryWithSuspend null
        val entries = (d["entries"] as? JsonArray)?.mapNotNull { elem ->
            val e = elem as? JsonObject ?: return@mapNotNull null
            val seriesId = e.long("series_id") ?: return@mapNotNull null
            Triple(e.int("rank") ?: 0, seriesId, e)
        }.orEmpty().sortedBy { it.first }.map { (_, seriesId, e) ->
            MangaBakaStackEditEntry(seriesId, e.str("note"), (e["series"] as? JsonObject)?.let { q.mapProfileSeries(it) })
        }
        MangaBakaStackDraft(
            title = d.str("title") ?: "",
            description = d.str("description"),
            contentRating = d.str("content_rating") ?: "safe",
            isSpoiler = d.bool("is_spoiler"),
            commentsEnabled = d.bool("is_comments_enabled"),
            visibility = d.str("visibility") ?: "draft",
            token = d.str("token") ?: return@tryWithSuspend null,
            entries = entries,
        )
    }

    /**
     * Saves the details and the whole entry list in the draft's order. [StackSaveResult.STALE]
     * means the stack changed elsewhere since it was loaded (MangaBaka answers 409).
     */
    suspend fun save(id: Long, draft: MangaBakaStackDraft): StackSaveResult = tryWithSuspend {
        if (!MangaBaka.hasScope("stack.write")) return@tryWithSuspend StackSaveResult.FAILED
        val body = mapOf(
            "title" to draft.title.trim(),
            "description" to draft.description?.trim()?.takeIf { it.isNotEmpty() },
            "content_rating" to draft.contentRating,
            "is_spoiler" to draft.isSpoiler,
            "is_comments_enabled" to draft.commentsEnabled,
            "token" to draft.token,
            "visibility" to draft.visibility,
            "entries" to draft.entries.map { mapOf("series_id" to it.seriesId, "note" to it.note?.trim()?.takeIf { n -> n.isNotEmpty() }) },
        )
        val res = send("PUT", "$host/my/stacks/$id", body)
        when {
            res == null -> StackSaveResult.FAILED
            res.code == 409 -> StackSaveResult.STALE
            res.code in 200..299 -> StackSaveResult.SAVED
            else -> StackSaveResult.FAILED
        }
    } ?: StackSaveResult.FAILED

    /** Publishes, unlists or returns a stack to draft. */
    suspend fun setVisibility(id: Long, visibility: String): Boolean =
        write("PUT", "$host/my/stacks/$id/visibility", mapOf("visibility" to visibility))

    suspend fun delete(id: Long): Boolean = write("DELETE", "$host/my/stacks/$id", null)

    private suspend fun write(method: String, url: String, body: Map<String, Any?>?): Boolean = tryWithSuspend {
        if (!MangaBaka.hasScope("stack.write")) return@tryWithSuspend false
        send(method, url, body)?.code in 200..299
    } ?: false

    /** Sends an authed request, refreshing the token once on a 401. */
    private suspend fun send(method: String, url: String, body: Map<String, Any?>?): com.lagradost.nicehttp.NiceResponse? {
        suspend fun once(): com.lagradost.nicehttp.NiceResponse {
            val headers = q.getAuthHeaders() + ("Content-Type" to "application/json")
            // A JSON string keeps null values (a cleared description or note) in the request.
            val json = body?.let { ani.dantotsu.connections.ServiceWrites.jsonBody(it) }
            return when (method) {
                "PUT" -> if (json != null) client.put(url, headers = headers, json = json) else client.put(url, headers = headers)
                "POST" -> if (json != null) client.post(url, headers = headers, json = json) else client.post(url, headers = headers)
                else -> client.delete(url, headers = headers)
            }
        }
        if (MangaBaka.token == null) return null
        var res = once()
        if (res.code == 401 && MangaBaka.refreshToken() != null) res = once()
        return res
    }

    private fun mapStack(o: JsonObject): MangaBakaStack {
        val owner = o["owner"] as? JsonObject
        val covers = (o["covers"] as? JsonArray)?.mapNotNull { c ->
            q.resolveRecommendationCover((c as? JsonObject)?.get("cover"))
        }.orEmpty()
        val rating = o.str("content_rating")
        return MangaBakaStack(
            id = o.long("id") ?: 0,
            title = o.str("title") ?: "Stack",
            url = o.str("canonical_url") ?: "https://mangabaka.org/stacks/${o.long("id")}",
            kind = o.str("kind") ?: "personal",
            ownerName = owner?.str("name"),
            ownerUsername = owner?.str("username"),
            entryCount = o.int("entry_count") ?: 0,
            voteCount = o.int("vote_count") ?: 0,
            saveCount = o.int("save_count") ?: 0,
            isSpoiler = o.bool("is_spoiler"),
            isAdult = rating == "erotica" || rating == "pornographic",
            covers = covers,
            visibility = o.str("visibility"),
        )
    }

    private fun allowAdult() = PrefManager.getVal<Boolean>(PrefName.AdultOnly)

    private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.int(key: String) = (this[key] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.long(key: String) = (this[key] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.bool(key: String) = (this[key] as? JsonPrimitive)?.booleanOrNull == true
}
