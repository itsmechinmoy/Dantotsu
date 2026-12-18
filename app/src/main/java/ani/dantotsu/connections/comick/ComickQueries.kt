package ani.dantotsu.connections.comick

import ani.dantotsu.client
import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.connections.anilist.api.MediaExternalLink
import ani.dantotsu.media.Author
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.tryWithSuspend
import ani.dantotsu.util.Logger
import com.lagradost.nicehttp.NiceResponse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import kotlin.math.roundToInt

/**
 * Comick catalog (`api.comick.dev`) and Library API (`/integrations/v1`) calls.
 *
 * Titles from Comick keep their own identity: [Media.id] is derived from the title HID
 * ([mediaIdFor]), [Media.origin] is `comick`, and the AniList / MAL ids Comick reports are kept
 * only as mapping fields ([Media.idAnilist], [Media.idMAL]).
 */
class ComickQueries {

    private fun getAuthHeaders(): Map<String, String> {
        val tok = Comick.token ?: return emptyMap()
        return mapOf(
            "Authorization" to "Bearer $tok",
            "Accept" to "application/json"
        )
    }

    private suspend fun authedGet(url: String): NiceResponse {
        var res = client.get(url, headers = getAuthHeaders())
        if (res.code == 401 && Comick.refreshToken() != null) {
            res = client.get(url, headers = getAuthHeaders())
        }
        return res
    }

    private fun parse(raw: String): JsonElement? = runCatching { Json.parseToJsonElement(raw) }.getOrNull()

    suspend fun getUserData(): Boolean {
        return tryWithSuspend(false) {
            if (Comick.token == null) return@tryWithSuspend false
            val res = authedGet("${Comick.resource}/me")
            if (res.code !in 200..299) return@tryWithSuspend false
            val user = res.parsed<ComickUser>()

            val name = user.username ?: "ComickUser"
            val id = user.id ?: ""
            val avatar = user.avatarUrl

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

    /** Searches or browses the public catalog for [mediaType] (`manga` or `anime`). */
    suspend fun searchCatalog(
        query: String? = null,
        page: Int = 1,
        limit: Int = 24,
        sort: String = "follow",
        country: String? = null,
        mediaType: String = MANGA,
        includeAdult: Boolean = PrefManager.getVal(PrefName.AdultOnly),
        filter: ComickFilter? = null,
    ): AniMangaSearchResults {
        val list = arrayListOf<Media>()
        var hasNext = false
        tryWithSuspend {
            val params = mutableListOf(
                "limit=$limit",
                "page=$page",
                "media_type=$mediaType",
                "sort=${URLEncoder.encode(sort, "UTF-8")}",
                "t=false"
            )
            if (!query.isNullOrBlank()) {
                params.add("q=${URLEncoder.encode(query, "UTF-8")}")
            }
            if (!country.isNullOrBlank()) {
                params.add("country=${URLEncoder.encode(country, "UTF-8")}")
            }
            if (filter != null) params.addAll(filterParams(filter))
            val res = client.get("${Comick.apiHost}/v1.0/search/?${params.joinToString("&")}")
            if (res.code !in 200..299) return@tryWithSuspend
            val arr = parse(res.text) as? JsonArray ?: return@tryWithSuspend
            list.addAll(mapCatalogArray(arr, includeAdult, mediaType))
            hasNext = arr.size >= limit
        }
        return AniMangaSearchResults(
            type = if (mediaType == ANIME) "ANIME" else "MANGA",
            isAdult = includeAdult,
            search = query,
            page = page,
            perPage = limit,
            results = list,
            hasNextPage = hasNext
        )
    }

    suspend fun searchManga(
        query: String? = null,
        page: Int = 1,
        limit: Int = 24,
        sort: String = "follow",
        country: String? = null,
        includeAdult: Boolean = PrefManager.getVal(PrefName.AdultOnly),
        filter: ComickFilter? = null,
    ): AniMangaSearchResults = searchCatalog(query, page, limit, sort, country, MANGA, includeAdult, filter)

    suspend fun searchAnime(
        query: String? = null,
        page: Int = 1,
        limit: Int = 24,
        sort: String = "follow",
        includeAdult: Boolean = PrefManager.getVal(PrefName.AdultOnly),
        filter: ComickFilter? = null,
    ): AniMangaSearchResults = searchCatalog(query, page, limit, sort, null, ANIME, includeAdult, filter)

    // ---- Genres, categories and the search filter ----

    @Volatile private var genreCache: List<ComickGenre>? = null
    @Volatile private var categoryCache: List<ComickGenre>? = null

    /** Comick's genres (`/genre/`), grouped as Genre, Theme, Format, Content and Demographic. */
    suspend fun genres(): List<ComickGenre> = genreCache ?: tryWithSuspend {
        val arr = parse(client.get("${Comick.apiHost}/genre/").text) as? JsonArray ?: return@tryWithSuspend null
        arr.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            ComickGenre(
                name = o.str("name") ?: return@mapNotNull null,
                slug = o.str("slug") ?: return@mapNotNull null,
                // Comick mixes "genre" and "Genre" and so on; show one group per name.
                group = o.str("group")?.replaceFirstChar(Char::titlecase) ?: "Genre",
                count = o.int("comic_count") ?: 0,
            )
        }.takeIf { it.isNotEmpty() }
    }?.also { genreCache = it }.orEmpty()

    /** The most used categories (tags), at most 300, most used first. */
    suspend fun categories(): List<ComickGenre> = categoryCache ?: tryWithSuspend {
        val arr = parse(client.get("${Comick.apiHost}/category/popular").text) as? JsonArray ?: return@tryWithSuspend null
        arr.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            ComickGenre(
                name = o.str("title") ?: return@mapNotNull null,
                slug = o.str("slug") ?: return@mapNotNull null,
                group = "Category",
                count = o.int("comic_count") ?: 0,
            )
        }.takeIf { it.isNotEmpty() }
    }?.also { categoryCache = it }.orEmpty()

