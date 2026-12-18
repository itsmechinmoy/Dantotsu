package ani.dantotsu.connections.mangabaka

import ani.dantotsu.client
import ani.dantotsu.connections.ServiceWrites
import ani.dantotsu.tryWithSuspend
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.util.concurrent.ConcurrentHashMap

/** One of the user's own library lists. */
data class MangaBakaLibraryList(val id: Long, val name: String, val isPrivate: Boolean, val seriesCount: Int)

/**
 * The user's MangaBaka library lists: named, optionally private groups of series on top of the
 * reading state (like AniList's custom lists). Which lists a series is on comes with each library
 * entry, so [MangaBakaQueries.getUserLibrary] fills [membership] as it pages through the library.
 */
class MangaBakaLibraryLists {
    private val host = MangaBaka.apiHost.removeSuffix("/v1") + "/v2"
    private val q get() = MangaBaka.query

    @Volatile private var cached: List<MangaBakaLibraryList>? = null

    /** Series id to the ids of the lists it is on, from the last full library load. */
    private val membership = ConcurrentHashMap<Long, Set<Long>>()
    /** The load in progress; it replaces [membership] only once every page has loaded. */
    private val pending = ConcurrentHashMap<Long, Set<Long>>()
    @Volatile private var membershipLoadedAt = 0L

    /** The user's lists, private ones included; cached until something changes them. */
    suspend fun all(refresh: Boolean = false): List<MangaBakaLibraryList> {
        if (!refresh) cached?.let { return it }
        if (MangaBaka.token == null || !MangaBaka.hasScope("library.read")) return emptyList()
        val lists = tryWithSuspend {
            val res = q.getWithRefresh("$host/my/library/lists?limit=1000")
            if (res.code !in 200..299) return@tryWithSuspend null
            ((Json.parseToJsonElement(res.text) as? JsonObject)?.get("data") as? JsonArray)
                ?.mapNotNull { (it as? JsonObject)?.let(::mapList) }
        } ?: return cached ?: emptyList()
        cached = lists
        return lists
    }

    /** Records the lists one library entry is on, from a `/v2/my/library` item's `lists`. */
    internal fun record(seriesId: Long, lists: JsonArray?) {
        pending[seriesId] = lists?.mapNotNull { ((it as? JsonObject)?.get("id") as? JsonPrimitive)?.longOrNull }?.toSet().orEmpty()
    }

    internal fun startRecording() = pending.clear()

    internal fun finishRecording() {
        membership.clear()
        membership.putAll(pending)
        pending.clear()
        membershipLoadedAt = System.currentTimeMillis()
    }

    /**
     * Every list, and whether the series is on it. Loads the library first when its membership
     * is older than ten minutes, since MangaBaka has no per-series lookup. Null when the user has
     * no lists or they could not be read; the editor then shows no list switches.
     */
    suspend fun forSeries(seriesId: Long): LinkedHashMap<String, Boolean>? {
        val lists = all().takeIf { it.isNotEmpty() } ?: return null
        if (System.currentTimeMillis() - membershipLoadedAt > 10 * 60_000L) q.getUserLibrary()
        if (membershipLoadedAt == 0L) return null
        val on = membership[seriesId].orEmpty()
        return lists.associateTo(LinkedHashMap()) { it.name to (it.id in on) }
    }

    /** The list ids for the [names] switched on, for a library write's `lists` field. */
    fun idsFor(names: Collection<String>): List<Long>? {
        val lists = cached ?: return null
        return names.mapNotNull { name -> lists.firstOrNull { it.name == name }?.id }
    }

    /** Called after a write set the series' lists, so the next editor shows them without a reload. */
    fun remember(seriesId: Long, listIds: Collection<Long>) {
        membership[seriesId] = listIds.toSet()
    }

    suspend fun create(name: String, isPrivate: Boolean): MangaBakaLibraryList? = tryWithSuspend {
        val res = send("POST", "$host/my/library/lists", mapOf("name" to name.trim(), "is_private" to isPrivate))
        val list = ((res?.takeIf { it.code in 200..299 }?.let { Json.parseToJsonElement(it.text) } as? JsonObject)
            ?.get("data") as? JsonObject)?.let(::mapList)
        if (list != null) cached = (cached.orEmpty() + list).sortedBy { it.name.lowercase() }
        list
    }

    suspend fun rename(id: Long, name: String): Boolean = update(id, mapOf("name" to name.trim()))

    suspend fun setPrivate(id: Long, isPrivate: Boolean): Boolean = update(id, mapOf("is_private" to isPrivate))

    /** Deletes the list; the series on it stay in the library. */
    suspend fun delete(id: Long): Boolean {
        val ok = tryWithSuspend { send("DELETE", "$host/my/library/lists/$id", null)?.code in 200..299 } == true
        if (ok) {
            cached = cached?.filterNot { it.id == id }
            membership.replaceAll { _, ids -> ids - id }
        }
        return ok
    }

    private suspend fun update(id: Long, body: Map<String, Any?>): Boolean {
        val ok = tryWithSuspend { send("PATCH", "$host/my/library/lists/$id", body)?.code in 200..299 } == true
        if (ok) all(refresh = true)
        return ok
    }

    private suspend fun send(method: String, url: String, body: Map<String, Any?>?): com.lagradost.nicehttp.NiceResponse? {
        if (MangaBaka.token == null) return null
        suspend fun once(): com.lagradost.nicehttp.NiceResponse {
            val headers = q.getAuthHeaders() + ("Content-Type" to "application/json")
            val json = body?.let { ServiceWrites.jsonBody(it) }
            return when (method) {
                "POST" -> client.post(url, headers = headers, json = json)
                "PATCH" -> client.patch(url, headers = headers, json = json)
                else -> client.delete(url, headers = headers)
            }
        }
        var res = once()
        if (res.code == 401 && MangaBaka.refreshToken() != null) res = once()
        return res
    }

    private fun mapList(o: JsonObject): MangaBakaLibraryList? {
        val id = (o["id"] as? JsonPrimitive)?.longOrNull ?: return null
        return MangaBakaLibraryList(
            id = id,
            name = (o["name"] as? JsonPrimitive)?.content ?: return null,
            isPrivate = (o["is_private"] as? JsonPrimitive)?.booleanOrNull == true,
            seriesCount = (o["series_count"] as? JsonPrimitive)?.intOrNull ?: 0,
        )
    }

    /** Forgets everything; called on logout. */
    fun clear() {
        cached = null
        membership.clear()
        membershipLoadedAt = 0L
    }
}
