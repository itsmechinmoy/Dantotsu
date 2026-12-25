package ani.dantotsu.connections.anilist

import android.content.Context
import ani.dantotsu.client
import ani.dantotsu.connections.anilist.api.FuzzyDate
import ani.dantotsu.currContext
import ani.dantotsu.media.Media
import ani.dantotsu.connections.mapping.IdMapper
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.util.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Offline / rate-limit fallback client that queries the static JSON index hosted on GitHub's raw CDN:
 * https://github.com/itsmechinmoy/dartotsu-media-index
 *
 * Provides media metadata lookup and title search when AniList GraphQL is unreachable or rate-limited.
 */
object MediaIndexClient {
    private const val BASE_URL =
        "https://raw.githubusercontent.com/itsmechinmoy/dartotsu-media-index/main"
    private const val SHARD_SIZE = 5000
    private const val MAX_SEARCH_CANDIDATES = 300
    private const val MAX_CACHE_AGE_MS = 7 * 24 * 60 * 60 * 1000L // 7 days
    private const val CACHE_TIME_MINUTES = (MAX_CACHE_AGE_MS / 60000L).toInt()

    data class IndexSearchFilter(
        val isAdult: Boolean = false,
        val adultOnly: Boolean = false,
        val genres: List<String>? = null,
        val excludedGenres: List<String>? = null,
        val format: String? = null,
        val status: String? = null,
        val countryOfOrigin: String? = null,
        val startYear: Int? = null,
    )

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Serializable
    private data class IndexTitleEntry(
        val id: Int = 0,
        val romaji: String? = null,
        val english: String? = null,
        val native: String? = null,
    )

    private val shardCache = ConcurrentHashMap<String, List<JsonObject>>()
    private val titleCache = ConcurrentHashMap<String, List<IndexTitleEntry>>()

    private fun getCacheDir(context: Context): File {
        return File(context.cacheDir, "media_index").apply { if (!exists()) mkdirs() }
    }

    fun hasCachedData(context: Context): Boolean {
        val dir = File(context.cacheDir, "media_index")
        return dir.isDirectory && dir.listFiles()?.isNotEmpty() == true
    }

    /**
     * Fetch media metadata by AniList ID from the static index shards.
     */
    suspend fun getMedia(id: Int, isAnime: Boolean? = null, context: Context? = currContext()): Media? =
        withContext(Dispatchers.IO) {
            val ctx = context ?: return@withContext null
            if (isAnime != null) {
                findInShard(ctx, id, if (isAnime) "anime" else "manga")
            } else {
                // Unknown type: probe anime shard first, then manga
                findInShard(ctx, id, "anime") ?: findInShard(ctx, id, "manga")
            }
        }

    /**
     * Fetch multiple media entries by IDs in batch.
     */
    suspend fun getMediaList(ids: List<Int>, context: Context? = currContext()): List<Media> =
        withContext(Dispatchers.IO) {
            if (ids.isEmpty()) return@withContext emptyList()
            val ctx = context ?: return@withContext emptyList()

            val result = mutableListOf<Media>()
            val idsByShard = ids.groupBy { it / SHARD_SIZE }

            for ((shardIdx, shardIds) in idsByShard) {
                val shardStr = String.format("%04d", shardIdx)
                val targetIds = shardIds.toSet()

                // Check anime
                val animeRecords = loadShard(ctx, "anime", shardStr)
                result.addAll(extractMatchingRecords(animeRecords, targetIds, isAnime = true))

                // Check manga for remaining
                val foundIds = result.map { it.id }.toSet()
                val remainingIds = targetIds.filterNot { foundIds.contains(it) }.toSet()
                if (remainingIds.isNotEmpty()) {
                    val mangaRecords = loadShard(ctx, "manga", shardStr)
                    result.addAll(extractMatchingRecords(mangaRecords, remainingIds, isAnime = false))
                }
            }
            result
        }

