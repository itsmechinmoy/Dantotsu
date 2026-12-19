package ani.dantotsu.connections.mangabaka

import ani.dantotsu.client
import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.connections.ServiceWrites
import ani.dantotsu.connections.mapping.IdMapper
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.connections.anilist.api.FuzzyDate
import ani.dantotsu.connections.anilist.api.MediaExternalLink
import ani.dantotsu.media.Author
import ani.dantotsu.media.Media
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.tryWithSuspend
import ani.dantotsu.util.Logger
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.URLEncoder
import kotlin.math.roundToInt

class MangaBakaQueries {

    internal fun getAuthHeaders(): Map<String, String> {
        val tok = MangaBaka.token ?: return emptyMap()
        return mapOf(
            "Authorization" to "Bearer $tok",
            "Accept" to "application/json"
        )
    }

    internal suspend fun getWithRefresh(
        url: String,
        fallbackPublic: Boolean = false
    ): com.lagradost.nicehttp.NiceResponse {
        var res = retryLimited { client.get(url, headers = getAuthHeaders()) }
        if (res.code == 401) {
            if (MangaBaka.refreshToken() != null) {
                res = retryLimited { client.get(url, headers = getAuthHeaders()) }
            }
            if (res.code == 401 && fallbackPublic) {
                res = publicGet(url)
            }
        }
        return res
    }

    /**
     * A request without the user's token. MangaBaka's CDN caches only signed-out requests, and a
     * cached answer doesn't count against the rate limit, so public catalog reads go this way.
     */
    internal suspend fun publicGet(url: String): com.lagradost.nicehttp.NiceResponse =
        retryLimited { client.get(url) }

    /**
     * Runs [request] again when MangaBaka answers 429, after the `Retry-After` it gives (capped).
     * Searches allow 30 a minute with a burst of 5, so a home page that loads several rows at once
     * runs into it; without the retry those rows came back empty.
     */
    private suspend fun retryLimited(
        request: suspend () -> com.lagradost.nicehttp.NiceResponse
    ): com.lagradost.nicehttp.NiceResponse {
        var res = request()
        var attempts = 0
        while (res.code == 429 && attempts < 3) {
            attempts++
            val wait = res.headers["Retry-After"]?.trim()?.toLongOrNull()?.coerceIn(1, 15) ?: (2L * attempts)
            kotlinx.coroutines.delay(wait * 1000)
            res = request()
        }
        return res
    }

    suspend fun getUserData(): Boolean {
        return tryWithSuspend(false) {
            if (MangaBaka.token.isNullOrBlank()) return@tryWithSuspend false

            val rawRes = getWithRefresh("${MangaBaka.apiHost}/my/profile")
            val res = if (rawRes.code in 200..299) rawRes.parsed<MangaBakaProfileResponse>() else null

            val profile = res?.data ?: return@tryWithSuspend false
            val name = profile.nickname ?: profile.preferredUsername ?: profile.id ?: "User"
            val id = profile.id ?: ""
            var avatar = profile.picture

            if (avatar.isNullOrBlank()) {
                val userinfoRes = runCatching {
                    getWithRefresh("${MangaBaka.oauthHost}/userinfo")
                        .takeIf { it.code in 200..299 }
                        ?.parsed<MangaBakaUserInfo>()
                }.getOrNull()
                avatar = userinfoRes?.picture
            }

            MangaBaka.username = name
            MangaBaka.userId = id
            MangaBaka.avatar = avatar

            PrefManager.setVal(PrefName.MangaBakaUserName, name)
            PrefManager.setVal(PrefName.MangaBakaUserId, id)
            if (avatar != null) {
                PrefManager.setVal(PrefName.MangaBakaAvatar, avatar)
            }
            true
        } ?: false
    }

    /** The signed-in user's public handle (`preferred_username`), which profile URLs use. */
    suspend fun getMyUsername(): String? = tryWithSuspend {
        val res = getWithRefresh("${MangaBaka.apiHost}/my/profile")
        if (res.code !in 200..299) return@tryWithSuspend null
        (parseJsonObject(res.text)?.get("data") as? JsonObject)
            ?.get("preferred_username")?.jsonPrimitive?.contentOrNull()
    }

    /** `/v2/users/{username}/profile`: the user, their profile and its blocks, as sent. */
    suspend fun getPublicProfile(username: String): JsonObject? = tryWithSuspend {
        val host = MangaBaka.apiHost.removeSuffix("/v1")
        val res = client.get("$host/v2/users/${URLEncoder.encode(username, "UTF-8")}/profile")
        if (res.code !in 200..299) return@tryWithSuspend null
        parseJsonObject(res.text)?.get("data") as? JsonObject
    }

    /** A series object from a profile block as a [Media], with the user's entry when [entry] is given. */
    suspend fun mapProfileSeries(series: JsonObject, entry: JsonObject? = null): Media? {
        val id = series["id"]?.jsonPrimitive?.longOrNull ?: return null
        return mapSeriesObject(id, series).also { if (entry != null) applyLibraryEntry(it, entry) }
    }

    /** The MangaBaka series id for [media], looked up by AniList / MAL id when it came from elsewhere. */
    suspend fun findMangaBakaId(media: Media): Long? {
        if (media.origin == MediaServiceType.MANGABAKA.id) return resolveMerged(-media.id.toLong())
        val alId = media.anilistId
        val cacheKey = when {
            alId != null -> "mb_id_$alId"
            media.idMAL != null -> "mb_id_mal_${media.idMAL}"
            else -> return null
        }
        val cached = PrefManager.getCustomVal<Long?>(cacheKey, null)
        if (cached != null && cached > 0) return cached

        return tryWithSuspend {
            var seriesId: Long? = null
            if (alId != null) {
                val res = runCatching {
                    client.get("${MangaBaka.apiHost}/source/anilist/$alId")
                        .parsed<MangaBakaSourceResponse>()
                }.getOrNull()
                seriesId = res?.data?.series?.firstOrNull()?.id
            }

            if (seriesId == null && media.idMAL != null && media.idMAL!! > 0) {
                val res = runCatching {
                    client.get("${MangaBaka.apiHost}/source/my-anime-list/${media.idMAL}")
                        .parsed<MangaBakaSourceResponse>()
                }.getOrNull()
                seriesId = res?.data?.series?.firstOrNull()?.id
            }

            if (seriesId != null && seriesId > 0) {
                PrefManager.setCustomVal(cacheKey, seriesId)
            }
            seriesId?.let { resolveMerged(it) }
        }
    }

