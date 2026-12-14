package ani.dantotsu.connections.mal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * The jikan.lucashdo.com mirror serves the same MyAnimeList data as Jikan under its own field
 * names and accepts fewer parameters. This turns a Jikan v4 request into one it accepts, and its
 * reply back into the v4 shape the rest of the app reads.
 */
object JikanEdge {

    const val BASE = "https://jikan.lucashdo.com/v1"

    private val search = setOf(
        "q", "page", "type", "status", "rating", "score", "min_score", "genres",
        "order_by", "sort", "letter", "start_date", "end_date",
    )

    /** Route pattern to the parameters the mirror accepts on it. */
    private val routes: List<Pair<Regex, Set<String>>> = listOf(
        Regex("anime") to search,
        Regex("manga") to search + "magazines",
        Regex("top/(anime|manga)") to setOf("page", "filter"),
        Regex("seasons/(now|\\d+/\\w+)") to setOf("continuing"),
        Regex("seasons/upcoming") to emptySet(),
        Regex("schedules") to setOf("filter"),
        Regex("anime/\\d+/episodes") to setOf("page"),
        Regex("(anime|manga)/\\d+/reviews") to setOf("page", "preliminary", "spoilers"),
        Regex("(anime|manga)/\\d+/(full|characters)") to emptySet(),
        Regex("anime/\\d+/staff") to emptySet(),
        Regex("characters|people|users") to setOf("q", "page"),
        Regex("producers") to setOf("q"),
        Regex("(characters|people|producers)/\\d+/full") to emptySet(),
        Regex("users/[^/]+(/favorites)?") to emptySet(),
    )

    private class Request(val route: String, val params: Map<String, String>) {
        val page get() = params["page"]?.toIntOrNull() ?: 1
    }

    private fun parse(path: String) = Request(
        path.substringBefore('?').trim('/'),
        path.substringAfter('?', "").split('&').filter { '=' in it }
            .associate { it.substringBefore('=') to it.substringAfter('=') },
    )

    /** The mirror's URL for a Jikan [path], or null when it cannot answer it faithfully. */
    fun url(path: String): String? {
        val request = parse(path)
        val accepted = routes.firstOrNull { it.first.matches(request.route) }?.second ?: return null
        // A dropped page or producer filter would answer a different question.
        if (request.page > 1 && "page" !in accepted) return null
        if ("producers" in request.params) return null
        // Manga results carry no rating, so adult entries could not be filtered out here.
        if (request.route == "manga" && request.params["sfw"] == "true") return null
        val query = request.params.filterKeys { it in accepted }
            .entries.joinToString("&") { "${it.key}=${it.value}" }
        return "$BASE/${request.route}" + if (query.isEmpty()) "" else "?$query"
    }

    /** Rewrites the mirror's reply to [path] as Jikan v4 JSON, or null if it has no data. */
    fun convert(path: String, body: String): String? {
        val request = parse(path)
        val root = Json.parseToJsonElement(body) as? JsonObject ?: return null
        val data = root["data"] ?: return null
        val route = request.route
        val converted: JsonElement = when {
            route == "anime" || route == "manga" || route == "schedules" ||
                route.startsWith("top/") || route.startsWith("seasons/") -> mediaList(request, data)
            route.endsWith("/episodes") -> data.map(::episode)
            route.endsWith("/reviews") -> data.map(::review)
            route.endsWith("/staff") -> data.map(::staff)
            route.endsWith("/favorites") -> favorites(data.obj())
            route.startsWith("users/") -> user(data.obj())
            route == "users" -> data.map(::user)
            route == "characters" || route == "people" || route == "producers" -> data.map(::ref)
            route.startsWith("characters/") -> characterFull(data.obj())
            route.startsWith("people/") -> personFull(data.obj())
            route.startsWith("producers/") -> producerFull(data.obj())
            route.endsWith("/characters") -> data.map(::mediaCharacter)
            route.endsWith("/full") -> media(data.obj())
            else -> return null
        }
        return buildJsonObject {
            put("data", converted)
            pagination(root)?.let { put("pagination", it) }
        }.toString()
    }