    private fun extractMatchingRecords(
        records: List<JsonObject>,
        targetIds: Set<Int>,
        isAnime: Boolean
    ): List<Media> {
        val result = mutableListOf<Media>()
        for (rec in records) {
            val rId = rec.int("id")
            if (rId != null && targetIds.contains(rId)) {
                result.add(parseMedia(rec, isAnime = isAnime))
            }
        }
        return result
    }

    private fun matchRank(entry: IndexTitleEntry, lower: String): Int {
        val titles = listOfNotNull(
            entry.english?.trim()?.lowercase(),
            entry.romaji?.trim()?.lowercase(),
            entry.native?.trim()?.lowercase(),
        )
        return when {
            titles.any { it == lower } -> 0
            titles.any { it.startsWith(lower) } -> 1
            titles.any { it.contains(lower) } -> 2
            else -> Int.MAX_VALUE
        }
    }

    /**
     * Offline title search against the flat search index, filtered by adult flag and supported metadata fields.
     */
    suspend fun searchByTitle(
        query: String,
        isAnime: Boolean,
        limit: Int = 30,
        filter: IndexSearchFilter = IndexSearchFilter(),
        context: Context? = currContext()
    ): List<Media> = withContext(Dispatchers.IO) {
        if (query.isBlank() || limit <= 0) return@withContext emptyList()
        val ctx = context ?: return@withContext emptyList()
        val sub = if (isAnime) "anime" else "manga"

        val titles = loadTitles(ctx, sub)
        val lower = query.trim().lowercase()

        val candidateIds = titles.asSequence()
            .mapNotNull { entry ->
                val rank = matchRank(entry, lower)
                if (rank != Int.MAX_VALUE && entry.id > 0) rank to entry.id else null
            }
            .sortedWith(compareBy({ it.first }, { it.second }))
            .map { it.second }
            .distinct()
            .take(MAX_SEARCH_CANDIDATES)
            .toList()

        if (candidateIds.isEmpty()) return@withContext emptyList()
        collectFilteredMatches(ctx, sub, isAnime, candidateIds, limit, filter)
    }

    private suspend fun collectFilteredMatches(
        ctx: Context,
        sub: String,
        isAnime: Boolean,
        candidateIds: List<Int>,
        limit: Int,
        filter: IndexSearchFilter,
    ): List<Media> {
        val results = ArrayList<Media>(limit)
        val batchSize = (limit * 2).coerceAtLeast(40)
        for (batch in candidateIds.chunked(batchSize)) {
            val byShard = loadShardsForIds(ctx, sub, batch)
            for (id in batch) {
                val json = byShard[id] ?: continue
                if (matchesFilter(json, filter)) {
                    results.add(parseMedia(json, isAnime = isAnime))
                    if (results.size >= limit) return results
                }
            }
        }
        return results
    }

    private suspend fun loadShardsForIds(
        ctx: Context,
        sub: String,
        ids: List<Int>,
    ): Map<Int, JsonObject> {
        val byShard = ids.groupBy { it / SHARD_SIZE }
        val result = HashMap<Int, JsonObject>(ids.size)
        for ((shardIdx, shardIds) in byShard) {
            val shardStr = String.format("%04d", shardIdx)
            val targetIds = shardIds.toSet()
            for (rec in loadShard(ctx, sub, shardStr)) {
                val rId = rec.int("id") ?: continue
                if (rId in targetIds) result[rId] = rec
            }
        }
        return result
    }

    private fun matchesAdult(json: JsonObject, filter: IndexSearchFilter): Boolean {
        val targetAdult = filter.adultOnly || filter.isAdult
        val recordAdult = json.bool("isAdult") ?: false
        return recordAdult == targetAdult
    }