    /** MangaBaka's genre values; other names are left out, since the search rejects them. */
    private val searchGenres = setOf(
        "action", "adult", "adventure", "avant_garde", "award_winning", "boys_love", "comedy", "doujinshi", "drama",
        "ecchi", "erotica", "fantasy", "gender_bender", "girls_love", "gourmet", "harem", "hentai", "historical", "horror",
        "josei", "lolicon", "mahou_shoujo", "martial_arts", "mature", "mecha", "music", "mystery", "psychological",
        "romance", "school_life", "sci-fi", "seinen", "shotacon", "shoujo", "shoujo_ai", "shounen", "shounen_ai",
        "slice_of_life", "smut", "sports", "supernatural", "suspense", "thriller", "tragedy", "yaoi", "yuri",
    )

    /**
     * The search screen's genres, tags, status and year as MangaBaka parameters. AniList genre
     * names map to MangaBaka's ("Slice of Life" to slice_of_life, "Mahou Shoujo" to mahou_shoujo);
     * a tag that is also a genre goes as the genre, other tags go by name. MangaBaka excludes tags
     * by id only, so excluded tags are looked up by name first; one it does not have is left out.
     */
    private suspend fun filterParams(r: AniMangaSearchResults): List<String> {
        fun genre(name: String) = name.trim().lowercase().replace(' ', '_').replace("sci_fi", "sci-fi").takeIf { it in searchGenres }
        fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
        val out = mutableListOf<String>()
        val tagsAsGenres = r.tags.orEmpty().mapNotNull { genre(it) }
        (r.genres.orEmpty().mapNotNull { genre(it) } + tagsAsGenres).distinct().forEach { out += "genre=${enc(it)}" }
        r.excludedGenres.orEmpty().mapNotNull { genre(it) }.distinct().forEach { out += "genre_not=${enc(it)}" }
        r.tags.orEmpty().filter { genre(it) == null }.distinct().take(100).forEach { out += "tag=${enc(it)}" }
        r.excludedTags.orEmpty().filter { genre(it) == null }.distinct().take(100)
            .mapNotNull { tagId(it) }.distinct().forEach { out += "tag_not=$it" }
        when (r.status) {
            "RELEASING" -> "releasing"
            "FINISHED" -> "completed"
            "CANCELLED" -> "cancelled"
            "HIATUS" -> "hiatus"
            "NOT_YET_RELEASED" -> "upcoming"
            else -> null
        }?.let { out += "status=$it" }
        (r.seasonYear ?: r.startYear)?.let {
            out += "published_start_date_lower=$it"
            out += "published_start_date_upper=$it"
        }
        return out
    }