    /**
     * Search parameters for [filter]. The search screen speaks AniList's genre and tag names;
     * each is matched to a Comick genre by name, else a tag to a Comick category. Names Comick
     * has no match for are left out rather than sent as unknown slugs.
     */
    private suspend fun filterParams(filter: ComickFilter): List<String> {
        val genres = genres()
        fun genreSlug(name: String) = genres.firstOrNull { it.name.equals(name, true) || it.slug.equals(name, true) }?.slug
        suspend fun tagSlug(name: String) = genreSlug(name)?.let { "genre" to it }
            ?: categories().firstOrNull { it.name.equals(name, true) || it.slug.equals(name, true) }?.let { "tag" to it.slug }
        fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
        val out = mutableListOf<String>()
        val include = filter.genres.mapNotNull { genreSlug(it) }.toMutableList()
        val exclude = filter.excludedGenres.mapNotNull { genreSlug(it) }.toMutableList()
        val tags = mutableListOf<String>()
        val excludedTags = mutableListOf<String>()
        filter.tags.forEach { t -> tagSlug(t)?.let { (kind, slug) -> if (kind == "genre") include += slug else tags += slug } }
        filter.excludedTags.forEach { t -> tagSlug(t)?.let { (kind, slug) -> if (kind == "genre") exclude += slug else excludedTags += slug } }
        include.distinct().take(10).forEach { out += "genres=${enc(it)}" }
        exclude.distinct().take(40).forEach { out += "excludes=${enc(it)}" }
        tags.distinct().take(10).forEach { out += "tags=${enc(it)}" }
        excludedTags.distinct().take(30).forEach { out += "excluded-tags=${enc(it)}" }
        filter.status?.let { out += "status=$it" }
        filter.fromYear?.let { out += "from=$it" }
        filter.toYear?.let { out += "to=$it" }
        return out
    }

    // ---- People ----

