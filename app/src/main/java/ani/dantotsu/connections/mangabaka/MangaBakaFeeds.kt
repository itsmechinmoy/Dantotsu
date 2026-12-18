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
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import java.net.URLEncoder

/** A news article MangaBaka lists (from Anime News Network). */
data class MangaBakaNews(
    val id: Long,
    val title: String,
    val url: String,
    /** `default`, `releases` or `review`. */
    val type: String,
    val author: String?,
    /** ISO date-time, or null. */
    val publishedAt: String?,
)

/** A before / after pair from an activity card; either side may be null (added, removed). */
data class Change<T>(val from: T?, val to: T?)

/**
 * One activity card. A series card is one reading session of a series: what changed in it.
 * A bulk card stands for 50 or more series changed in half an hour.
 */
sealed class MangaBakaActivity {
    abstract val id: String
    abstract val endedAt: String?

    data class Series(
        override val id: String,
        override val endedAt: String?,
        val media: Media,
        val state: Change<String>?,
        val rating: Change<Double>?,
        val chapter: Change<Double>?,
        val volume: Change<Double>?,
        val isPrivate: Boolean,
    ) : MangaBakaActivity()

    data class Bulk(
        override val id: String,
        override val endedAt: String?,
        /** `added`, `updated` or `removed`. */
        val action: String,
        val seriesCount: Int,
    ) : MangaBakaActivity()
}

data class MangaBakaActivityPage(val items: List<MangaBakaActivity>, val cursor: String?)

/** MangaBaka news and reading activity. */
class MangaBakaFeeds {
    private val host = MangaBaka.apiHost.removeSuffix("/v1") + "/v2"
    private val q get() = MangaBaka.query

    /** The latest news, newest first. Returns the page and whether another follows. */
    suspend fun news(page: Int = 1): Pair<List<MangaBakaNews>, Boolean> = tryWithSuspend {
        val res = client.get("$host/news?page=$page&limit=30")
        if (res.code !in 200..299) return@tryWithSuspend null
        val root = Json.parseToJsonElement(res.text) as? JsonObject ?: return@tryWithSuspend null
        val next = ((root["pagination"] as? JsonObject)?.get("next") as? JsonPrimitive)?.takeIf { it.isString }?.content
        parseNews(root["data"] as? JsonArray) to !next.isNullOrBlank()
    } ?: (emptyList<MangaBakaNews>() to false)

    /** Every article listed for the series, newest first (the API does not page these). */
    suspend fun newsFor(seriesId: Long): List<MangaBakaNews> = tryWithSuspend {
        val res = client.get("$host/series/$seriesId/news")
        if (res.code !in 200..299) return@tryWithSuspend null
        parseNews((Json.parseToJsonElement(res.text) as? JsonObject)?.get("data") as? JsonArray)
    }.orEmpty()

    private fun parseNews(arr: JsonArray?): List<MangaBakaNews> = arr?.mapNotNull { elem ->
        val o = elem as? JsonObject ?: return@mapNotNull null
        MangaBakaNews(
            id = o.long("id") ?: return@mapNotNull null,
            title = o.str("title") ?: return@mapNotNull null,
            url = o.str("url") ?: return@mapNotNull null,
            type = o.str("type") ?: "default",
            author = o.str("author"),
            publishedAt = o.str("published_at"),
        )
    }.orEmpty()

    /**
     * Reading activity, newest first: the signed-in user's own (private entries and removals
     * included) when [username] is null, otherwise that user's public activity. Pass the returned
     * cursor back for the next page.
     */
    suspend fun activity(username: String?, cursor: String? = null): MangaBakaActivityPage = tryWithSuspend {
        val base = if (username == null) {
            if (MangaBaka.token == null) return@tryWithSuspend null
            "$host/my/activity"
        } else "$host/users/${URLEncoder.encode(username, "UTF-8")}/activity"
        val url = "$base?limit=30" + (cursor?.let { "&cursor=${URLEncoder.encode(it, "UTF-8")}" } ?: "")
        val res = if (username == null) q.getWithRefresh(url) else client.get(url)
        if (res.code !in 200..299) return@tryWithSuspend null
        val root = Json.parseToJsonElement(res.text) as? JsonObject ?: return@tryWithSuspend null
        val pagination = root["pagination"] as? JsonObject
        val more = (pagination?.get("more") as? JsonPrimitive)?.booleanOrNull == true
        val allowAdult = PrefManager.getVal<Boolean>(PrefName.AdultOnly)
        val items = (root["data"] as? JsonArray)?.mapNotNull { parseActivity(it as? JsonObject, allowAdult) }.orEmpty()
        MangaBakaActivityPage(items, (pagination?.get("cursor") as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { more })
    } ?: MangaBakaActivityPage(emptyList(), null)

    /** One activity card; null for adult titles when hidden, and for kinds the app doesn't know. */
    private suspend fun parseActivity(o: JsonObject?, allowAdult: Boolean): MangaBakaActivity? {
        val id = o?.str("id") ?: return null
        val endedAt = o.str("ended_at") ?: o.str("started_at")
        return when (o.str("kind")) {
            "series" -> {
                val media = (o["series"] as? JsonObject)?.let { q.mapProfileSeries(it) } ?: return null
                if (!allowAdult && media.isAdult) return null
                val progress = o["progress"] as? JsonObject
                MangaBakaActivity.Series(
                    id = id,
                    endedAt = endedAt,
                    media = media,
                    state = (o["state"] as? JsonObject)?.let { Change(it.str("from"), it.str("to")) },
                    rating = (o["rating"] as? JsonObject)?.numChange(),
                    chapter = (progress?.get("chapter") as? JsonObject)?.numChange(),
                    volume = (progress?.get("volume") as? JsonObject)?.numChange(),
                    isPrivate = (o["is_private"] as? JsonPrimitive)?.booleanOrNull == true,
                )
            }
            "bulk" -> MangaBakaActivity.Bulk(
                id = id,
                endedAt = endedAt,
                action = o.str("action") ?: "updated",
                seriesCount = (o["series_count"] as? JsonPrimitive)?.intOrNull ?: 0,
            )
            // The API asks clients to skip kinds they don't know.
            else -> null
        }
    }

    private fun JsonObject.numChange() = Change(num("from"), num("to"))
    private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.long(key: String) = (this[key] as? JsonPrimitive)?.content?.toLongOrNull()
    private fun JsonObject.num(key: String) = (this[key] as? JsonPrimitive)?.doubleOrNull
}