    private fun pagination(root: JsonObject): JsonObject? {
        val meta = (root["meta"] as? JsonObject)?.get("pagination") as? JsonObject ?: return null
        val page = meta.text("page")?.toIntOrNull() ?: 1
        val hasNext = (meta["hasNextPage"] as? JsonPrimitive)?.booleanOrNull == true
        return buildJsonObject {
            put("last_visible_page", if (hasNext) page + 1 else page)
            put("has_next_page", hasNext)
        }
    }

    private fun mediaList(request: Request, data: JsonElement): JsonArray {
        // Unfiltered schedules arrive grouped by weekday.
        var items = when (data) {
            is JsonObject -> data.values.flatMap { it as? JsonArray ?: JsonArray(emptyList()) }
            is JsonArray -> data
            else -> emptyList()
        }.filterIsInstance<JsonObject>()
        if (request.params["sfw"] == "true") {
            items = items.filterNot { it.text("rating")?.startsWith("Rx") == true }
        }
        // Home rows ask for a few entries; the mirror always sends a whole page or season.
        val limit = request.params["limit"]?.toIntOrNull()
        val isRow = request.route != "anime" && request.route != "manga"
        if (isRow && limit != null && request.page == 1) items = items.take(limit)
        return JsonArray(items.map(::media))
    }

    private fun media(o: JsonObject): JsonObject = buildJsonObject {
        copy(o, "malId", "mal_id")
        copy(o, "title", "title")
        copy(o, "titleEnglish", "title_english")
        copy(o, "titleJapanese", "title_japanese")
        copy(o, "titleSynonyms", "title_synonyms")
        images(o)
        for (key in listOf(
            "synopsis", "rank", "popularity", "episodes", "chapters", "volumes", "type", "status",
            "url", "duration", "rating", "season", "year", "broadcast", "source", "favorites",
            "members",
        )) copy(o, key, key)
        // Unscored titles come as 0 here and as null from Jikan.
        o.text("score")?.toFloatOrNull()?.takeIf { it > 0f }?.let { put("score", it) }
        copy(o, "scoredBy", "scored_by")
        dates(o, "aired")
        dates(o, "published")
        for (key in listOf(
            "genres", "themes", "demographics", "studios", "producers", "licensors",
        )) (o[key] as? JsonArray)?.let { put(key, it.map(::ref)) }
        (o["authors"] as? JsonArray)?.let { authors ->
            putJsonArray("authors") {
                authors.filterIsInstance<JsonObject>().forEach { addJsonObject { put("person", ref(it)) } }
            }
        }
        (o["trailer"] as? JsonObject)?.let { trailer ->
            putJsonObject("trailer") {
                copy(trailer, "youtubeId", "youtube_id")
                copy(trailer, "embedUrl", "embed_url")
            }
        }
        (o["themeSongs"] as? JsonObject)?.let { songs ->
            putJsonObject("theme") {
                put("openings", songLines(songs["openings"]))
                put("endings", songLines(songs["endings"]))
            }
        }
        (o["relations"] as? JsonArray)?.let { put("relations", relations(it)) }
        (o["externalLinks"] as? JsonArray)?.let { put("external", it) }
        (o["streaming"] as? JsonArray)?.let { put("streaming", it) }
    }

    private fun songLines(songs: JsonElement?): JsonArray = buildJsonArray {
        (songs as? JsonArray)?.filterIsInstance<JsonObject>()?.forEach { song ->
            val artist = song.text("artist")?.let { " by $it" }.orEmpty()
            val episodes = song.text("episodes")?.let { " ($it)" }.orEmpty()
            add("\"${song.text("title").orEmpty()}\"$artist$episodes")
        }
    }