    private val tagIds = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** A tag's id by its exact name (`/v1/tags?q=`), following merges; null when MangaBaka has none. */
    private suspend fun tagId(name: String): Long? {
        val key = name.trim().lowercase()
        tagIds[key]?.let { return it.takeIf { id -> id > 0 } }
        val id = tryWithSuspend {
            val res = client.get("${MangaBaka.apiHost}/tags?q=${URLEncoder.encode(name.trim(), "UTF-8")}&limit=10")
            if (res.code !in 200..299) return@tryWithSuspend null
            val arr = (Json.parseToJsonElement(res.text) as? JsonObject)?.get("data") as? JsonArray ?: return@tryWithSuspend -1L
            val tag = arr.firstOrNull {
                ((it as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull().equals(key, ignoreCase = true)
            } as? JsonObject ?: return@tryWithSuspend -1L
            (tag["merged_with"] as? JsonPrimitive)?.longOrNull ?: (tag["id"] as? JsonPrimitive)?.longOrNull ?: -1L
        } ?: return null // A failed lookup is tried again next time.
        tagIds[key] = id
        return id.takeIf { it > 0 }
    }

    suspend fun searchSeries(
        query: String? = null,
        page: Int = 1,
        limit: Int = 24,
        sortBy: String = "popularity_asc",
        type: String? = null,
        status: String? = null,
        includeAdult: Boolean = PrefManager.getVal(PrefName.AdultOnly),
        filter: AniMangaSearchResults? = null,
    ): AniMangaSearchResults {
        val list = arrayListOf<Media>()
        var hasNext = false
        tryWithSuspend {
            val params = mutableListOf(
                "limit=$limit",
                "page=$page",
                "sort_by=${URLEncoder.encode(sortBy, "UTF-8")}"
            )
            if (filter != null) params.addAll(filterParams(filter))
            if (!query.isNullOrBlank()) {
                params.add("q=${URLEncoder.encode(query, "UTF-8")}")
            }
            if (!type.isNullOrBlank()) {
                type.split(',').forEach { t ->
                    val clean = t.trim()
                    if (clean.isNotEmpty()) params.add("type=${URLEncoder.encode(clean, "UTF-8")}")
                }
            }
            if (!status.isNullOrBlank()) {
                params.add("status=${URLEncoder.encode(status, "UTF-8")}")
            }
            if (!includeAdult) {
                params.add("not_content_rating=erotica")
                params.add("not_content_rating=pornographic")
            }

            val url = "${MangaBaka.apiHost}/series/search?${params.joinToString("&")}"
            // The catalog search needs no login; signed out, the CDN can answer it.
            val res = publicGet(url)
            if (res.code !in 200..299) return@tryWithSuspend
            val root = runCatching { Json.parseToJsonElement(res.text) as? JsonObject }.getOrNull()
                ?: return@tryWithSuspend
            val arr = root["data"] as? JsonArray ?: root["results"] as? JsonArray ?: return@tryWithSuspend
            val seen = mutableSetOf<Long>()
            for (elem in arr) {
                val obj = elem as? JsonObject ?: continue
                val mbId = obj["id"]?.jsonPrimitive?.longOrNull ?: continue
                if (!seen.add(mbId)) continue
                val media = mapSeriesObject(mbId, obj)
                if (!includeAdult && media.isAdult) continue
                list.add(media)
            }
            val nextUrl = (root["pagination"] as? JsonObject)?.get("next")?.jsonPrimitive?.contentOrNull()
            hasNext = !nextUrl.isNullOrBlank() || list.size >= limit
        }
        return AniMangaSearchResults(
            type = "MANGA",
            isAdult = includeAdult,
            search = query,
            page = page,
            perPage = limit,
            results = list,
            hasNextPage = hasNext
        )
    }

    suspend fun getTrending(): ArrayList<Media> =
        ArrayList(searchSeries(limit = 12, sortBy = "popularity_asc", status = "releasing", type = "manga,manhwa,manhua").results)

    suspend fun getTrendingNovels(): ArrayList<Media> =
        ArrayList(searchSeries(limit = 12, sortBy = "popularity_asc", status = "releasing", type = "novel").results)

    suspend fun getPopularManga(): ArrayList<Media> =
        ArrayList(searchSeries(limit = 15, sortBy = "popularity_asc", type = "manga").results)

    suspend fun getPopularManhwa(): ArrayList<Media> =
        ArrayList(searchSeries(limit = 15, sortBy = "popularity_asc", type = "manhwa").results)

    suspend fun getPopularNovels(): ArrayList<Media> =
        ArrayList(searchSeries(limit = 15, sortBy = "popularity_asc", type = "novel").results)

    suspend fun getTopRated(type: String = "manga,manhwa,manhua"): ArrayList<Media> =
        ArrayList(searchSeries(limit = 15, sortBy = "score_desc", type = type).results)

    suspend fun getLatestReleases(type: String = "manga,manhwa,manhua"): ArrayList<Media> =
        ArrayList(searchSeries(limit = 15, sortBy = "latest", type = type).results)


    /**
     * The user's library by reading state. With [withLists] each of the user's library lists is
     * added as a group of its own (the list screen shows them as tabs, like AniList custom lists);
     * leave it off where the groups are counted, so no title counts twice.
     * Uses `/v2/my/library`, whose items carry the lists each entry is on.
     */
    suspend fun getUserLibrary(withLists: Boolean = false): MutableMap<String, ArrayList<Media>> {
        val result = mutableMapOf<String, ArrayList<Media>>()
        if (MangaBaka.token == null) return result
        val v2 = MangaBaka.apiHost.removeSuffix("/v1") + "/v2"
        val listNames = if (withLists) MangaBaka.lists.all().associate { it.id to it.name } else emptyMap()
        val byList = linkedMapOf<String, ArrayList<Media>>()
        var complete = false
        val membership = HashMap<Long, Set<Long>>()
        tryWithSuspend {
            var nextUrl: String? = "$v2/my/library?page=1&limit=100&sort_by=updated_at_desc"
            var safety = 0
            while (nextUrl != null && safety < 100) {
                safety++
                val res = getWithRefresh(nextUrl)
                if (res.code !in 200..299) break
                val root = runCatching { Json.parseToJsonElement(res.text) as? JsonObject }.getOrNull() ?: break
                val arr = root["data"] as? JsonArray ?: break
                for (elem in arr) {
                    val item = elem as? JsonObject ?: continue
                    val entry = item["entry"] as? JsonObject ?: continue
                    val seriesObj = item["series"] as? JsonObject ?: continue
                    val mbId = seriesObj["id"]?.jsonPrimitive?.longOrNull
                        ?: entry["series_id"]?.jsonPrimitive?.longOrNull
                        ?: continue
                    val onLists = item["lists"] as? JsonArray
                    membership[mbId] = MangaBaka.lists.idsIn(onLists)
                    val rawState = entry["state"]?.jsonPrimitive?.contentOrNull()
                    val label = when (rawState) {
                        "reading" -> "Reading"
                        "completed" -> "Completed"
                        "plan_to_read" -> "Planned"
                        "considering" -> "Considering"
                        "paused" -> "Paused"
                        "dropped" -> "Dropped"
                        "rereading" -> "Repeating"
                        else -> "Reading"
                    }
                    val media = mapSeriesObject(mbId, seriesObj).apply {
                        applyLibraryEntry(this, entry)
                        cameFromContinue = userStatus == "CURRENT"
                    }
                    result.getOrPut(label) { arrayListOf() }.add(media)
                    onLists?.forEach { l ->
                        val id = ((l as? JsonObject)?.get("id") as? JsonPrimitive)?.longOrNull ?: return@forEach
                        listNames[id]?.let { name -> byList.getOrPut(name) { arrayListOf() }.add(media) }
                    }
                }
                val next = (root["pagination"] as? JsonObject)?.get("next")?.jsonPrimitive?.contentOrNull()
                // The API calls `next` a URL; a relative one is resolved against the API host.
                nextUrl = next?.takeIf { it.isNotBlank() }?.let { runCatching { java.net.URI(v2).resolve(it).toString() }.getOrNull() }
                if (nextUrl == null) complete = true
            }
        }
        // Membership counts as known only when every page loaded.
        if (complete) MangaBaka.lists.replaceMembership(membership)
        // A list named like a reading state gets a suffix rather than merging into it.
        byList.forEach { (name, items) -> result[if (name in result) "$name (list)" else name] = items }
        return result
    }

    suspend fun getRecommendations(limit: Int = 13): ArrayList<Media> {
        if (MangaBaka.token == null) return arrayListOf()
        return tryWithSuspend<ArrayList<Media>>(false) {
            val allowAdult = PrefManager.getVal<Boolean>(PrefName.AdultOnly)
            val url = buildRecommendationsUrl(limit, allowAdult)
            val res = getWithRefresh(url)
            if (res.code !in 200..299) return@tryWithSuspend arrayListOf()

            val root = runCatching { Json.parseToJsonElement(res.text) as? JsonObject }.getOrNull()
                ?: return@tryWithSuspend arrayListOf()
            val arr = root["data"] as? JsonArray ?: root["results"] as? JsonArray ?: return@tryWithSuspend arrayListOf()

            val seen = mutableSetOf<Long>()
            val list = arrayListOf<Media>()
            for (elem in arr) {
                val obj = elem as? JsonObject ?: continue
                val mbId = obj["id"]?.jsonPrimitive?.longOrNull ?: continue
                if (!seen.add(mbId)) continue
                val media = mapSeriesObject(mbId, obj)
                if (!allowAdult && media.isAdult) continue
                list.add(media)
            }
            list
        } ?: arrayListOf()
    }

    private fun buildRecommendationsUrl(limit: Int, allowAdult: Boolean): String {
        val base = "${MangaBaka.apiHost}/my/series/recommendations?limit=$limit&page=1&sort_by=relevance_desc"
        return if (allowAdult) {
            base
        } else {
            "$base&content_rating=safe&content_rating=suggestive"
        }
    }

    private suspend fun mapSeriesObject(mbId: Long, obj: JsonObject): Media {
        val titles = obj["titles"] as? JsonArray
        val primaryTitle = extractPrimaryTitle(titles)
            ?: obj["romanized_title"]?.jsonPrimitive?.contentOrNull()
            ?: obj["title"]?.jsonPrimitive?.contentOrNull()
            ?: "MangaBaka #$mbId"
        val englishTitle = extractEnglishTitle(titles)
            ?: obj["title"]?.jsonPrimitive?.contentOrNull()
            ?: primaryTitle
        // `rating` is the 0..100 average across sources.
        val normalizedScore = obj["rating"]?.jsonPrimitive?.doubleOrNull?.roundToInt()
        val contentRating = obj["content_rating"]?.jsonPrimitive?.contentOrNull()?.lowercase()
        val isAdult = contentRating in ADULT_RATINGS
        val coverUrl = resolveRecommendationCover(obj["cover_image"] ?: obj["cover"])
        val mediaType = (obj["type"] ?: obj["media_type"])?.jsonPrimitive?.contentOrNull()?.uppercase() ?: "MANGA"
        val statusStr = when (obj["status"]?.jsonPrimitive?.contentOrNull()?.lowercase()) {
            "releasing" -> "RELEASING"
            "completed" -> "FINISHED"
            "upcoming" -> "NOT_YET_RELEASED"
            "cancelled" -> "CANCELLED"
            "hiatus" -> "HIATUS"
            else -> null
        }

        val sourceObj = obj["source"] as? JsonObject
        val sourceAlId = (sourceObj?.get("anilist") as? JsonObject)?.get("id")?.jsonPrimitive?.intOrNull
        val sourceMalId = (sourceObj?.get("my_anime_list") as? JsonObject)?.get("id")?.jsonPrimitive?.intOrNull
        val resolvedAlId = sourceAlId ?: runCatching {
            IdMapper.getAnilistIdFromMangaBaka(mbId.toInt())
        }.getOrNull()

        val canonicalUrl = obj["canonical_url"]?.jsonPrimitive?.contentOrNull()
            ?: "https://mangabaka.org/$mbId"

        // tags_v2 carries genres (is_genre) and weighted tags; the old `genres` list is the fallback.
        val tagsV2 = (obj["tags_v2"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        val genresList = tagsV2.filter { it["is_genre"]?.jsonPrimitive?.booleanOrNull == true }
            .mapNotNull { it["name"]?.jsonPrimitive?.contentOrNull() }
            .ifEmpty {
                (obj["genres"] as? JsonArray).orEmpty().mapNotNull { g ->
                    (g as? JsonPrimitive)?.contentOrNull()?.replace('_', ' ')?.replaceFirstChar(Char::titlecase)
                }
            }
            .distinct().let { ArrayList(it) }
        val weightOrder = listOf("core", "defining", "recurrent", "incidental", "unweighted")
        val tagObjs = tagsV2.filter { it["is_genre"]?.jsonPrimitive?.booleanOrNull != true }
            .sortedBy { weightOrder.indexOf(it["weight"]?.jsonPrimitive?.contentOrNull()).let { w -> if (w < 0) weightOrder.size else w } }
        val tagNames = ArrayList(tagObjs.mapNotNull { it["name"]?.jsonPrimitive?.contentOrNull() })
        val tagSpoilers = ArrayList(tagObjs.filter { it["name"]?.jsonPrimitive?.contentOrNull() != null }
            .map { it["is_spoiler"]?.jsonPrimitive?.booleanOrNull == true })

        val authorList = (obj["authors"] as? JsonArray)
            ?.mapIndexedNotNull { idx, a ->
                val name = (a as? JsonPrimitive)?.contentOrNull() ?: return@mapIndexedNotNull null
                Author(id = idx, name = name, image = null, role = "Author")
            }
            ?.let { ArrayList(it) } ?: arrayListOf()

        // Authors and artists as staff; MangaBaka sends plain names.
        val staff = arrayListOf<Author>()
        for ((key, role) in listOf("authors" to "Story", "artists" to "Art")) {
            (obj[key] as? JsonArray)?.forEach { a ->
                val name = (a as? JsonPrimitive)?.contentOrNull() ?: return@forEach
                val existing = staff.firstOrNull { it.name == name }
                if (existing != null) existing.role = "Story & Art"
                else staff.add(Author(id = staff.size, name = name, image = null, role = role))
            }
        }

        // Every other title, in any language, as synonyms.
        val synonyms = (titles ?: JsonArray(emptyList())).mapNotNull {
            (it as? JsonObject)?.get("title")?.jsonPrimitive?.contentOrNull()
        }.plus(listOfNotNull(obj["native_title"]?.jsonPrimitive?.contentOrNull()))
            .filter { it != primaryTitle && it != englishTitle }
            .distinct()

        val published = obj["published"] as? JsonObject
        val startDate = parseDate(published?.get("start_date")?.jsonPrimitive?.contentOrNull()).takeUnless { it.isEmpty() }
        val endDate = parseDate(published?.get("end_date")?.jsonPrimitive?.contentOrNull()).takeUnless { it.isEmpty() }
        val totalVolumes = obj["final_volume"]?.jsonPrimitive?.contentOrNull()?.toDoubleOrNull()?.toInt()

        val totalChapters = obj["total_chapters"]?.jsonPrimitive?.let {
            it.intOrNull ?: it.doubleOrNull?.toInt() ?: it.contentOrNull()?.toDoubleOrNull()?.toInt()
        } ?: resolvedAlId?.let { IdMapper.getCachedChapters(it) }
            ?: IdMapper.getCachedChaptersByMangaBaka(mbId.toInt())

        return Media(
            id = mediaIdFor(mbId),
            idMAL = sourceMalId,
            idAnilist = resolvedAlId,
            origin = MediaServiceType.MANGABAKA.id,
            name = englishTitle,
            nameRomaji = primaryTitle,
            userPreferredName = englishTitle,
            cover = coverUrl,
            isAdult = isAdult,
            status = statusStr,
            meanScore = normalizedScore?.takeIf { it > 0 },
            description = obj["description"]?.jsonPrimitive?.contentOrNull(),
            genres = genresList,
            tags = tagNames,
            tagsIsSpoiler = tagSpoilers,
            format = mediaType,
            shareLink = canonicalUrl,
            synonyms = ArrayList(synonyms),
            startDate = startDate,
            endDate = endDate,
            staff = staff.takeIf { it.isNotEmpty() },
            externalLinks = externalLinks(obj, canonicalUrl).takeIf { it.isNotEmpty() },
            manga = Manga(totalChapters = totalChapters, totalVolumes = totalVolumes, author = authorList.firstOrNull()),
        ).apply { rankings = popularityRanks(obj, mediaType) }
    }

    /**
     * MangaBaka's popularity ranks (1 = most popular) as the details page's ranking chips:
     * across all series, and among series of the same type.
     */
    private fun popularityRanks(obj: JsonObject, type: String?): List<ani.dantotsu.connections.anilist.api.MediaRank>? {
        val pop = obj["popularity"] as? JsonObject ?: return null
        fun rank(scope: String) = ((pop[scope] as? JsonObject)?.get("current") as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 }
        val typeName = type?.lowercase()?.takeIf { it.isNotBlank() }
        return listOfNotNull(
            rank("global")?.let { ani.dantotsu.connections.anilist.api.MediaRank(rank = it, type = "POPULAR", allTime = true, context = "most popular") },
            rank("type")?.takeIf { typeName != null }?.let {
                ani.dantotsu.connections.anilist.api.MediaRank(rank = it, type = "POPULAR", allTime = true, context = "most popular $typeName")
            },
        ).takeIf { it.isNotEmpty() }
    }

    private fun extractPrimaryTitle(titles: JsonArray?): String? {
        if (titles == null) return null
        val primary = titles.firstNotNullOfOrNull { item ->
            val t = item as? JsonObject ?: return@firstNotNullOfOrNull null
            if (t["is_primary"]?.jsonPrimitive?.booleanOrNull == true) {
                t["title"]?.jsonPrimitive?.contentOrNull()
            } else {
                null
            }
        }
        return primary ?: titles.firstNotNullOfOrNull { item ->
            (item as? JsonObject)?.get("title")?.jsonPrimitive?.contentOrNull()
        }
    }

    private fun extractEnglishTitle(titles: JsonArray?): String? {
        if (titles == null) return null
        return titles.firstNotNullOfOrNull { item ->
            val t = item as? JsonObject ?: return@firstNotNullOfOrNull null
            if (t["language"]?.jsonPrimitive?.contentOrNull() == "en") {
                t["title"]?.jsonPrimitive?.contentOrNull()
            } else {
                null
            }
        }
    }

    internal fun resolveRecommendationCover(value: JsonElement?): String? {
        if (value == null) return null
        if (value is JsonPrimitive && value.isString) {
            return value.content.takeIf { it.isNotBlank() }
        }
        val cover = value as? JsonObject ?: return null
        val raw = cover["raw"] as? JsonObject
        val rawUrl = raw?.get("url")?.jsonPrimitive?.contentOrNull()
        val rawSize = raw?.get("size")?.jsonPrimitive?.longOrNull
        if (!rawUrl.isNullOrBlank() && rawSize != null && rawSize in 1 until 400_000L) {
            return rawUrl
        }
        for (sizeKey in listOf("x350", "x250")) {
            val variant = cover[sizeKey]
            val candidate = if (variant is JsonObject) {
                variant["x2"]?.jsonPrimitive?.contentOrNull()
                    ?: variant["x1"]?.jsonPrimitive?.contentOrNull()
            } else {
                variant?.jsonPrimitive?.contentOrNull()
            }
            if (!candidate.isNullOrBlank()) return candidate
        }
        return rawUrl?.takeIf { it.isNotBlank() }
    }

    private fun JsonPrimitive.contentOrNull(): String? =
        if (isString) content else null

    suspend fun updateProgress(media: Media, progress: Int): Boolean {
        if (MangaBaka.token == null) return false
        val seriesId = findMangaBakaId(media) ?: return false

        return tryWithSuspend(false) {
            // Like AniList: progress moves an entry to reading, except a reread or a finished one.
            val state = when (media.userStatus) {
                "COMPLETED" -> "completed"
                "REPEATING" -> "rereading"
                else -> "reading"
            }
            val body = mapOf(
                "state" to state,
                "progress_chapter" to progress
            )
            writeLibraryEntry(seriesId, body)
        } ?: false
    }

    suspend fun editList(
        media: Media,
        status: String?,
        progress: Int?,
        score: Int?,
        extras: ServiceWrites.ListExtras? = null,
    ): Boolean {
        if (MangaBaka.token == null) return false
        val seriesId = findMangaBakaId(media) ?: return false

        return tryWithSuspend(false) {
            val mbState = when (status) {
                "COMPLETED" -> "completed"
                "DROPPED" -> "dropped"
                "PAUSED" -> "paused"
                "CONSIDERING" -> "considering"
                // A save from another service's editor keeps "considering", which only MangaBaka has.
                "PLANNING" -> if (media.listState == "considering") "considering" else "plan_to_read"
                "REPEATING" -> "rereading"
                else -> "reading"
            }
            val body = mutableMapOf<String, Any?>("state" to mbState)
            if (progress != null && progress >= 0) {
                body["progress_chapter"] = progress
            }
            // The app scores out of 100, which is MangaBaka's own scale; 0 clears the score.
            if (score != null) body["rating"] = score.takeIf { it > 0 }?.coerceAtMost(100)
            if (extras != null) {
                // An editor field left empty was cleared there, so it goes out as null.
                body["progress_volume"] = extras.volumes?.takeIf { it >= 0 }
                body["number_of_rereads"] = extras.rereads?.takeIf { it >= 0 }?.coerceAtMost(1000)
                body["note"] = extras.notes?.takeIf { it.isNotBlank() }
                extras.isPrivate?.let { body["is_private"] = it }
                if (extras.start != null) body["start_date"] = formatDate(extras.start)
                if (extras.end != null) body["finish_date"] = formatDate(extras.end)
                extras.priority?.let { body["priority"] = it.coerceIn(10, 30) }
                extras.lists?.let { body["lists"] = it }
            }
            writeLibraryEntry(seriesId, body).also { ok ->
                if (ok) extras?.lists?.let { MangaBaka.lists.remember(seriesId, it) }
            }
        } ?: false
    }

    /**
     * Writes a library entry. The body goes out as a JSON string so a null value stays in it
     * (a cleared date) instead of being dropped.
     */
    private suspend fun writeLibraryEntry(seriesId: Long, fields: Map<String, Any?>): Boolean {
        val body = ServiceWrites.jsonBody(fields)
        var headers = getAuthHeaders() + ("Content-Type" to "application/json")
        if (headers.size <= 1) return false

        val path = "${MangaBaka.apiHost}/my/library/$seriesId"
        return try {
            // PATCH is the write MangaBaka promises leaves unsent fields alone; a missing entry
            // (404) is created with POST. Other errors are not retried as a create.
            var res = client.patch(path, headers = headers, json = body)
            if (res.code == 401 && MangaBaka.refreshToken() != null) {
                headers = getAuthHeaders() + ("Content-Type" to "application/json")
                res = client.patch(path, headers = headers, json = body)
            }
            if (res.code == 404) res = client.post(path, headers = headers, json = body)
            if (res.code !in 200..299) Logger.log("MangaBaka write failed: ${res.code}")
            res.code in 200..299
        } catch (e: Exception) {
            Logger.log("MangaBaka write error: ${e.message}")
            false
        }
    }

    suspend fun deleteList(media: Media): Boolean {
        if (MangaBaka.token == null) return false
        val seriesId = findMangaBakaId(media) ?: return false
        return tryWithSuspend(false) {
            var headers = getAuthHeaders()
            val path = "${MangaBaka.apiHost}/my/library/$seriesId"
            var res = client.delete(path, headers = headers)
            if (res.code == 401 && MangaBaka.refreshToken() != null) {
                headers = getAuthHeaders()
                res = client.delete(path, headers = headers)
            }
            res.code in 200..299
        } ?: false
    }

    private fun parseJsonObject(raw: String): JsonObject? =
        runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()

    suspend fun mediaDetails(media: Media): Media {
        val mbId = findMangaBakaId(media) ?: return media

        val allowAdult = PrefManager.getVal<Boolean>(PrefName.AdultOnly)
        val target = fetchSeriesDetailFields(mbId, media)
        applySeriesLibraryOverlay(mbId, target)
        fetchRelatedSeries(mbId, target, allowAdult)
        // "Readers also like" (from shared libraries) first, then similar series not already listed.
        val alsoLike = fetchReadersAlsoLike(mbId, allowAdult).orEmpty()
        val similar = fetchSimilarSeries(mbId, allowAdult).orEmpty()
        val recs = (alsoLike + similar).distinctBy { it.id }
        if (recs.isNotEmpty()) target.recommendations = ArrayList(recs)
        return target
    }

    private suspend fun fetchSeriesDetailFields(mbId: Long, media: Media): Media {
        var target = media
        tryWithSuspend {
            val res = getWithRefresh("${MangaBaka.apiHost}/series/$mbId", fallbackPublic = true)
            val data = if (res.code in 200..299) parseJsonObject(res.text)?.get("data") as? JsonObject else null
            if (data != null) {
                val mapped = mapSeriesObject(mbId, data)
                target = target.copy(
                    name = mapped.name ?: target.name,
                    nameRomaji = mapped.nameRomaji.ifBlank { target.nameRomaji },
                    userPreferredName = mapped.userPreferredName,
                    idAnilist = mapped.idAnilist ?: target.idAnilist,
                    idMAL = mapped.idMAL ?: target.idMAL,
                )
                if (mapped.tags.isNotEmpty()) {
                    target.tags = mapped.tags
                    target.tagsIsSpoiler = mapped.tagsIsSpoiler
                }
                if (mapped.synonyms.isNotEmpty()) target.synonyms = mapped.synonyms
                target.startDate = mapped.startDate ?: target.startDate
                target.endDate = mapped.endDate ?: target.endDate
                target.staff = mapped.staff ?: target.staff
                target.externalLinks = mapped.externalLinks ?: target.externalLinks
                target.rankings = mapped.rankings ?: target.rankings
                target.manga?.totalVolumes = mapped.manga?.totalVolumes ?: target.manga?.totalVolumes
                target.cover = mapped.cover ?: target.cover
                target.status = mapped.status ?: target.status
                target.meanScore = mapped.meanScore ?: target.meanScore
                target.description = mapped.description ?: target.description
                if (mapped.genres.isNotEmpty()) target.genres = mapped.genres
                target.format = mapped.format ?: target.format
                target.shareLink = mapped.shareLink ?: target.shareLink
                target.manga?.totalChapters = mapped.manga?.totalChapters ?: target.manga?.totalChapters
                if (mapped.manga?.author != null) target.manga?.author = mapped.manga.author
            }
        }
        return target
    }

    private suspend fun applySeriesLibraryOverlay(mbId: Long, target: Media) {
        if (MangaBaka.token == null) return
        tryWithSuspend {
            val libRes = getWithRefresh("${MangaBaka.apiHost}/my/library/$mbId")
            val entry = if (libRes.code in 200..299) parseJsonObject(libRes.text)?.get("data") as? JsonObject else null
            if (entry != null) applyLibraryEntry(target, entry)
            else if (libRes.code == 404) {
                target.userStatus = null
                target.userProgress = null
                target.userProgressVolumes = null
                target.userScore = 0
                target.listState = null
                target.listPriority = null
            }
        }
    }

    /** Copies a MangaBaka library entry onto [media], every field the app has a place for. */
    private fun applyLibraryEntry(media: Media, entry: JsonObject) {
        val state = entry["state"]?.jsonPrimitive?.contentOrNull()
        media.listState = state
        media.userStatus = when (state) {
            "completed" -> "COMPLETED"
            "plan_to_read", "considering" -> "PLANNING"
            "paused" -> "PAUSED"
            "dropped" -> "DROPPED"
            "rereading" -> "REPEATING"
            else -> "CURRENT"
        }
        media.userProgress = entry["progress_chapter"]?.jsonPrimitive?.let { it.intOrNull ?: it.doubleOrNull?.roundToInt() }
        media.userProgressVolumes = entry["progress_volume"]?.jsonPrimitive?.let { it.intOrNull ?: it.doubleOrNull?.roundToInt() }
        // MangaBaka ratings are already 0..100, the app's own scale.
        media.userScore = entry["rating"]?.jsonPrimitive?.doubleOrNull?.roundToInt() ?: 0
        media.userRepeat = entry["number_of_rereads"]?.jsonPrimitive?.intOrNull ?: 0
        media.notes = entry["note"]?.jsonPrimitive?.contentOrNull()
        media.isListPrivate = entry["is_private"]?.jsonPrimitive?.booleanOrNull == true
        media.listPriority = entry["priority"]?.jsonPrimitive?.intOrNull
        // When the entry last changed, for the list's "last updated" sort.
        media.userUpdatedAt = entry["updated_at"]?.jsonPrimitive?.contentOrNull()
            ?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }
        media.userStartedAt = parseDate(entry["start_date"]?.jsonPrimitive?.contentOrNull())
        media.userCompletedAt = parseDate(entry["finish_date"]?.jsonPrimitive?.contentOrNull())
    }

    /** Accepts `YYYY-MM-DD` or a date-time; MangaBaka v1 sends `YYYY-MM-DDT00:00:00.000Z`. */
    private fun parseDate(raw: String?): FuzzyDate {
        val parts = raw?.take(10)?.split('-') ?: return FuzzyDate()
        return FuzzyDate(parts.getOrNull(0)?.toIntOrNull(), parts.getOrNull(1)?.toIntOrNull(), parts.getOrNull(2)?.toIntOrNull())
    }

    private fun formatDate(date: FuzzyDate?): String? {
        val y = date?.year ?: return null
        val m = date.month ?: return null
        val d = date.day ?: return null
        return "%04d-%02d-%02d".format(y, m, d)
    }

    /** Relations from `/series/{id}/relationships` (the old `/related` is deprecated), every page. */
    private suspend fun fetchRelatedSeries(mbId: Long, target: Media, allowAdult: Boolean) {
        tryWithSuspend {
            val relations = arrayListOf<Media>()
            var page = 1
            while (page <= 10) {
                val relRes = getWithRefresh(
                    "${MangaBaka.apiHost}/series/$mbId/relationships?page=$page&limit=50", fallbackPublic = true
                )
                if (relRes.code !in 200..299) break
                val root = parseJsonObject(relRes.text) ?: break
                val arr = root["data"] as? JsonArray ?: break
                for (elem in arr) {
                    val rel = elem as? JsonObject ?: continue
                    val obj = rel["series"] as? JsonObject ?: continue
                    val relId = obj["id"]?.jsonPrimitive?.longOrNull ?: continue
                    val relKey = rel["relation_type"]?.jsonPrimitive?.contentOrNull() ?: "other"
                    val relLabel = relKey.split('_').joinToString(" ") { w -> w.replaceFirstChar(Char::titlecase) }
                    val relMedia = mapSeriesObject(relId, obj).apply { relation = relLabel }
                    if (!allowAdult && relMedia.isAdult) continue
                    if (relKey == "prequel" && target.prequel == null) target.prequel = relMedia
                    if (relKey == "sequel" && target.sequel == null) target.sequel = relMedia
                    relations.add(relMedia)
                }
                val next = (root["pagination"] as? JsonObject)?.get("next")?.jsonPrimitive?.contentOrNull()
                if (next.isNullOrBlank()) break
                page++
            }
            if (relations.isNotEmpty()) target.relations = relations
        }
    }

    private suspend fun fetchReadersAlsoLike(mbId: Long, allowAdult: Boolean): List<Media>? = tryWithSuspend {
        val res = getWithRefresh("${MangaBaka.apiHost}/series/$mbId/readers-also-like", fallbackPublic = true)
        if (res.code !in 200..299) return@tryWithSuspend null
        val root = runCatching { Json.parseToJsonElement(res.text) }.getOrNull() ?: return@tryWithSuspend null
        // The endpoint answers with a bare array; accept a {data: [...]} wrapper too.
        val arr = root as? JsonArray ?: (root as? JsonObject)?.get("data") as? JsonArray ?: return@tryWithSuspend null
        arr.mapNotNull { elem ->
            val seriesObj = (elem as? JsonObject)?.get("series") as? JsonObject ?: return@mapNotNull null
            val id = seriesObj["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
            mapSeriesObject(id, seriesObj).takeIf { allowAdult || !it.isAdult }
        }
    }

    /** MangaBaka's store and reading links, then the tracker pages it knows the ids of. */
    private fun externalLinks(obj: JsonObject, canonicalUrl: String): ArrayList<MediaExternalLink> {
        val out = arrayListOf(link("MangaBaka", canonicalUrl))
        (obj["links_v2"] as? JsonArray)?.forEach { elem ->
            val l = elem as? JsonObject ?: return@forEach
            val url = l["url"]?.jsonPrimitive?.contentOrNull()?.takeIf { it.startsWith("http") } ?: return@forEach
            val name = l["name_display"]?.jsonPrimitive?.contentOrNull()
                ?: l["name"]?.jsonPrimitive?.contentOrNull() ?: return@forEach
            val lang = l["language"]?.jsonPrimitive?.contentOrNull()
            out.add(link(if (lang.isNullOrBlank()) name else "$name (${lang.uppercase()})", url))
        }
        val source = obj["source"] as? JsonObject
        val trackers = listOf(
            Triple("anilist", "AniList") { id: String -> "https://anilist.co/manga/$id" },
            Triple("my_anime_list", "MyAnimeList") { id: String -> "https://myanimelist.net/manga/$id" },
            Triple("manga_updates", "MangaUpdates") { id: String -> "https://www.mangaupdates.com/series/$id" },
            Triple("kitsu", "Kitsu") { id: String -> "https://kitsu.app/manga/$id" },
            Triple("anime_planet", "Anime-Planet") { id: String -> "https://www.anime-planet.com/manga/$id" },
        )
        for ((key, site, url) in trackers) {
            val id = ((source?.get(key) as? JsonObject)?.get("id") as? JsonPrimitive)?.contentOrNull()
                ?.takeIf { it.isNotBlank() && it != "null" } ?: continue
            out.add(link(site, url(id)))
        }
        return ArrayList(out.distinctBy { it.url })
    }

    private fun link(site: String, url: String) = MediaExternalLink(
        id = null, url = url, site = site, siteId = null, type = null,
        language = null, color = null, icon = null, notes = null,
    )

    private suspend fun fetchSimilarSeries(mbId: Long, allowAdult: Boolean): ArrayList<Media>? {
        var result: ArrayList<Media>? = null
        tryWithSuspend {
            val simRes = getWithRefresh("${MangaBaka.apiHost}/series/$mbId/similar", fallbackPublic = true)
            val arr = if (simRes.code in 200..299) parseJsonObject(simRes.text)?.get("data") as? JsonArray else null
            if (arr != null) {
                val recs = arrayListOf<Media>()
                for (elem in arr) {
                    val seriesObj = (elem as? JsonObject)?.get("series") as? JsonObject ?: continue
                    val simId = seriesObj["id"]?.jsonPrimitive?.longOrNull ?: continue
                    val simMedia = mapSeriesObject(simId, seriesObj)
                    if (!allowAdult && simMedia.isAdult) continue
                    recs.add(simMedia)
                }
                if (recs.isNotEmpty()) result = recs
            }
        }
        return result
    }

    /**
     * Follows a merged series to the one it was merged into. The redirect is remembered, so list
     * writes for an old id go to the live series.
     */
    private suspend fun resolveMerged(seriesId: Long): Long {
        PrefManager.getCustomVal<Long?>("mb_merged_$seriesId", null)?.let { if (it > 0) return it }
        return tryWithSuspend {
            var current = seriesId
            repeat(3) {
                val res = client.get("${MangaBaka.apiHost}/series/$current")
                if (res.code !in 200..299) return@tryWithSuspend current
                val data = parseJsonObject(res.text)?.get("data") as? JsonObject ?: return@tryWithSuspend current
                val state = data["state"]?.jsonPrimitive?.contentOrNull()
                val into = data["merged_with"]?.jsonPrimitive?.longOrNull
                if (state != "merged" || into == null || into <= 0) return@tryWithSuspend current
                current = into
            }
            current
        }?.also { if (it != seriesId) PrefManager.setCustomVal("mb_merged_$seriesId", it) } ?: seriesId
    }

    companion object {
        private val ADULT_RATINGS = setOf("erotica", "pornographic")

        /** MangaBaka titles use the negated series id, so they never reach AniList calls. */
        fun mediaIdFor(seriesId: Long): Int = -seriesId.toInt()
    }
}
