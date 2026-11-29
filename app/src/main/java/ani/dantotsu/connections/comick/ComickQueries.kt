package ani.dantotsu.connections.comick

import ani.dantotsu.client
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.media.Media
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.tryWithSuspend
import ani.dantotsu.util.Logger
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import kotlin.math.roundToInt

class ComickQueries {

    private fun getAuthHeaders(): Map<String, String> {
        val tok = Comick.token ?: return emptyMap()
        return mapOf(
            "Authorization" to "Bearer $tok",
            "Accept" to "application/json"
        )
    }

    suspend fun getUserData(): Boolean {
        return tryWithSuspend(false) {
            val headers = getAuthHeaders()
            if (headers.isEmpty()) return@tryWithSuspend false

            val res = client.get(
                "${Comick.resource}/me",
                headers = headers
            ).parsed<ComickUser>()

            val name = res.username ?: "ComickUser"
            val id = res.id ?: ""
            val avatar = res.avatarUrl

            Comick.username = name
            Comick.userId = id
            Comick.avatar = avatar

            PrefManager.setVal(PrefName.ComickUserName, name)
            PrefManager.setVal(PrefName.ComickUserId, id)
            if (avatar != null) {
                PrefManager.setVal(PrefName.ComickAvatar, avatar)
            }
            true
        } ?: false
    }