    /** One entry per relation name, the way Jikan groups them. */
    private fun relations(flat: JsonArray): JsonArray = buildJsonArray {
        flat.filterIsInstance<JsonObject>().groupBy { it.text("relation").orEmpty() }
            .forEach { (relation, entries) ->
                addJsonObject {
                    put("relation", relation)
                    putJsonArray("entry") {
                        entries.forEach { entry ->
                            addJsonObject {
                                copy(entry, "malId", "mal_id")
                                copy(entry, "type", "type")
                                copy(entry, "title", "name")
                            }
                        }
                    }
                }
            }
    }

    private fun episode(o: JsonObject) = buildJsonObject {
        copy(o, "number", "mal_id")
        copy(o, "title", "title")
        copy(o, "filler", "filler")
        isoDate(o.text("aired"))?.let { put("aired", it) }
    }

    private fun review(o: JsonObject) = buildJsonObject {
        put("mal_id", o.text("reviewId")?.toIntOrNull() ?: 0)
        copy(o, "url", "url")
        copy(o, "date", "date")
        copy(o, "score", "score")
        copy(o, "reviewText", "review")
        copy(o, "isSpoiler", "is_spoiler")
        copy(o, "isPreliminary", "is_preliminary")
        o.text("tag")?.let { tag -> putJsonArray("tags") { add(tag) } }
        (o["reactions"] as? JsonObject)?.let { reactions ->
            putJsonObject("reactions") {
                for (key in listOf("overall", "nice", "funny", "confusing", "informative", "creative")) {
                    copy(reactions, key, key)
                }
                copy(reactions, "loveIt", "love_it")
                copy(reactions, "wellWritten", "well_written")
            }
        }
        putJsonObject("user") {
            copy(o, "username", "username")
            images(o)
        }
    }

    /** A character, person or studio reference. */
    private fun ref(o: JsonObject) = buildJsonObject {
        copy(o, "malId", "mal_id")
        copy(o, "name", "name")
        copy(o, "url", "url")
        copy(o, "favorites", "favorites")
        images(o)
    }

    private fun mediaCharacter(o: JsonObject) = buildJsonObject {
        put("character", ref(o))
        copy(o, "role", "role")
        putJsonArray("voice_actors") {
            (o["voiceActors"] as? JsonArray)?.filterIsInstance<JsonObject>()?.forEach { actor ->
                addJsonObject {
                    put("person", ref(actor))
                    copy(actor, "language", "language")
                }
            }
        }
    }

    private fun staff(o: JsonObject) = buildJsonObject {
        put("person", ref(o))
        putJsonArray("positions") { o.text("role")?.let { add(it) } }
    }

    private fun user(o: JsonObject) = buildJsonObject {
        copy(o, "username", "username")
        copy(o, if ("profileUrl" in o) "profileUrl" else "url", "url")
        images(o, "avatarUrl")
    }

    private fun favorites(o: JsonObject) = buildJsonObject {
        for (kind in listOf("anime", "manga")) {
            putJsonArray(kind) {
                (o[kind] as? JsonArray)?.filterIsInstance<JsonObject>()?.forEach { entry ->
                    addJsonObject {
                        copy(entry, "malId", "mal_id")
                        copy(entry, "title", "title")
                        copy(entry, "url", "url")
                        copy(entry, "type", "type")
                        copy(entry, "startYear", "start_year")
                        images(entry)
                    }
                }
            }
        }
    }

    private fun characterFull(o: JsonObject) = buildJsonObject {
        copy(o, "malId", "mal_id")
        copy(o, "name", "name")
        copy(o, "url", "url")
        copy(o, "about", "about")
        images(o)
        for (kind in listOf("anime", "manga")) {
            put(kind, (o[kind] ?: JsonArray(emptyList())).map { role ->
                buildJsonObject {
                    copy(role, "role", "role")
                    put(kind, roleMedia(role, "malId", "title", "imageUrl"))
                }
            })
        }
        put("voices", (o["voices"] ?: JsonArray(emptyList())).map { voice ->
            buildJsonObject {
                copy(voice, "language", "language")
                put("person", ref(voice))
            }
        })
    }

