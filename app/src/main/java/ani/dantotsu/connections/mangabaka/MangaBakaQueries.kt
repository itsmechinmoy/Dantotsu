package ani.dantotsu.connections.mangabaka

import ani.dantotsu.client
import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.connections.mapping.IdMapper
import ani.dantotsu.connections.anilist.AniMangaSearchResults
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

    private fun getAuthHeaders(): Map<String, String> {
        val tok = MangaBaka.token ?: return emptyMap()
        return mapOf(
            "Authorization" to "Bearer $tok",
            "Accept" to "application/json"
        )
    }

    private suspend fun getWithRefresh(
        url: String,
        fallbackPublic: Boolean = false
    ): com.lagradost.nicehttp.NiceResponse {
        var res = client.get(url, headers = getAuthHeaders())
        if (res.code == 401) {
            if (MangaBaka.refreshToken() != null) {
                res = client.get(url, headers = getAuthHeaders())
            }
            if (res.code == 401 && fallbackPublic) {
                res = client.get(url)
            }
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

    /** The MangaBaka series id for [media], looked up by AniList / MAL id when it came from elsewhere. */
    suspend fun findMangaBakaId(media: Media): Long? {
        if (media.origin == MediaServiceType.MANGABAKA.id) return -media.id.toLong()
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
            seriesId
        }
    }

    suspend fun searchSeries(
        query: String? = null,
        page: Int = 1,
        limit: Int = 24,
        sortBy: String = "popularity_asc",
        type: String? = null,
        status: String? = null,
        includeAdult: Boolean = PrefManager.getVal(PrefName.AdultOnly)
    ): AniMangaSearchResults {
        val list = arrayListOf<Media>()
        var hasNext = false
        tryWithSuspend {
            val params = mutableListOf(
                "limit=$limit",
                "page=$page",
                "sort_by=${URLEncoder.encode(sortBy, "UTF-8")}"
            )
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
            val res = getWithRefresh(url, fallbackPublic = true)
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

    suspend fun getMostFav(): ArrayList<Media> =
        ArrayList(searchSeries(limit = 15, sortBy = "popularity_asc", type = "manga,manhwa,manhua").results)

    suspend fun getUserLibrary(): MutableMap<String, ArrayList<Media>> {
        val result = mutableMapOf<String, ArrayList<Media>>()
        if (MangaBaka.token == null) return result
        tryWithSuspend {
            var nextUrl: String? = "${MangaBaka.apiHost}/my/library?page=1&limit=100&sort_by=updated_at_desc"
            var safety = 0
            while (nextUrl != null && safety < 10) {
                safety++
                val res = getWithRefresh(nextUrl)
                if (res.code !in 200..299) break
                val root = runCatching { Json.parseToJsonElement(res.text) as? JsonObject }.getOrNull() ?: break
                val arr = root["data"] as? JsonArray ?: break
                for (elem in arr) {
                    val entry = elem as? JsonObject ?: continue
                    val seriesObj = entry["Series"] as? JsonObject ?: entry["series"] as? JsonObject ?: continue
                    val mbId = seriesObj["id"]?.jsonPrimitive?.longOrNull
                        ?: entry["series_id"]?.jsonPrimitive?.longOrNull
                        ?: continue
                    val rawState = entry["state"]?.jsonPrimitive?.contentOrNull()
                    val label = when (rawState) {
                        "reading" -> "Reading"
                        "completed" -> "Completed"
                        "plan_to_read", "considering" -> "Planned"
                        "paused" -> "Paused"
                        "dropped" -> "Dropped"
                        "rereading" -> "Repeating"
                        else -> "Reading"
                    }
                    val media = mapSeriesObject(mbId, seriesObj).apply {
                        userStatus = when (rawState) {
                            "completed" -> "COMPLETED"
                            "plan_to_read", "considering" -> "PLANNING"
                            "paused" -> "PAUSED"
                            "dropped" -> "DROPPED"
                            "rereading" -> "REPEATING"
                            else -> "CURRENT"
                        }
                        userProgress = entry["progress_chapter"]?.jsonPrimitive?.let {
                            it.intOrNull ?: it.doubleOrNull?.roundToInt()
                        }
                        // MangaBaka ratings are already 0..100, the app's own scale.
                        userScore = entry["rating"]?.jsonPrimitive?.doubleOrNull?.roundToInt() ?: 0
                        cameFromContinue = userStatus == "CURRENT"
                    }
                    result.getOrPut(label) { arrayListOf() }.add(media)
                }
                val next = (root["pagination"] as? JsonObject)?.get("next")?.jsonPrimitive?.contentOrNull()
                nextUrl = next?.takeIf { it.startsWith("http") }
            }
        }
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

        val genresList = (obj["genres"] as? JsonArray)
            ?.mapNotNull { g -> (g as? JsonPrimitive)?.contentOrNull()?.replace('_', ' ')?.replaceFirstChar(Char::titlecase) }
            ?.let { ArrayList(it) } ?: arrayListOf()

        val authorList = (obj["authors"] as? JsonArray)
            ?.mapIndexedNotNull { idx, a ->
                val name = (a as? JsonPrimitive)?.contentOrNull() ?: return@mapIndexedNotNull null
                Author(id = idx, name = name, image = null, role = "Author")
            }
            ?.let { ArrayList(it) } ?: arrayListOf()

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
            format = mediaType,
            shareLink = canonicalUrl,
            manga = Manga(totalChapters = totalChapters, author = authorList.firstOrNull()),
        )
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

    private fun resolveRecommendationCover(value: JsonElement?): String? {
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
            val state = if (media.userStatus == "COMPLETED") "completed" else "reading"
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
        score: Int?
    ): Boolean {
        if (MangaBaka.token == null) return false
        val seriesId = findMangaBakaId(media) ?: return false

        return tryWithSuspend(false) {
            val mbState = when (status) {
                "COMPLETED" -> "completed"
                "DROPPED" -> "dropped"
                "PAUSED" -> "paused"
                "PLANNING" -> "plan_to_read"
                "REPEATING" -> "rereading"
                else -> "reading"
            }
            val body = mutableMapOf<String, Any>("state" to mbState)
            if (progress != null && progress >= 0) {
                body["progress_chapter"] = progress
            }
            if (score != null && score > 0) {
                // The app scores out of 100, which is MangaBaka's own scale.
                body["rating"] = score.coerceIn(1, 100)
            }
            writeLibraryEntry(seriesId, body)
        } ?: false
    }

    private suspend fun writeLibraryEntry(seriesId: Long, body: Map<String, Any>): Boolean {
        var headers = getAuthHeaders() + ("Content-Type" to "application/json")
        if (headers.size <= 1) return false

        val path = "${MangaBaka.apiHost}/my/library/$seriesId"
        return try {
            var putRes = client.put(path, headers = headers, json = body)
            if (putRes.code == 401 && MangaBaka.refreshToken() != null) {
                headers = getAuthHeaders() + ("Content-Type" to "application/json")
                putRes = client.put(path, headers = headers, json = body)
            }
            if (putRes.code in 200..299) {
                true
            } else {
                val postRes = client.post(path, headers = headers, json = body)
                postRes.code in 200..299
            }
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
        fetchSimilarSeries(mbId, allowAdult)?.let { target.recommendations = it }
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
                    userPreferredName = mapped.userPreferredName
                )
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
            if (entry != null) {
                target.userStatus = when (entry["state"]?.jsonPrimitive?.contentOrNull()) {
                    "completed" -> "COMPLETED"
                    "plan_to_read", "considering" -> "PLANNING"
                    "paused" -> "PAUSED"
                    "dropped" -> "DROPPED"
                    "rereading" -> "REPEATING"
                    else -> "CURRENT"
                }
                target.userProgress = entry["progress_chapter"]?.jsonPrimitive?.let {
                    it.intOrNull ?: it.doubleOrNull?.roundToInt()
                } ?: target.userProgress
                target.userScore = entry["rating"]?.jsonPrimitive?.doubleOrNull?.roundToInt() ?: 0
            }
        }
    }

    private suspend fun fetchRelatedSeries(mbId: Long, target: Media, allowAdult: Boolean) {
        tryWithSuspend {
            val relRes = getWithRefresh("${MangaBaka.apiHost}/series/$mbId/related", fallbackPublic = true)
            val data = if (relRes.code in 200..299) parseJsonObject(relRes.text)?.get("data") as? JsonObject else null
            if (data != null) {
                val relations = arrayListOf<Media>()
                for ((relKey, value) in data.entries) {
                    val arr = value as? JsonArray ?: continue
                    val relLabel = relKey.replace('_', ' ').split(' ')
                        .joinToString(" ") { w -> w.replaceFirstChar(Char::titlecase) }
                    for (elem in arr) {
                        val obj = elem as? JsonObject ?: continue
                        val relId = obj["id"]?.jsonPrimitive?.longOrNull ?: continue
                        val relMedia = mapSeriesObject(relId, obj).apply { relation = relLabel }
                        if (!allowAdult && relMedia.isAdult) continue
                        if (relKey == "prequel" && target.prequel == null) target.prequel = relMedia
                        if (relKey == "sequel" && target.sequel == null) target.sequel = relMedia
                        relations.add(relMedia)
                    }
                }
                if (relations.isNotEmpty()) target.relations = relations
            }
        }
    }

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

    companion object {
        private val ADULT_RATINGS = setOf("erotica", "pornographic")

        /** MangaBaka titles use the negated series id, so they never reach AniList calls. */
        fun mediaIdFor(seriesId: Long): Int = -seriesId.toInt()
    }
}