    suspend fun searchManga(
        query: String? = null,
        page: Int = 1,
        limit: Int = 24,
        sort: String = "follow",
        country: String? = null,
        includeAdult: Boolean = PrefManager.getVal(PrefName.AdultOnly)
    ): AniMangaSearchResults {
        val list = arrayListOf<Media>()
        var hasNext = false
        tryWithSuspend {
            val params = mutableListOf(
                "limit=$limit",
                "page=$page",
                "media_type=manga",
                "sort=${URLEncoder.encode(sort, "UTF-8")}",
                "t=false"
            )
            if (!query.isNullOrBlank()) {
                params.add("q=${URLEncoder.encode(query, "UTF-8")}")
            }
            if (!country.isNullOrBlank()) {
                params.add("country=${URLEncoder.encode(country, "UTF-8")}")
            }
            val url = "${Comick.apiHost}/v1.0/search/?${params.joinToString("&")}"
            val res = client.get(url)
            if (res.code !in 200..299) return@tryWithSuspend
            val arr = runCatching { Json.parseToJsonElement(res.text) as? JsonArray }.getOrNull()
                ?: return@tryWithSuspend
            val seen = mutableSetOf<String>()
            for (elem in arr) {
                val obj = elem as? JsonObject ?: continue
                val hid = obj["hid"]?.jsonPrimitive?.contentOrNull ?: obj["slug"]?.jsonPrimitive?.contentOrNull ?: continue
                if (!seen.add(hid)) continue
                val media = mapSearchObject(obj, hid)
                if (!includeAdult && media.isAdult) continue
                list.add(media)
            }
            hasNext = arr.size >= limit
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
        ArrayList(searchManga(limit = 12, sort = "view").results)

    suspend fun getPopularManga(): ArrayList<Media> =
        ArrayList(searchManga(limit = 15, sort = "follow", country = "jp").results)

    suspend fun getPopularManhwa(): ArrayList<Media> =
        ArrayList(searchManga(limit = 15, sort = "follow", country = "kr").results)

    suspend fun getPopularNovels(): ArrayList<Media> =
        ArrayList(searchManga(limit = 15, sort = "uploaded", country = "cn").results)

    suspend fun getTopRated(): ArrayList<Media> =
        ArrayList(searchManga(limit = 15, sort = "rating").results)

    suspend fun getMostFav(): ArrayList<Media> =
        ArrayList(searchManga(limit = 15, sort = "follow").results)

    suspend fun getUserLibrary(): MutableMap<String, ArrayList<Media>> {
        val result = mutableMapOf<String, ArrayList<Media>>()
        if (Comick.token == null) return result
        tryWithSuspend {
            var res = client.get("${Comick.resource}/me/library?limit=100", headers = getAuthHeaders())
            if (res.code == 401 && Comick.refreshToken() != null) {
                res = client.get("${Comick.resource}/me/library?limit=100", headers = getAuthHeaders())
            }
            if (res.code !in 200..299) return@tryWithSuspend
            val parsed = runCatching { Json.parseToJsonElement(res.text) }.getOrNull() ?: return@tryWithSuspend
            val arr = parsed as? JsonArray
                ?: (parsed as? JsonObject)?.get("data") as? JsonArray
                ?: (parsed as? JsonObject)?.get("library") as? JsonArray
                ?: return@tryWithSuspend
            for (elem in arr) {
                val entry = elem as? JsonObject ?: continue
                val comicObj = entry["comic"] as? JsonObject ?: entry["md_comics"] as? JsonObject ?: entry
                val hid = comicObj["hid"]?.jsonPrimitive?.contentOrNull
                    ?: entry["hid"]?.jsonPrimitive?.contentOrNull
                    ?: continue
                val statusInt = entry["status"]?.jsonPrimitive?.intOrNull ?: 1
                val label = when (statusInt) {
                    1 -> "Reading"
                    2 -> "Completed"
                    3 -> "Paused"
                    4 -> "Dropped"
                    5 -> "Planned"
                    else -> "Reading"
                }
                val media = mapSearchObject(comicObj, hid).apply {
                    userStatus = when (statusInt) {
                        2 -> "COMPLETED"
                        3 -> "PAUSED"
                        4 -> "DROPPED"
                        5 -> "PLANNING"
                        else -> "CURRENT"
                    }
                    val progressObj = entry["progress"] as? JsonObject
                    userProgress = progressObj?.get("number")?.jsonPrimitive?.contentOrNull?.toFloatOrNull()?.roundToInt()
                        ?: entry["last_chapter"]?.jsonPrimitive?.contentOrNull?.toFloatOrNull()?.roundToInt()
                    userScore = (entry["rating"]?.jsonPrimitive?.doubleOrNull ?: 0.0).let {
                        if (it <= 10.0) (it * 10.0).roundToInt() else it.roundToInt()
                    }
                    cameFromContinue = userStatus == "CURRENT"
                }
                result.getOrPut(label) { arrayListOf() }.add(media)
            }
        }
        return result
    }

    private fun mapSearchObject(obj: JsonObject, hid: String): Media {
        val rawTitle = obj["title"]?.jsonPrimitive?.contentOrNull ?: "Comick"
        val mdTitles = obj["md_titles"] as? JsonArray
        val defaultEnTitle = mdTitles?.firstNotNullOfOrNull { item ->
            val t = item as? JsonObject ?: return@firstNotNullOfOrNull null
            val lang = t["lang"]?.jsonPrimitive?.contentOrNull
            val isDefault = t["is_default"]?.jsonPrimitive?.booleanOrNull == true
            if ((lang == "en" && isDefault) || (lang == "en" && t["title"] != null)) {
                t["title"]?.jsonPrimitive?.contentOrNull
            } else null
        } ?: rawTitle

        val covers = obj["md_covers"] as? JsonArray
        val b2Key = (covers?.firstOrNull() as? JsonObject)?.get("b2key")?.jsonPrimitive?.contentOrNull
        val coverUrl = b2Key?.let { "https://meo.comick.pictures/$it" }
            ?: obj["cover_url"]?.jsonPrimitive?.contentOrNull

        val externalIds = obj["external_ids"] as? JsonObject ?: obj["links"] as? JsonObject
        val alId = externalIds?.get("anilist")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            ?: externalIds?.get("al")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
        val malId = externalIds?.get("myanimelist")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            ?: externalIds?.get("mal")?.jsonPrimitive?.contentOrNull?.toIntOrNull()

        val ratingDouble = obj["rating"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
            ?: obj["rating"]?.jsonPrimitive?.doubleOrNull
            ?: obj["bayesian_rating"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
        val meanScore = ratingDouble?.let { if (it <= 10.0) (it * 10.0).roundToInt() else it.roundToInt() }

        val contentRating = obj["content_rating"]?.jsonPrimitive?.contentOrNull?.lowercase()
        val isAdult = contentRating == "erotica" || contentRating == "pornographic"
        val statusCode = obj["status"]?.jsonPrimitive?.intOrNull
        val statusStr = when (statusCode) {
            1 -> "RELEASING"
            2 -> "FINISHED"
            3 -> "CANCELLED"
            4 -> "HIATUS"
            else -> null
        }
        val country = obj["country"]?.jsonPrimitive?.contentOrNull?.uppercase()
        val format = when (country) {
            "KR" -> "MANHWA"
            "CN" -> "MANHUA"
            else -> "MANGA"
        }
        val slug = obj["slug"]?.jsonPrimitive?.contentOrNull ?: hid
        val syntheticId = -(hid.hashCode().and(0x7FFFFFFF).coerceAtLeast(1))

        return Media(
            id = alId ?: syntheticId,
            idMAL = malId,
            name = defaultEnTitle,
            nameRomaji = rawTitle,
            userPreferredName = defaultEnTitle,
            cover = coverUrl,
            isAdult = isAdult,
            status = statusStr,
            meanScore = meanScore?.takeIf { it > 0 },
            description = obj["desc"]?.jsonPrimitive?.contentOrNull,
            countryOfOrigin = country,
            format = format,
            shareLink = "https://comick.io/comic/$slug",
            manga = Manga(totalChapters = obj["last_chapter"]?.jsonPrimitive?.doubleOrNull?.roundToInt()),
        ).also {
            PrefManager.setCustomVal("comick_hid_${it.id}", hid)
        }
    }

    suspend fun findComickHid(media: Media): String? {
        val cached = PrefManager.getCustomVal<String?>("comick_hid_${media.id}", null)
        if (!cached.isNullOrBlank()) return cached

        return tryWithSuspend {
            val title = media.userPreferredName?.ifBlank { null } ?: media.name ?: media.nameRomaji
            if (title.isNullOrBlank()) return@tryWithSuspend null

            val isAnime = media.anime != null
            val mediaType = if (isAnime) "anime" else "manga"

            val searchRes = runCatching {
                client.get(
                    "${Comick.apiHost}/v1.0/search/?q=${URLEncoder.encode(title, "UTF-8")}&limit=10&media_type=$mediaType"
                ).parsed<List<ComickSearchItem>>()
            }.getOrNull() ?: return@tryWithSuspend null

            var matchedHid: String? = null

            for (item in searchRes) {
                val slug = item.slug ?: item.hid ?: continue
                val detail = runCatching {
                    client.get("${Comick.apiHost}/v1.0/comic/$slug/?media_type=$mediaType")
                        .parsed<ComickDetailResponse>()
                }.getOrNull()

                val links = detail?.comic?.links
                if (links?.al == media.id.toString() || (media.idMAL != null && links?.mal == media.idMAL.toString())) {
                    matchedHid = detail?.comic?.hid ?: item.hid
                    break
                }
            }

            if (matchedHid == null && searchRes.isNotEmpty()) {
                matchedHid = searchRes.first().hid
            }

            if (!matchedHid.isNullOrBlank()) {
                PrefManager.setCustomVal("comick_hid_${media.id}", matchedHid)
            }
            matchedHid
        }
    }

    suspend fun updateProgress(media: Media, progress: Int): Boolean {
        if (Comick.token == null) return false
        val hid = findComickHid(media) ?: return false

        return tryWithSuspend(false) {
            val isDone = media.userStatus == "COMPLETED"
            val statusVal = if (isDone) 2 else 1
            val body = mapOf(
                "status" to statusVal,
                "progress" to mapOf("number" to "$progress")
            )
            writeLibraryEntry(hid, body)
        } ?: false
    }

    suspend fun editList(
        media: Media,
        status: String?,
        progress: Int?,
        score: Double?
    ): Boolean {
        if (Comick.token == null) return false
        val hid = findComickHid(media) ?: return false

        return tryWithSuspend(false) {
            val comickStatus = when (status) {
                "CURRENT" -> 1
                "COMPLETED" -> 2
                "PAUSED" -> 3
                "DROPPED" -> 4
                "PLANNING" -> 5
                else -> 1
            }
            val body = mutableMapOf<String, Any>("status" to comickStatus)
            if (progress != null && progress >= 0) {
                body["progress"] = mapOf("number" to "$progress")
            }
            if (score != null && score > 0) {
                val ratingVal = if (score > 10.0) {
                    (score / 10.0).roundToInt().coerceIn(1, 10)
                } else {
                    score.roundToInt().coerceIn(1, 10)
                }
                body["rating"] = ratingVal
            }
            writeLibraryEntry(hid, body)
        } ?: false
    }

    private suspend fun writeLibraryEntry(hid: String, body: Map<String, Any>): Boolean {
        val headers = getAuthHeaders() + ("Content-Type" to "application/json")
        val path = "${Comick.resource}/me/library/$hid"
        return try {
            val patchRes = runCatching {
                client.patch(path, headers = headers, json = body)
            }
            if (patchRes.isSuccess && patchRes.getOrNull()?.code in 200..299) {
                true
            } else {
                val putRes = client.put(path, headers = headers, json = body)
                putRes.code in 200..299
            }
        } catch (e: Exception) {
            Logger.log("Comick write error: ${e.message}")
            false
        }
    }

    suspend fun deleteList(media: Media): Boolean {
        if (Comick.token == null) return false
        val hid = findComickHid(media) ?: return false
        return tryWithSuspend(false) {
            var headers = getAuthHeaders()
            val path = "${Comick.resource}/me/library/$hid"
            var res = client.delete(path, headers = headers)
            if (res.code == 401 && Comick.refreshToken() != null) {
                headers = getAuthHeaders()
                res = client.delete(path, headers = headers)
            }
            res.code in 200..299
        } ?: false
    }

    suspend fun mediaDetails(media: Media): Media {
        val hid = PrefManager.getCustomVal<String?>("comick_hid_${media.id}", null)
            ?: findComickHid(media)
            ?: return media

        var target = media
        tryWithSuspend {
            val mediaType = if (target.anime != null) "anime" else "manga"
            val res = client.get("${Comick.apiHost}/v1.0/comic/$hid/?media_type=$mediaType")
            if (res.code in 200..299) {
                val root = runCatching { Json.parseToJsonElement(res.text) as? JsonObject }.getOrNull()
                val comic = root?.get("comic") as? JsonObject ?: root
                if (comic != null) {
                    val mapped = mapSearchObject(comic, hid)
                    target = target.copy(
                        name = mapped.name ?: target.name,
                        nameRomaji = mapped.nameRomaji.ifBlank { target.nameRomaji },
                        userPreferredName = mapped.userPreferredName
                    )
                    target.cover = mapped.cover ?: target.cover
                    target.status = mapped.status ?: target.status
                    target.meanScore = mapped.meanScore ?: target.meanScore
                    target.description = mapped.description ?: target.description
                    target.format = mapped.format ?: target.format
                    target.countryOfOrigin = mapped.countryOfOrigin ?: target.countryOfOrigin
                    target.shareLink = mapped.shareLink ?: target.shareLink
                    target.manga?.totalChapters = mapped.manga?.totalChapters ?: target.manga?.totalChapters
                }
                val genres = (root?.get("genres") as? JsonArray)?.mapNotNull { g ->
                    (g as? JsonObject)?.get("md_genres")?.let { it as? JsonObject }?.get("name")?.jsonPrimitive?.contentOrNull
                        ?: (g as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull
                }
                if (!genres.isNullOrEmpty()) {
                    target.genres = ArrayList(genres)
                }
                val authors = root?.get("authors") as? JsonArray
                val authorName = (authors?.firstOrNull() as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull
                if (!authorName.isNullOrBlank()) {
                    target.manga?.author = ani.dantotsu.media.Author(id = 0, name = authorName, image = null, role = "Author")
                }
                val recs = (comic?.get("recommendations") as? JsonArray)?.mapNotNull { elem ->
                    val obj = (elem as? JsonObject)?.get("relates") as? JsonObject ?: return@mapNotNull null
                    val recHid = obj["hid"]?.jsonPrimitive?.contentOrNull ?: obj["slug"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    mapSearchObject(obj, recHid)
                }
                if (!recs.isNullOrEmpty()) {
                    target.recommendations = ArrayList(recs)
                }
            }
        }

        if (Comick.token != null && target.userStatus == null) {
            tryWithSuspend {
                val lib = getUserLibrary().values.flatten()
                val match = lib.firstOrNull { it.id == target.id || PrefManager.getCustomVal<String?>("comick_hid_${it.id}", null) == hid }
                if (match != null) {
                    target.userStatus = match.userStatus
                    target.userProgress = match.userProgress
                    target.userScore = match.userScore
                }
            }
        }

        return target
    }
}