    private fun matchesScalarFilters(json: JsonObject, filter: IndexSearchFilter): Boolean {
        val formatMatch = filter.format == null ||
            json.str("format")?.equals(filter.format.replace(" ", "_"), ignoreCase = true) == true
        val statusMatch = filter.status == null ||
            json.str("status")?.equals(filter.status, ignoreCase = true) == true
        val countryMatch = filter.countryOfOrigin == null ||
            json.str("countryOfOrigin")?.equals(filter.countryOfOrigin, ignoreCase = true) == true
        val yearMatch = filter.startYear == null ||
            json.obj("startDate")?.int("year") == filter.startYear
        return formatMatch && statusMatch && countryMatch && yearMatch
    }

    private fun matchesGenreFilters(json: JsonObject, filter: IndexSearchFilter): Boolean {
        if (filter.genres.isNullOrEmpty() && filter.excludedGenres.isNullOrEmpty()) return true
        val recordGenres = json.arr("genres")
            ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p !is JsonNull }?.contentOrNull?.lowercase() }
            ?.toSet()
            ?: emptySet()
        val requiredOk = filter.genres.isNullOrEmpty() ||
            filter.genres.all { it.lowercase() in recordGenres }
        val excludedOk = filter.excludedGenres.isNullOrEmpty() ||
            filter.excludedGenres.none { it.replace("Not ", "").lowercase() in recordGenres }
        return requiredOk && excludedOk
    }

    private fun matchesFilter(json: JsonObject, filter: IndexSearchFilter): Boolean =
        matchesAdult(json, filter) && matchesScalarFilters(json, filter) && matchesGenreFilters(json, filter)

    private suspend fun findInShard(context: Context, id: Int, sub: String): Media? {
        val shardIndex = String.format("%04d", id / SHARD_SIZE)
        val records = loadShard(context, sub, shardIndex)
        val json = records.firstOrNull { it.int("id") == id } ?: return null
        return parseMedia(json, isAnime = sub == "anime")
    }

    private suspend fun loadShard(context: Context, sub: String, shardIndex: String): List<JsonObject> {
        val key = "$sub/$shardIndex"
        shardCache[key]?.let { return it }

        val cacheFile = File(getCacheDir(context), "$sub-$shardIndex.json")
        val isExpired = !cacheFile.exists() ||
                System.currentTimeMillis() - cacheFile.lastModified() > MAX_CACHE_AGE_MS

        if (!isExpired) {
            try {
                val cached = parseJsonArray(cacheFile.readText())
                if (cached.isNotEmpty()) {
                    shardCache[key] = cached
                    return cached
                }
            } catch (e: Exception) {
                Logger.log("MediaIndex loadShard cache error: ${e.message}")
            }
        }

        // Fetch from CDN
        try {
            val url = "$BASE_URL/data/$sub/$shardIndex.json"
            val res = client.get(url, cacheTime = CACHE_TIME_MINUTES)
            if (res.code == 200 && res.text.trimStart().startsWith("[")) {
                runCatching { cacheFile.writeText(res.text) }
                val parsed = parseJsonArray(res.text)
                if (parsed.isNotEmpty()) {
                    shardCache[key] = parsed
                    return parsed
                }
            }
        } catch (e: Exception) {
            Logger.log("MediaIndex CDN fetch failed for $key: ${e.message}")
        }

        // Fallback to expired cache file if available
        if (cacheFile.exists()) {
            try {
                val cached = parseJsonArray(cacheFile.readText())
                if (cached.isNotEmpty()) {
                    shardCache[key] = cached
                    return cached
                }
            } catch (_: Exception) {}
        }

        return emptyList()
    }

    private suspend fun loadTitles(context: Context, sub: String): List<IndexTitleEntry> {
        titleCache[sub]?.let { return it }

        val cacheFile = File(getCacheDir(context), "${sub}_titles.json")
        val isExpired = !cacheFile.exists() ||
                System.currentTimeMillis() - cacheFile.lastModified() > MAX_CACHE_AGE_MS

        if (!isExpired) {
            try {
                val cached = parseTitleEntries(cacheFile.readText())
                if (cached.isNotEmpty()) {
                    titleCache[sub] = cached
                    return cached
                }
            } catch (e: Exception) {
                Logger.log("MediaIndex loadTitles cache error: ${e.message}")
            }
        }

        // Fetch from CDN
        try {
            val url = "$BASE_URL/search/${sub}_titles.json"
            val res = client.get(url, cacheTime = CACHE_TIME_MINUTES)
            if (res.code == 200 && res.text.trimStart().startsWith("[")) {
                runCatching { cacheFile.writeText(res.text) }
                val parsed = parseTitleEntries(res.text)
                if (parsed.isNotEmpty()) {
                    titleCache[sub] = parsed
                    return parsed
                }
            }
        } catch (e: Exception) {
            Logger.log("MediaIndex CDN fetch titles failed for $sub: ${e.message}")
        }

        if (cacheFile.exists()) {
            try {
                val cached = parseTitleEntries(cacheFile.readText())
                if (cached.isNotEmpty()) {
                    titleCache[sub] = cached
                    return cached
                }
            } catch (_: Exception) {}
        }

        return emptyList()
    }

    private fun parseTitleEntries(raw: String): List<IndexTitleEntry> =
        runCatching { lenientJson.decodeFromString<List<IndexTitleEntry>>(raw) }.getOrDefault(emptyList())

    private fun parseJsonArray(raw: String): List<JsonObject> {
        return runCatching {
            lenientJson.parseToJsonElement(raw).jsonArray.mapNotNull { it as? JsonObject }
        }.getOrDefault(emptyList())
    }

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray

    private fun JsonObject.prim(key: String): JsonPrimitive? =
        (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }

    private fun JsonObject.str(key: String): String? = prim(key)?.contentOrNull

    private fun JsonObject.int(key: String): Int? = prim(key)?.intOrNull

    private fun JsonObject.bool(key: String): Boolean? = prim(key)?.booleanOrNull

    private fun parseFuzzyDate(obj: JsonObject?): FuzzyDate? {
        if (obj == null) return null
        return FuzzyDate(
            obj.int("year"),
            obj.int("month"),
            obj.int("day"),
        )
    }

    private fun parseMedia(json: JsonObject, isAnime: Boolean): Media {
        val id = json.int("id") ?: 0
        val titleObj = json.obj("title")
        val coverObj = json.obj("coverImage")
        val startObj = json.obj("startDate")
        val endObj = json.obj("endDate")
        val airingObj = json.obj("nextAiringEpisode")

        val english = titleObj?.str("english")
        val romaji = titleObj?.str("romaji").orEmpty()
        val userPreferred = titleObj?.str("userPreferred")
            ?: romaji.ifEmpty { english.orEmpty() }

        val cover = coverObj?.str("extraLarge")
            ?: coverObj?.str("large")
            ?: coverObj?.str("medium")

        val genresList = json.arr("genres")
            ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p !is JsonNull }?.contentOrNull }
            ?: emptyList()

        val episodes = json.int("episodes")
        val chapters = json.int("chapters")
        val nextEp = airingObj?.int("episode")

        return Media(
            id = id,
            idMAL = json.int("idMal"),
            name = english,
            nameRomaji = romaji,
            userPreferredName = userPreferred,
            cover = cover,
            banner = json.str("bannerImage"),
            status = json.str("status"),
            format = json.str("format"),
            isAdult = json.bool("isAdult") ?: false,
            meanScore = json.int("meanScore"),
            popularity = json.int("popularity"),
            favourites = json.int("favourites"),
            countryOfOrigin = json.str("countryOfOrigin"),
            genres = ArrayList(genresList),
            startDate = parseFuzzyDate(startObj),
            endDate = parseFuzzyDate(endObj),
            anime = if (isAnime) Anime(
                totalEpisodes = episodes,
                nextAiringEpisode = nextEp?.minus(1)
            ) else null,
            manga = if (!isAnime) Manga(
                totalChapters = chapters ?: IdMapper.getCachedChapters(id)
            ) else null,
            shareLink = "https://anilist.co/${if (isAnime) "anime" else "manga"}/$id"
        )
    }
}