    private fun personFull(o: JsonObject) = buildJsonObject {
        copy(o, "malId", "mal_id")
        copy(o, "name", "name")
        copy(o, "url", "url")
        copy(o, "birthday", "birthday")
        copy(o, "favorites", "favorites")
        copy(o, "about", "about")
        images(o)
        for (kind in listOf("anime", "manga")) {
            put(kind, (o[kind] ?: JsonArray(emptyList())).map { work ->
                buildJsonObject {
                    (work["positions"] as? JsonArray)?.let { positions ->
                        put("position", positions.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.joinToString())
                    }
                    put(kind, roleMedia(work, "${kind}Id", "${kind}Title", "imageUrl"))
                }
            })
        }
        put("voices", (o["voices"] ?: JsonArray(emptyList())).map { voice ->
            buildJsonObject {
                copy(voice, "characterRole", "role")
                put("anime", roleMedia(voice, "animeId", "animeTitle", "animeImageUrl"))
                putJsonObject("character") {
                    copy(voice, "characterId", "mal_id")
                    copy(voice, "characterName", "name")
                    images(voice, "characterImageUrl")
                }
            }
        })
    }

    private fun roleMedia(o: JsonObject, id: String, title: String, image: String) = buildJsonObject {
        copy(o, id, "mal_id")
        copy(o, title, "title")
        images(o, image)
    }

    private fun producerFull(o: JsonObject) = buildJsonObject {
        copy(o, "malId", "mal_id")
        copy(o, "url", "url")
        copy(o, "favorites", "favorites")
        copy(o, "established", "established")
        copy(o, "about", "about")
        images(o)
        putJsonArray("titles") {
            addJsonObject {
                put("type", "Default")
                copy(o, "name", "title")
            }
        }
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.dates(o: JsonObject, key: String) {
        val range = o[key] as? JsonObject
        // List entries have flat startDate/endDate instead of an aired/published object.
        val from = isoDate(range?.text("from") ?: o.text("startDate"))
        val to = isoDate(range?.text("to") ?: o.text("endDate"))
        if (from == null && to == null) return
        putJsonObject(key) {
            from?.let { put("from", it) }
            to?.let { put("to", it) }
        }
    }

    private val months = listOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
    )

    /** yyyy-MM-dd from any of the date forms the mirror uses. */
    private fun isoDate(raw: String?): String? {
        val text = raw?.substringBefore(" - ")?.substringBefore(" to ")?.trim()?.removeSuffix(" -")
            ?: return null
        Regex("\\d{4}-\\d{2}-\\d{2}.*").matchEntire(text)?.let { return text }
        Regex("(\\d{4})(\\d{2})(\\d{2})").matchEntire(text)?.destructured?.let { (year, month, day) ->
            return "$year-${month.takeIf { it != "00" } ?: "01"}-${day.takeIf { it != "00" } ?: "01"}"
        }
        val (month, day, year) = Regex("([A-Z][a-z]{2}) (?:(\\d{1,2}), )?(\\d{4})")
            .matchEntire(text)?.destructured ?: return null
        val number = months.indexOf(month) + 1
        if (number == 0) return null
        return "$year-${number.toString().padStart(2, '0')}-${day.ifEmpty { "1" }.padStart(2, '0')}"
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.images(o: JsonObject, key: String = "imageUrl") {
        val sizes = o["images"] as? JsonObject
        val image = sizes?.text("medium") ?: o.text(key) ?: return
        putJsonObject("images") {
            putJsonObject("jpg") {
                put("image_url", image)
                put("small_image_url", sizes?.text("small") ?: image)
                put("large_image_url", sizes?.text("large") ?: image)
            }
        }
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.copy(o: JsonObject, from: String, to: String) {
        val value = o[from]
        if (value != null && value !is JsonNull) put(to, value)
    }

    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonElement.obj() = this as? JsonObject ?: JsonObject(emptyMap())

    private fun JsonElement.map(transform: (JsonObject) -> JsonObject) =
        JsonArray((this as? JsonArray)?.filterIsInstance<JsonObject>()?.map(transform).orEmpty())
}