    /** An author or artist and every work they are credited on, from `/people/{slug}/`. */
    suspend fun person(slug: String): ComickPerson? = tryWithSuspend {
        val res = client.get("${Comick.apiHost}/people/${URLEncoder.encode(slug, "UTF-8")}/")
        if (res.code !in 200..299) return@tryWithSuspend null
        val root = parse(res.text) as? JsonObject ?: return@tryWithSuspend null
        val p = root["people"] as? JsonObject ?: return@tryWithSuspend null
        val allowAdult = PrefManager.getVal<Boolean>(PrefName.AdultOnly)
        val works = linkedMapOf<String, ComickWork>()
        for ((key, role) in listOf("artistAuthors" to "Story & Art", "authors" to "Story", "artists" to "Art")) {
            (root[key] as? JsonArray)?.forEach { e ->
                val o = e as? JsonObject ?: return@forEach
                val workSlug = o.str("slug") ?: return@forEach
                val rating = o.str("content_rating")
                if (!allowAdult && (rating == "erotica" || rating == "pornographic")) return@forEach
                if (workSlug in works) return@forEach
                val b2 = ((o["md_covers"] as? JsonArray)?.firstOrNull() as? JsonObject)?.str("b2key")
                works[workSlug] = ComickWork(
                    slug = workSlug,
                    title = o.str("title") ?: workSlug,
                    cover = b2?.let { "https://meo.comick.pictures/$it" },
                    year = o.int("year"),
                    role = role,
                    followers = o.int("user_follow_count") ?: 0,
                )
            }
        }
        val bio = (p["biography"] as? JsonObject)?.let { b -> b.str("en") ?: b.values.firstNotNullOfOrNull { (it as? JsonPrimitive)?.contentOrNull } }
        ComickPerson(
            name = p.str("name") ?: slug,
            slug = slug,
            image = p.str("imageurl"),
            biographyHtml = bio,
            alternateNames = (p["alternate_names"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty(),
            works = works.values.sortedByDescending { it.followers },
        )
    }

    /**
     * A title Comick gave only by slug (author pages, episode activity). The details call takes
     * a slug and returns the hid the rest of the app keys Comick titles by.
     */
    suspend fun titleBySlug(slug: String, mediaType: String = MANGA): Media? = tryWithSuspend {
        val res = client.get("${Comick.apiHost}/v1.0/comic/${URLEncoder.encode(slug, "UTF-8")}/?media_type=$mediaType")
        if (res.code !in 200..299) return@tryWithSuspend null
        val comic = (parse(res.text) as? JsonObject)?.get("comic") as? JsonObject ?: return@tryWithSuspend null
        val hid = comic.str("hid") ?: return@tryWithSuspend null
        mapTitle(comic, hid, fallbackType = comic.str("media_type") ?: mediaType)
    }

    // ---- Feeds ----

    /**
     * Newest chapter uploads (`/chapter/`), one row per title: the 90-chapter batches repeat a
     * title for each group or language. [langs] filters by upload language.
     */
    suspend fun latestChapters(page: Int, langs: List<String>, novels: Boolean = false): Pair<List<ComickChapterUpdate>, Boolean> = tryWithSuspend {
        val params = mutableListOf("page=$page", "order=new", "media_type=${if (novels) "novel" else "manga"}")
        langs.forEach { params += "lang=${URLEncoder.encode(it, "UTF-8")}" }
        if (!PrefManager.getVal<Boolean>(PrefName.AdultOnly)) {
            params += "content_rating=safe"; params += "content_rating=suggestive"
        }
        val arr = parse(client.get("${Comick.apiHost}/chapter/?${params.joinToString("&")}").text) as? JsonArray
            ?: return@tryWithSuspend null
        val updates = arr.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val comic = o["md_comics"] as? JsonObject ?: return@mapNotNull null
            val hid = comic.str("hid") ?: return@mapNotNull null
            ComickChapterUpdate(
                media = mapTitle(comic, hid, fallbackType = MANGA),
                chapter = o.str("chap"),
                volume = o.str("vol"),
                title = o.str("title"),
                lang = o.str("lang"),
                group = (o["group_name"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }?.joinToString(", "),
                at = parseInstant(o.str("publish_at") ?: o.str("created_at")),
            )
        }.distinctBy { it.media.id to it.chapter }
        // The API serves at most 200 pages, and an empty page ends the feed.
        updates to (arr.isNotEmpty() && page < 200)
    } ?: (emptyList<ComickChapterUpdate>() to false)

    /** Recently added and recently rated anime episodes (`/anime/episode-activity`). */
    suspend fun episodeActivity(): Pair<List<ComickEpisodeActivity>, List<ComickEpisodeActivity>> = tryWithSuspend {
        val ratings = if (PrefManager.getVal<Boolean>(PrefName.AdultOnly)) "" else "?content_ratings=safe&content_ratings=suggestive"
        val root = parse(client.get("${Comick.apiHost}/anime/episode-activity$ratings").text) as? JsonObject
            ?: return@tryWithSuspend null
        fun list(key: String) = (root[key] as? JsonArray)?.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val comic = o["md_comics"] as? JsonObject ?: return@mapNotNull null
            val b2 = ((comic["md_covers"] as? JsonArray)?.firstOrNull() as? JsonObject)?.str("b2key")
            ComickEpisodeActivity(
                slug = comic.str("slug") ?: return@mapNotNull null,
                showTitle = comic.str("title") ?: return@mapNotNull null,
                cover = b2?.let { "https://meo.comick.pictures/$it" },
                episode = o.str("chap"),
                episodeTitle = o.str("title"),
                at = parseInstant(o.str("rated_at") ?: o.str("created_at")),
                rating = o.int("rating"),
                user = (o["activity_user"] as? JsonObject)?.str("username"),
            )
        }.orEmpty()
        list("recentlyAdded") to list("recentlyRated")
    } ?: (emptyList<ComickEpisodeActivity>() to emptyList())

    /** One season of anime from `/anime/seasonal`; [season] is winter, spring, summer or fall. */
    suspend fun getSeasonalAnime(year: Int, season: String): ArrayList<Media> {
        return tryWithSuspend {
            val res = client.get(
                "${Comick.apiHost}/anime/seasonal?year=$year&season=${season.lowercase()}"
            )
            if (res.code !in 200..299) return@tryWithSuspend null
            val arr = parse(res.text) as? JsonArray ?: return@tryWithSuspend null
            mapCatalogArray(arr, PrefManager.getVal(PrefName.AdultOnly), ANIME)
        } ?: arrayListOf()
    }

    private fun mapCatalogArray(arr: JsonArray, includeAdult: Boolean, mediaType: String): ArrayList<Media> {
        val list = arrayListOf<Media>()
        val seen = mutableSetOf<String>()
        for (elem in arr) {
            val obj = elem as? JsonObject ?: continue
            val hid = obj.str("hid") ?: continue
            if (!seen.add(hid)) continue
            val media = mapTitle(obj, hid, fallbackType = mediaType)
            if (!includeAdult && media.isAdult) continue
            list.add(media)
        }
        return list
    }

    /** The manga feeds from `/top`: trending, rank, top follows and more, all in one response. */
    private suspend fun topFeeds(): JsonObject? {
        val adult = PrefManager.getVal<Boolean>(PrefName.AdultOnly)
        topCache?.let { (at, wasAdult, root) ->
            if (wasAdult == adult && System.currentTimeMillis() - at < TOP_TTL_MS) return root
        }
        return tryWithSuspend {
            val res = client.get("${Comick.apiHost}/top?type=trending&media_type=manga&accept_mature_content=$adult")
            if (res.code in 200..299) parse(res.text) as? JsonObject else null
        }?.also { topCache = Triple(System.currentTimeMillis(), adult, it) }
    }

    /** One `/top` response feeds several rows, so it is kept briefly. */
    private var topCache: Triple<Long, Boolean, JsonObject>? = null

    private fun feed(root: JsonObject?, key: String, window: String? = null): ArrayList<Media> {
        val node = root?.get(key)
        val arr = (if (window != null) (node as? JsonObject)?.get(window) else node) as? JsonArray
            ?: return arrayListOf()
        return mapCatalogArray(arr, PrefManager.getVal(PrefName.AdultOnly), MANGA)
    }

    /** This week's trending manga from `/top`, falling back to search by views. */
    suspend fun getTrending(): ArrayList<Media> =
        ArrayList(feed(topFeeds(), "trending", "7").take(12))
            .ifEmpty { ArrayList(searchManga(limit = 12, sort = "view").results) }

    /** The month's most-followed manga from `/top`. */
    suspend fun getMostFollowed(): ArrayList<Media> =
        ArrayList(feed(topFeeds(), "topFollowComics", "30").take(15))
            .ifEmpty { ArrayList(searchManga(limit = 15, sort = "follow").results) }

    suspend fun getTrendingAnime(): ArrayList<Media> =
        ArrayList(searchAnime(limit = 12, sort = "view").results)

    suspend fun getPopularManga(): ArrayList<Media> =
        ArrayList(searchManga(limit = 15, sort = "follow", country = "jp").results)

    suspend fun getPopularManhwa(): ArrayList<Media> =
        ArrayList(searchManga(limit = 15, sort = "follow", country = "kr").results)

    suspend fun getTopRated(): ArrayList<Media> =
        ArrayList(searchManga(limit = 15, sort = "rating").results)


    /**
     * The signed-in user's Comick library for [mediaType], grouped by list name. Follows
     * `next_cursor` through every page; the filters stay the same while paging, as the docs require.
     */
    suspend fun getUserLibrary(mediaType: String = MANGA): MutableMap<String, ArrayList<Media>> {
        val result = mutableMapOf<String, ArrayList<Media>>()
        if (Comick.token == null) return result
        tryWithSuspend {
            var cursor: String? = null
            var pages = 0
            do {
                val url = buildString {
                    append("${Comick.resource}/me/library?limit=100&media_type=$mediaType")
                    if (cursor != null) append("&cursor=${URLEncoder.encode(cursor, "UTF-8")}")
                }
                val res = authedGet(url)
                if (res.code !in 200..299) break
                val root = parse(res.text) as? JsonObject ?: break
                val arr = root["data"] as? JsonArray ?: break
                for (elem in arr) {
                    val entry = elem as? JsonObject ?: continue
                    val hid = entry.str("hid") ?: continue
                    val media = mapLibraryEntry(entry, hid, mediaType)
                    result.getOrPut(listLabel(entry["status"]?.jsonPrimitive?.intOrNull, mediaType)) { arrayListOf() }
                        .add(media)
                }
                cursor = root.str("next_cursor")
                pages++
            } while (cursor != null && pages < 300)
        }
        return result
    }

    private fun listLabel(status: Int?, mediaType: String): String = when (status) {
        2 -> "Completed"
        3 -> "Paused"
        4 -> "Dropped"
        5 -> "Planned"
        else -> if (mediaType == ANIME) "Watching" else "Reading"
    }

    private fun userStatusFor(status: Int?): String = when (status) {
        2 -> "COMPLETED"
        3 -> "PAUSED"
        4 -> "DROPPED"
        5 -> "PLANNING"
        else -> "CURRENT"
    }

    /** Maps a Library API row: `status` there is the reading status, publishing is `publication_status`. */
    private fun mapLibraryEntry(entry: JsonObject, hid: String, mediaType: String): Media {
        return mapTitle(entry, hid, fallbackType = mediaType, libraryRow = true).apply {
            applyLibraryFields(this, entry)
        }
    }

    private fun applyLibraryFields(media: Media, entry: JsonObject) {
        val status = entry["status"]?.jsonPrimitive?.intOrNull
        media.userStatus = userStatusFor(status)
        val progressObj = entry["progress"] as? JsonObject
        media.userProgress = progressObj?.str("number")?.toFloatOrNull()?.roundToInt()
        media.userProgressVolumes = progressObj?.str("volume")?.toFloatOrNull()?.roundToInt()
        // When the entry last changed, for the list's "last updated" sort.
        media.userUpdatedAt = parseInstant(entry.str("updated_at") ?: entry.str("progressed_at") ?: entry.str("followed_at"))
        media.userScore = entry["rating"]?.jsonPrimitive?.doubleOrNull?.let { (it * 10.0).roundToInt() } ?: 0
        media.cameFromContinue = media.userStatus == "CURRENT"
    }

    /**
     * Maps a Comick title object (catalog search, comic details, seasonal list, Library API row or
     * integration title) to a [Media] that belongs to Comick.
     */
    private fun mapTitle(
        obj: JsonObject,
        hid: String,
        fallbackType: String = MANGA,
        libraryRow: Boolean = false,
    ): Media {
        val rawTitle = obj.str("title") ?: "Comick"
        val titles = (obj["md_titles"] ?: obj["titles"]) as? JsonArray
        val titleObjs = titles?.mapNotNull { it as? JsonObject }.orEmpty()
        val englishTitle = titleObjs.firstOrNull { it.str("lang") == "en" && it.bool("is_default") }?.str("title")
            ?: titleObjs.firstOrNull { it.str("lang") == "en" }?.str("title")
            ?: rawTitle
        val synonyms = titleObjs.mapNotNull { it.str("title") }
            .filter { it != englishTitle && it != rawTitle }
            .distinct()

        val covers = obj["md_covers"] as? JsonArray
        val b2Key = (covers?.firstOrNull() as? JsonObject)?.str("b2key")
        val coverUrl = b2Key?.let { "https://meo.comick.pictures/$it" } ?: obj.str("cover_url")

        val externalIds = obj["external_ids"] as? JsonObject
        val links = obj["links"] as? JsonObject
        val alId = (externalIds?.str("anilist") ?: links?.str("al"))?.toIntOrNull()
        val malId = (externalIds?.str("myanimelist") ?: links?.str("mal"))?.toIntOrNull()

        // A library row's `rating` is the user's own score, so the site score comes from bayesian_rating.
        val siteScore = obj.num("bayesian_rating") ?: if (libraryRow) null else obj.num("rating")
        val meanScore = siteScore?.let { (it * 10.0).roundToInt() }?.takeIf { it > 0 }

        val contentRating = obj.str("content_rating")?.lowercase()
        val isAdult = contentRating == "erotica" || contentRating == "pornographic"
        val publication = if (libraryRow) obj["publication_status"] else obj["status"]
        val statusStr = when (publication?.jsonPrimitive?.intOrNull) {
            1 -> "RELEASING"
            2 -> "FINISHED"
            3 -> "CANCELLED"
            4 -> "HIATUS"
            else -> null
        }
        val country = obj.str("country")?.uppercase()
        val isAnime = (obj.str("media_type") ?: fallbackType) == ANIME
        val profile = obj["anime_profiles"] as? JsonObject
        val format = when {
            isAnime -> profile?.str("anime_type")?.uppercase()?.replace(' ', '_') ?: "TV"
            country == "KR" -> "MANHWA"
            country == "CN" -> "MANHUA"
            else -> "MANGA"
        }
        val slug = obj.str("slug") ?: hid
        val id = mediaIdFor(hid)
        val totalUnits = obj["total_units"]?.jsonPrimitive?.intOrNull
        val lastChapter = obj.num("last_chapter")?.roundToInt()
            ?: obj.str("last_released_number")?.toFloatOrNull()?.roundToInt()

        PrefManager.setCustomVal(hidKey(id), hid)
        return Media(
            id = id,
            idMAL = malId,
            idAnilist = alId,
            origin = MediaServiceType.COMICK.id,
            name = englishTitle,
            nameRomaji = rawTitle,
            userPreferredName = englishTitle,
            cover = coverUrl,
            isAdult = isAdult,
            status = statusStr,
            meanScore = meanScore,
            description = obj.str("desc") ?: obj.str("description"),
            synonyms = ArrayList(synonyms),
            countryOfOrigin = country,
            format = format,
            shareLink = obj.str("url") ?: "https://comick.dev/${if (isAnime) "anime" else "comic"}/$slug",
            anime = if (isAnime) {
                Anime(
                    totalEpisodes = totalUnits ?: profile?.get("episodes")?.jsonPrimitive?.intOrNull,
                    season = profile?.str("season")?.uppercase(),
                    seasonYear = profile?.get("season_year")?.jsonPrimitive?.intOrNull,
                )
            } else null,
            manga = if (isAnime) null else Manga(totalChapters = lastChapter),
        )
    }

    /** The Comick HID for [media], looking it up by AniList / MAL id when the title came from elsewhere. */
    suspend fun findComickHid(media: Media): String? {
        if (media.origin == MediaServiceType.COMICK.id) {
            return PrefManager.getCustomVal<String?>(hidKey(media.id), null)
        }
        val alId = media.anilistId
        val malId = media.idMAL
        val cacheKey = when {
            alId != null -> "comick_hid_$alId"
            malId != null -> "comick_hid_mal_$malId"
            else -> return null
        }
        val cached = PrefManager.getCustomVal<String?>(cacheKey, null)
        if (!cached.isNullOrBlank()) return cached
        val title = media.userPreferredName.ifBlank { null } ?: media.name ?: media.nameRomaji
        if (title.isNullOrBlank()) return null
        val matched = tryWithSuspend { searchHidByIds(title, if (media.anime != null) ANIME else MANGA, alId, malId) }
        if (!matched.isNullOrBlank()) PrefManager.setCustomVal(cacheKey, matched)
        return matched
    }

    /**
     * Searches Comick for [title] and returns the hid of the result whose links carry [alId] or
     * [malId]. Only an id match is trusted: writing progress to a title picked by name alone could
     * update the wrong series.
     */
    private suspend fun searchHidByIds(title: String, mediaType: String, alId: Int?, malId: Int?): String? {
        val res = client.get(
            "${Comick.apiHost}/v1.0/search/?q=${URLEncoder.encode(title, "UTF-8")}&limit=10&media_type=$mediaType"
        )
        val arr = parse(res.text) as? JsonArray ?: return null
        return arr.mapNotNull { it as? JsonObject }.firstNotNullOfOrNull { item ->
            val slug = item.str("slug") ?: item.str("hid") ?: return@firstNotNullOfOrNull null
            val detail = runCatching {
                client.get("${Comick.apiHost}/v1.0/comic/$slug/?media_type=$mediaType").text
            }.getOrNull()?.let { parse(it) as? JsonObject }
            val comic = detail?.get("comic") as? JsonObject ?: return@firstNotNullOfOrNull null
            val links = comic["links"] as? JsonObject
            val sameAl = alId != null && links?.str("al") == alId.toString()
            val sameMal = malId != null && links?.str("mal") == malId.toString()
            if (sameAl || sameMal) comic.str("hid") ?: item.str("hid") else null
        }
    }

    suspend fun updateProgress(media: Media, progress: Int): Boolean {
        if (Comick.token == null) return false
        val hid = findComickHid(media) ?: return false

        return tryWithSuspend(false) {
            val isDone = media.userStatus == "COMPLETED"
            val statusVal = if (isDone) 2 else 1
            // Comick replaces the whole progress object, so the volume goes along to keep it.
            val volume = media.userProgressVolumes?.takeIf { it >= 0 }?.let { mapOf("volume" to "$it") }.orEmpty()
            val body = mapOf(
                "status" to statusVal,
                "progress" to mapOf("number" to "$progress") + volume
            )
            writeLibraryEntry(hid, body)
        } ?: false
    }

    /**
     * Saves status, progress and score; [score] is out of 100, like the rest of the app.
     * [volumeShown] says [volume] came from an editor's volume field, where empty clears it;
     * otherwise the saved volume goes along, since Comick replaces the whole progress object.
     */
    suspend fun editList(
        media: Media,
        status: String?,
        progress: Int?,
        score: Int?,
        volume: Int? = null,
        volumeShown: Boolean = false,
    ): Boolean {
        if (Comick.token == null) return false
        val hid = findComickHid(media) ?: return false

        return tryWithSuspend(false) {
            val comickStatus = when (status) {
                "CURRENT", "REPEATING" -> 1
                "COMPLETED" -> 2
                "PAUSED" -> 3
                "DROPPED" -> 4
                "PLANNING" -> 5
                else -> 1
            }
            val body = mutableMapOf<String, Any?>("status" to comickStatus)
            if (progress != null && progress >= 0) {
                // Comick keeps the volume with the chapter; it needs a chapter number to send one.
                val vol = if (volumeShown) volume else volume ?: media.userProgressVolumes
                body["progress"] = mapOf("number" to "$progress") +
                    (vol?.takeIf { it >= 0 }?.let { mapOf("volume" to "$it") } ?: emptyMap())
            }
            // Comick takes whole numbers 1..10; null clears the score, as 0 does in the app.
            if (score != null) body["rating"] = score.takeIf { it > 0 }?.let { (it / 10.0).roundToInt().coerceIn(1, 10) }
            writeLibraryEntry(hid, body)
        } ?: false
    }

    /** PATCH for an entry already followed; PUT adds it (status is required then). */
    private suspend fun writeLibraryEntry(hid: String, fields: Map<String, Any?>): Boolean {
        val body = ani.dantotsu.connections.ServiceWrites.jsonBody(fields)
        val path = "${Comick.resource}/me/library/$hid"
        suspend fun send(put: Boolean): NiceResponse {
            val headers = getAuthHeaders() + ("Content-Type" to "application/json")
            return if (put) client.put(path, headers = headers, json = body)
            else client.patch(path, headers = headers, json = body)
        }
        return try {
            var res = send(put = false)
            if (res.code == 401 && Comick.refreshToken() != null) res = send(put = false)
            if (res.code == 404) res = send(put = true)
            res.code in 200..299
        } catch (e: Exception) {
            Logger.log("Comick write error: ${e.message}")
            false
        }
    }

    suspend fun deleteList(media: Media): Boolean {
        if (Comick.token == null) return false
        val hid = findComickHid(media) ?: return false
        return tryWithSuspend(false) {
            val path = "${Comick.resource}/me/library/$hid"
            var res = client.delete(path, headers = getAuthHeaders())
            if (res.code == 401 && Comick.refreshToken() != null) {
                res = client.delete(path, headers = getAuthHeaders())
            }
            res.code in 200..299
        } ?: false
    }

    suspend fun mediaDetails(media: Media): Media {
        val hid = findComickHid(media) ?: return media
        val mediaType = if (media.anime != null) ANIME else MANGA

        var target = media
        tryWithSuspend {
            val res = client.get("${Comick.apiHost}/v1.0/comic/$hid/?media_type=$mediaType")
            if (res.code !in 200..299) return@tryWithSuspend
            val root = parse(res.text) as? JsonObject ?: return@tryWithSuspend
            val comic = root["comic"] as? JsonObject ?: return@tryWithSuspend
            target = withComicBasics(target, mapTitle(comic, hid, fallbackType = mediaType))
            val genres = (comic["md_comic_md_genres"] as? JsonArray)?.mapNotNull { g ->
                ((g as? JsonObject)?.get("md_genres") as? JsonObject)?.str("name")
            }
            if (!genres.isNullOrEmpty()) target.genres = ArrayList(genres.distinct())
            applyPeople(target, root)
            applyRelated(target, comic, mediaType)
            val links = externalLinks(comic["links"] as? JsonObject, mediaType, comic.str("slug") ?: hid)
            if (links.isNotEmpty()) target.externalLinks = links
        }
        if (Comick.token != null) applyLibraryState(target, hid)
        return target
    }

    /** [target] with the title, ids, cover, status, score, description and counts Comick has. */
    private fun withComicBasics(target: Media, mapped: Media): Media {
        val out = target.copy(
            name = mapped.name ?: target.name,
            nameRomaji = mapped.nameRomaji.ifBlank { target.nameRomaji },
            userPreferredName = mapped.userPreferredName,
            idAnilist = mapped.idAnilist ?: target.idAnilist,
            idMAL = mapped.idMAL ?: target.idMAL,
        )
        out.cover = mapped.cover ?: out.cover
        out.status = mapped.status ?: out.status
        out.meanScore = mapped.meanScore ?: out.meanScore
        out.description = mapped.description ?: out.description
        out.format = mapped.format ?: out.format
        out.countryOfOrigin = mapped.countryOfOrigin ?: out.countryOfOrigin
        out.shareLink = mapped.shareLink ?: out.shareLink
        if (mapped.synonyms.isNotEmpty()) out.synonyms = mapped.synonyms
        out.manga?.totalChapters = mapped.manga?.totalChapters ?: out.manga?.totalChapters
        out.anime?.totalEpisodes = mapped.anime?.totalEpisodes ?: out.anime?.totalEpisodes
        return out
    }

    /** The first author, and every author and artist as staff; each opens its Comick page by slug. */
    private fun applyPeople(target: Media, root: JsonObject) {
        val firstAuthor = (root["authors"] as? JsonArray)?.firstOrNull() as? JsonObject
        val authorName = firstAuthor?.str("name")
        if (!authorName.isNullOrBlank()) {
            val author = Author(id = 0, name = authorName, image = null, role = "Author", slug = firstAuthor.str("slug"))
            target.manga?.author = author
            target.anime?.author = author
        }
        val staff = arrayListOf<Author>()
        for ((key, role) in listOf("authors" to "Story", "artists" to "Art")) {
            (root[key] as? JsonArray)?.forEach { elem ->
                val obj = elem as? JsonObject ?: return@forEach
                val name = obj.str("name") ?: return@forEach
                val existing = staff.firstOrNull { it.name == name }
                if (existing != null) existing.role = "Story & Art"
                else staff.add(Author(id = 0, name = name, image = null, role = role, slug = obj.str("slug")))
            }
        }
        if (staff.isNotEmpty()) target.staff = staff
    }

    /** Related titles (adaptations, spin-offs, alternate versions) and recommendations. */
    private fun applyRelated(target: Media, comic: JsonObject, mediaType: String) {
        val allowAdult = PrefManager.getVal<Boolean>(PrefName.AdultOnly)
        val relations = (comic["relate_from"] as? JsonArray)?.mapNotNull { elem ->
            val rel = elem as? JsonObject ?: return@mapNotNull null
            val obj = rel["relate_to"] as? JsonObject ?: return@mapNotNull null
            val relHid = obj.str("hid") ?: return@mapNotNull null
            mapTitle(obj, relHid, fallbackType = obj.str("media_type") ?: MANGA).apply {
                relation = (rel["md_relates"] as? JsonObject)?.str("name")
            }
        }?.filter { allowAdult || !it.isAdult }
        if (!relations.isNullOrEmpty()) {
            target.relations = ArrayList(relations)
            relations.firstOrNull { it.relation.equals("Prequel", true) }?.let { target.prequel = it }
            relations.firstOrNull { it.relation.equals("Sequel", true) }?.let { target.sequel = it }
        }
        val recs = (comic["recommendations"] as? JsonArray)?.mapNotNull { elem ->
            val obj = (elem as? JsonObject)?.get("relates") as? JsonObject ?: return@mapNotNull null
            val recHid = obj.str("hid") ?: return@mapNotNull null
            mapTitle(obj, recHid, fallbackType = mediaType)
        }
        if (!recs.isNullOrEmpty()) target.recommendations = ArrayList(recs)
    }

    /** The signed-in user's library entry; a 404 means the title is not on their list. */
    private suspend fun applyLibraryState(target: Media, hid: String) {
        tryWithSuspend {
            val res = authedGet("${Comick.resource}/me/library/$hid")
            if (res.code in 200..299) {
                val entry = (parse(res.text) as? JsonObject)?.get("data") as? JsonObject
                if (entry != null) applyLibraryFields(target, entry)
            } else if (res.code == 404) {
                target.userStatus = null
                target.userProgress = null
                target.userProgressVolumes = null
                target.userScore = 0
            }
        }
    }

    /**
     * Comick's `links` object: tracker ids under short keys, plus store and raw links. Turns the ones
     * with a known address into external links, Comick's own page first.
     */
    private fun externalLinks(links: JsonObject?, mediaType: String, slug: String): ArrayList<MediaExternalLink> {
        val out = arrayListOf(link("Comick", "https://comick.dev/${if (mediaType == ANIME) "anime" else "comic"}/$slug"))
        if (links == null) return out
        val path = if (mediaType == ANIME) "anime" else "manga"
        val known = listOf(
            Triple("al", "AniList") { id: String -> "https://anilist.co/$path/$id" },
            Triple("mal", "MyAnimeList") { id: String -> "https://myanimelist.net/$path/$id" },
            Triple("mb", "MangaBaka") { id: String -> "https://mangabaka.org/$id" },
            Triple("mu", "MangaUpdates") { id: String -> "https://www.mangaupdates.com/series/$id" },
            Triple("kt", "Kitsu") { id: String -> "https://kitsu.app/$path/$id" },
            Triple("ap", "Anime-Planet") { id: String -> "https://www.anime-planet.com/$path/$id" },
            Triple("nu", "Novel Updates") { id: String -> "https://www.novelupdates.com/series/$id" },
            Triple("bw", "BookWalker") { id: String -> if (id.startsWith("http")) id else "https://bookwalker.jp/$id" },
            Triple("amz", "Amazon") { id: String -> id },
            Triple("ebj", "eBookJapan") { id: String -> id },
            Triple("cdj", "CDJapan") { id: String -> id },
            Triple("raw", "Raw") { id: String -> id },
            Triple("engtl", "Official English") { id: String -> id },
        )
        for ((key, site, url) in known) {
            val value = links.str(key)?.takeIf { it.isNotBlank() } ?: continue
            val address = url(value)
            if (address.startsWith("http")) out.add(link(site, address))
        }
        return out
    }

    private fun link(site: String, url: String) = MediaExternalLink(
        id = null, url = url, site = site, siteId = null, type = null,
        language = null, color = null, icon = null, notes = null,
    )

    /**
     * Comick's airing schedule for the current season, as (air time in ms, anime) pairs from a day
     * ago to a week ahead. Each show airs weekly from its last known broadcast; the episode number
     * comes from its last aired episode when Comick has one.
     */
    suspend fun getAnimeSchedule(): List<Pair<Long, Media>> = tryWithSuspend {
        val res = client.get("${Comick.apiHost}/anime/schedule")
        if (res.code !in 200..299) return@tryWithSuspend null
        val entries = (parse(res.text) as? JsonObject)?.get("entries") as? JsonArray ?: return@tryWithSuspend null
        val allowAdult = PrefManager.getVal<Boolean>(PrefName.AdultOnly)
        val now = System.currentTimeMillis()
        val from = now - DAY_MS
        val to = now + 7 * DAY_MS
        val out = mutableListOf<Pair<Long, Media>>()
        for (elem in entries) {
            val obj = elem as? JsonObject ?: continue
            val hid = obj.str("hid") ?: continue
            val schedule = obj["schedule"] as? JsonObject ?: continue
            val base = parseInstant(schedule.str("occurrenceAt")) ?: continue
            val media = mapTitle(obj, hid, fallbackType = ANIME)
            if (!allowAdult && media.isAdult) continue
            val total = (obj["anime_profiles"] as? JsonObject)?.get("episodes")?.jsonPrimitive?.intOrNull
            val lastAired = (obj["schedule_episodes"] as? JsonArray)
                ?.mapNotNull { e ->
                    val o = e as? JsonObject ?: return@mapNotNull null
                    val n = o["episode_number"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                    val at = parseInstant(o.str("aired_at")) ?: return@mapNotNull null
                    n to at
                }
                ?.maxByOrNull { it.first }
            // Every weekly slot that falls in the window.
            var t = base + Math.floorDiv(from - base, WEEK_MS) * WEEK_MS
            while (t < to) {
                if (t >= from) {
                    val episode = lastAired?.let { (n, at) ->
                        (n + ((t - at).toDouble() / WEEK_MS).roundToInt()).coerceAtLeast(1)
                    }
                    if (episode == null || total == null || episode <= total) {
                        val copy = media.copy().apply { relation = episode?.toString() }
                        out.add(t to copy)
                    }
                }
                t += WEEK_MS
            }
        }
        out
    } ?: emptyList()

    private fun parseInstant(raw: String?): Long? =
        raw?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString || it.contentOrNull != null }?.contentOrNull

    private fun JsonObject.bool(key: String): Boolean =
        (this[key] as? JsonPrimitive)?.booleanOrNull == true

    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.toIntOrNull() }

    /** Comick sends some numbers as strings ("8.25"). */
    private fun JsonObject.num(key: String): Double? {
        val p = this[key] as? JsonPrimitive ?: return null
        return p.doubleOrNull ?: p.contentOrNull?.toDoubleOrNull()
    }

    companion object {
        const val MANGA = "manga"
        const val ANIME = "anime"
        private const val DAY_MS = 24 * 60 * 60 * 1000L
        private const val WEEK_MS = 7 * DAY_MS

        /**
         * A stable negative id for a Comick HID, kept below -2^30 so it can never clash with a
         * MangaBaka id (`-seriesId`) or an AniList / MAL id.
         */
        fun mediaIdFor(hid: String): Int = -(0x40000000 or (hid.hashCode() and 0x3FFFFFFF))

        fun hidKey(id: Int) = "comick_hid_$id"

        /** The id Comick titles without an AniList mapping had before ids moved to [mediaIdFor]. */
        fun legacyIdFor(hid: String): Int = -(hid.hashCode().and(0x7FFFFFFF).coerceAtLeast(1))

        private const val TOP_TTL_MS = 5 * 60 * 1000L
    }
}
