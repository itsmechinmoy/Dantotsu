package ani.dantotsu.profile.service

import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.connections.comick.Comick
import ani.dantotsu.connections.comick.ComickQueries
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.time.LocalDate
import java.util.Locale

/** One figure on a stats card, such as "Chapters read" / "1,535". */
data class ProfileStat(val label: String, val value: String)

/** One slice of the status bar on a stats card. [color] is ARGB. */
data class StatusSlice(val label: String, val count: Int, val color: Long)

/** A stats card: a title, its figures and how the list splits by status. */
data class ProfileStatGroup(val title: String, val stats: List<ProfileStat>, val statuses: List<StatusSlice>)

/** A media row; [stackId] makes its title open that MangaBaka stack (a profile's featured stack). */
data class ProfileRow(val title: String, val media: List<Media>, val stackId: Long? = null)

/** One counter under the header. [anime] says which list it opens; null opens nothing. */
data class ProfileCounter(val label: String, val count: Int, val anime: Boolean?)

/**
 * A profile for a service that is not AniList, built from what that service offers:
 * MAL through its API and Jikan, MangaBaka through its public profile and blocks, and Comick
 * from the user's library (Comick has no profile endpoint).
 */
data class ServiceProfile(
    val service: MediaServiceType,
    val name: String,
    val avatar: String?,
    val banner: String?,
    val bio: String?,
    val webUrl: String?,
    val counters: List<ProfileCounter>,
    val groups: List<ProfileStatGroup>,
    val heatmap: Map<LocalDate, Int>,
    val rows: List<ProfileRow>,
    /** MangaBaka: the user's public stacks, and the handle that lists all of them. */
    val stacks: List<ani.dantotsu.connections.mangabaka.MangaBakaStack> = emptyList(),
    val stacksUser: String? = null,
    /** MangaBaka: the profile's text blocks, as title and body. */
    val texts: List<Pair<String, String>> = emptyList(),
    /** Whether this is the signed-in user's own profile (their lists open from the counters). */
    val isSelf: Boolean = true,
    /** MangaBaka: the handle whose reading activity the Activity link opens. */
    val activityUser: String? = null,
)

object ServiceProfiles {

    // The colours AniList's stats use for each status, so every profile reads the same way.
    private const val CURRENT = 0xFF68D639
    private const val PLANNING = 0xFF02A9FF
    private const val COMPLETED = 0xFF9256F3
    private const val PAUSED = 0xFFF779A4
    private const val DROPPED = 0xFFE85D75
    private const val REPEATING = 0xFFE8B34E

    /** The profile of [username], or of the signed-in user when it is null. */
    suspend fun load(service: MediaServiceType, username: String? = null): ServiceProfile? = when (service) {
        MediaServiceType.MAL -> loadMal(username)
        MediaServiceType.MANGABAKA -> loadMangaBaka(username)
        MediaServiceType.COMICK -> loadComick()
        MediaServiceType.ANILIST, MediaServiceType.EXTENSIONS -> null
    }

    // ---- MyAnimeList ----

    private suspend fun loadMal(username: String?): ServiceProfile? {
        val isSelf = username == null || username.equals(MAL.username, ignoreCase = true)
        val name = username ?: MAL.username ?: return null
        val full = MAL.jikan.getUserFull(name)
        // Another user's profile has nothing to show without Jikan.
        if (full == null && !isSelf) return null
        val stats = full?.obj("statistics")
        val anime = stats?.obj("anime")
        val manga = stats?.obj("manga")
        // MAL's own API only has the signed-in user's anime statistics; it fills in when Jikan is down.
        val official = if (anime == null && isSelf) MAL.query.getAnimeStatistics() else null

        val groups = mutableListOf<ProfileStatGroup>()
        if (anime != null) {
            groups += ProfileStatGroup(
                "Anime",
                listOfNotNull(
                    stat("Total", anime.int("total_entries")),
                    stat("Episodes watched", anime.int("episodes_watched")),
                    anime.num("days_watched")?.let { ProfileStat("Days watched", oneDecimal(it)) },
                    anime.num("mean_score")?.takeIf { it > 0 }?.let { ProfileStat("Mean score", oneDecimal(it)) },
                    stat("Rewatched", anime.int("rewatched")),
                ),
                slices(
                    "Watching" to anime.int("watching"), "Completed" to anime.int("completed"),
                    "On hold" to anime.int("on_hold"), "Dropped" to anime.int("dropped"),
                    "Plan to watch" to anime.int("plan_to_watch"),
                ),
            )
        } else if (official != null) {
            groups += ProfileStatGroup(
                "Anime",
                listOfNotNull(
                    stat("Total", official.int("num_items")),
                    stat("Episodes watched", official.int("num_episodes")),
                    official.num("num_days")?.let { ProfileStat("Days watched", oneDecimal(it)) },
                    official.num("mean_score")?.takeIf { it > 0 }?.let { ProfileStat("Mean score", oneDecimal(it)) },
                    stat("Rewatched", official.int("num_times_rewatched")),
                ),
                slices(
                    "Watching" to official.int("num_items_watching"), "Completed" to official.int("num_items_completed"),
                    "On hold" to official.int("num_items_on_hold"), "Dropped" to official.int("num_items_dropped"),
                    "Plan to watch" to official.int("num_items_plan_to_watch"),
                ),
            )
        }
        if (manga != null) {
            groups += ProfileStatGroup(
                "Manga",
                listOfNotNull(
                    stat("Total", manga.int("total_entries")),
                    stat("Chapters read", manga.int("chapters_read")),
                    stat("Volumes read", manga.int("volumes_read")),
                    manga.num("days_read")?.let { ProfileStat("Days read", oneDecimal(it)) },
                    manga.num("mean_score")?.takeIf { it > 0 }?.let { ProfileStat("Mean score", oneDecimal(it)) },
                    stat("Reread", manga.int("reread")),
                ),
                slices(
                    "Reading" to manga.int("reading"), "Completed" to manga.int("completed"),
                    "On hold" to manga.int("on_hold"), "Dropped" to manga.int("dropped"),
                    "Plan to read" to manga.int("plan_to_read"),
                ),
            )
        }

        val favourites = full?.obj("favorites")
        val rows = listOfNotNull(
            malFavourites("Favourite Anime", favourites?.get("anime") as? JsonArray, anime = true),
            malFavourites("Favourite Manga", favourites?.get("manga") as? JsonArray, anime = false),
        )
        val avatar = full?.obj("images")?.obj("jpg")?.str("image_url") ?: MAL.avatar.takeIf { isSelf }
        return ServiceProfile(
            service = MediaServiceType.MAL,
            isSelf = isSelf,
            name = full?.str("username") ?: name,
            avatar = avatar,
            banner = rows.firstOrNull()?.media?.firstOrNull()?.cover ?: avatar,
            bio = full?.str("about")?.let(::stripHtml)?.takeIf { it.isNotBlank() },
            webUrl = "https://myanimelist.net/profile/$name",
            counters = listOf(
                ProfileCounter("Anime", anime?.int("total_entries") ?: official?.int("num_items") ?: 0, true),
                ProfileCounter("Manga", manga?.int("total_entries") ?: 0, false),
                ProfileCounter("Episodes", anime?.int("episodes_watched") ?: official?.int("num_episodes") ?: 0, null),
                ProfileCounter("Chapters", manga?.int("chapters_read") ?: 0, null),
            ),
            groups = groups,
            heatmap = emptyMap(),
            rows = rows,
        )
    }

    private fun malFavourites(title: String, arr: JsonArray?, anime: Boolean): ProfileRow? {
        val media = arr?.mapNotNull { elem ->
            val o = elem as? JsonObject ?: return@mapNotNull null
            val id = o.int("mal_id") ?: return@mapNotNull null
            val name = o.str("title") ?: return@mapNotNull null
            Media(
                id = id, idMAL = id, origin = MediaServiceType.MAL.id,
                name = name, nameRomaji = name, userPreferredName = name,
                cover = o.obj("images")?.obj("jpg")?.let { it.str("large_image_url") ?: it.str("image_url") },
                isAdult = false,
                anime = if (anime) Anime() else null,
                manga = if (anime) null else Manga(),
            )
        }.orEmpty()
        return if (media.isEmpty()) null else ProfileRow(title, media)
    }

    // ---- MangaBaka ----

    private suspend fun loadMangaBaka(other: String?): ServiceProfile? {
        val me = if (MangaBaka.token != null) MangaBaka.query.getMyUsername() ?: MangaBaka.username else null
        val isSelf = other == null || other.equals(me, ignoreCase = true)
        val username = other ?: me ?: return null
        val data = MangaBaka.query.getPublicProfile(username)
        if (data == null && !isSelf) return null
        val user = data?.obj("user")
        val profile = data?.obj("profile")

        // The user's own library gives the status split, which the profile blocks do not.
        val all = if (isSelf) MangaBaka.query.getUserLibrary().values.flatten() else emptyList()

        val blocks = MangaBakaBlocks(PrefManager.getVal(PrefName.AdultOnly))
        (data?.get("blocks") as? JsonArray)?.forEach { (it as? JsonObject)?.let { b -> blocks.read(b) } }
        val ov = blocks.overview
        val groups = listOf(mangaBakaStats(ov, all, isSelf))

        val name = user?.str("display_name") ?: user?.str("username") ?: username
        val avatar = user?.str("avatar_url") ?: MangaBaka.avatar.takeIf { isSelf }
        val banner = profile?.obj("banner")?.let { it.str("cropped_url") ?: it.str("url") }
        return ServiceProfile(
            service = MediaServiceType.MANGABAKA,
            name = name,
            avatar = avatar,
            banner = banner ?: avatar,
            bio = profile?.str("bio")?.takeIf { it.isNotBlank() },
            webUrl = "https://mangabaka.org/u/$username",
            counters = listOf(
                // MangaBaka's library holds manga, manhwa, manhua and novels alike.
                ProfileCounter("Series", ov?.int("total_series") ?: all.size, false),
                ProfileCounter("Chapters", ov?.num("total_chapters_read")?.toInt() ?: all.sumOf { it.userProgress ?: 0 }, null),
            ) + listOfNotNull(
                ProfileCounter("Completed", all.count { it.userStatus == "COMPLETED" }, null).takeIf { isSelf },
            ),
            groups = groups,
            heatmap = blocks.heatmap,
            rows = blocks.rows,
            stacks = MangaBaka.stacks.forUser(username).stacks,
            stacksUser = username,
            texts = blocks.texts,
            isSelf = isSelf,
            activityUser = username,
        )
    }

    private fun mangaBakaStats(ov: JsonObject?, all: List<Media>, isSelf: Boolean) = ProfileStatGroup(
        "Library",
        listOfNotNull(
            stat("Total", ov?.int("total_series") ?: all.size),
        ) + typeCounts(all) + listOfNotNull(
            // Chapters and volumes read are decimals in the API (half chapters count).
            stat("Chapters read", ov?.num("total_chapters_read")?.toInt() ?: all.sumOf { it.userProgress ?: 0 }),
            stat("Volumes read", ov?.num("total_volumes_read")?.toInt()),
            stat("Rereads", ov?.int("total_rereads")),
            (ov?.num("mean_score") ?: meanScore(all))?.takeIf { it > 0 }
                ?.let { ProfileStat("Mean score", oneDecimal(it / 10.0)) },
            ov?.num("completion_rate")?.let { ProfileStat("Completion rate", "${it.toInt()}%") },
            stat("Days on MangaBaka", ov?.int("library_age_days")),
        ),
        if (isSelf) statusSlices(all) else emptyList(),
    )

    /** How many of the user's own titles are of each type (manga, manhwa, novel...), most first. */
    private fun typeCounts(all: List<Media>): List<ProfileStat> =
        all.groupingBy { it.format?.lowercase() ?: "other" }.eachCount()
            .entries.sortedByDescending { it.value }
            .map { (type, n) ->
                val label = when (type) {
                    "oel" -> "OEL"
                    "novel" -> "Novels"
                    else -> type.replaceFirstChar(Char::titlecase)
                }
                ProfileStat(label, "%,d".format(n))
            }

    /** What a MangaBaka profile's blocks hold, read block by block. */
    private class MangaBakaBlocks(private val allowAdult: Boolean) {
        val texts = mutableListOf<Pair<String, String>>()
        val rows = mutableListOf<ProfileRow>()
        val heatmap = mutableMapOf<LocalDate, Int>()
        var overview: JsonObject? = null

        suspend fun read(block: JsonObject) {
            val blockData = block.obj("data") ?: return
            when (block.str("key")) {
                // A split lays two blocks side by side; read each column as its own block.
                "split" -> (blockData["columns"] as? JsonArray)?.forEach { (it as? JsonObject)?.let { c -> read(c) } }
                "stats_overview" -> overview = blockData
                "activity_heatmap" -> readHeatmap(blockData)
                "library_row" -> readLibraryRow(block, blockData)
                // A stack the user features on their profile.
                "stack" -> readStack(block, blockData)
                "text" -> {
                    val config = block.obj("config")
                    val body = config?.str("body")?.takeIf { it.isNotBlank() }
                    if (body != null) texts += (config.str("title") ?: "") to body
                }
                "activity_feed" -> {
                    val media = seriesIn(blockData["cards"] as? JsonArray).distinctBy { it.id }
                    if (media.isNotEmpty()) rows += ProfileRow("Recent Activity", media)
                }
            }
        }

        private fun readHeatmap(blockData: JsonObject) {
            (blockData["days"] as? JsonArray)?.forEach { day ->
                val o = day as? JsonObject ?: return@forEach
                val date = runCatching { LocalDate.parse(o.str("date")) }.getOrNull() ?: return@forEach
                heatmap[date] = o.int("count") ?: 0
            }
        }

        private suspend fun readLibraryRow(block: JsonObject, blockData: JsonObject) {
            val config = block.obj("config")
            val title = config?.str("title") ?: when (config?.str("sort_by")) {
                "my_rating_desc" -> "Top Rated"
                "updated_at_desc" -> "Recently Updated"
                "created_at_desc" -> "Recently Added"
                else -> "Library"
            }
            val media = (blockData["entries"] as? JsonArray)?.mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                val series = o.obj("series") ?: return@mapNotNull null
                MangaBaka.query.mapProfileSeries(series, o.obj("entry"))
            }.orEmpty().filter { allowAdult || !it.isAdult }
            if (media.isNotEmpty()) rows += ProfileRow(title, media)
        }

        private suspend fun readStack(block: JsonObject, blockData: JsonObject) {
            val stack = blockData.obj("stack")
            val media = seriesIn(blockData["entries"] as? JsonArray)
            val title = block.obj("config")?.str("title")?.takeIf { it.isNotBlank() } ?: stack?.str("title") ?: "Stack"
            if (media.isNotEmpty()) rows += ProfileRow(title, media, stackId = stack?.long("id"))
        }

        /** The `series` of each item, adult ones dropped when hidden. */
        private suspend fun seriesIn(items: JsonArray?): List<Media> = items?.mapNotNull { e ->
            val series = (e as? JsonObject)?.obj("series") ?: return@mapNotNull null
            MangaBaka.query.mapProfileSeries(series)
        }.orEmpty().filter { allowAdult || !it.isAdult }
    }

    // ---- Comick ----

    /** Comick has no profile endpoint: everything here comes from the user's own library. */
    private suspend fun loadComick(): ServiceProfile? {
        if (Comick.token == null) return null
        val manga = Comick.query.getUserLibrary(ComickQueries.MANGA).values.flatten().distinctBy { it.id }
        val anime = Comick.query.getUserLibrary(ComickQueries.ANIME).values.flatten().distinctBy { it.id }

        val groups = mutableListOf<ProfileStatGroup>()
        if (manga.isNotEmpty()) groups += ProfileStatGroup(
            "Manga",
            listOfNotNull(
                stat("Total", manga.size),
                stat("Chapters read", manga.sumOf { it.userProgress ?: 0 }),
                meanScore(manga)?.let { ProfileStat("Mean score", oneDecimal(it / 10.0)) },
            ),
            statusSlices(manga),
        )
        if (anime.isNotEmpty()) groups += ProfileStatGroup(
            "Anime",
            listOfNotNull(
                stat("Total", anime.size),
                stat("Episodes watched", anime.sumOf { it.userProgress ?: 0 }),
                meanScore(anime)?.let { ProfileStat("Mean score", oneDecimal(it / 10.0)) },
            ),
            statusSlices(anime),
        )

        val rows = listOf(
            ProfileRow("Reading", manga.filter { it.userStatus == "CURRENT" }.take(30)),
            ProfileRow("Watching", anime.filter { it.userStatus == "CURRENT" }.take(30)),
            ProfileRow("Top Rated", (manga + anime).filter { it.userScore > 0 }.sortedByDescending { it.userScore }.take(30)),
        ).filter { it.media.isNotEmpty() }

        val name = Comick.username ?: return null
        return ServiceProfile(
            service = MediaServiceType.COMICK,
            name = name,
            avatar = Comick.avatar,
            banner = rows.firstOrNull()?.media?.firstOrNull()?.cover ?: Comick.avatar,
            bio = null,
            webUrl = null,
            counters = listOf(
                ProfileCounter("Manga", manga.size, false),
                ProfileCounter("Anime", anime.size, true),
                ProfileCounter("Chapters", manga.sumOf { it.userProgress ?: 0 }, null),
                ProfileCounter("Episodes", anime.sumOf { it.userProgress ?: 0 }, null),
            ),
            groups = groups,
            heatmap = emptyMap(),
            rows = rows,
        )
    }

    // ---- helpers ----

    private fun statusSlices(list: List<Media>): List<StatusSlice> = listOf(
        StatusSlice("Current", list.count { it.userStatus == "CURRENT" }, CURRENT),
        StatusSlice("Repeating", list.count { it.userStatus == "REPEATING" }, REPEATING),
        StatusSlice("Completed", list.count { it.userStatus == "COMPLETED" }, COMPLETED),
        StatusSlice("Paused", list.count { it.userStatus == "PAUSED" }, PAUSED),
        StatusSlice("Dropped", list.count { it.userStatus == "DROPPED" }, DROPPED),
        StatusSlice("Planning", list.count { it.userStatus == "PLANNING" }, PLANNING),
    ).filter { it.count > 0 }

    private fun slices(vararg pairs: Pair<String, Int?>): List<StatusSlice> {
        val colours = listOf(CURRENT, COMPLETED, PAUSED, DROPPED, PLANNING)
        return pairs.mapIndexedNotNull { i, (label, count) ->
            count?.takeIf { it > 0 }?.let { StatusSlice(label, it, colours[i % colours.size]) }
        }
    }

    /** Mean of the scores the user gave, on the app's 0..100 scale, or null when none. */
    private fun meanScore(list: List<Media>): Double? =
        list.map { it.userScore }.filter { it > 0 }.takeIf { it.isNotEmpty() }?.average()

    private fun stat(label: String, value: Int?): ProfileStat? =
        value?.let { ProfileStat(label, String.format(Locale.getDefault(), "%,d", it)) }

    private fun oneDecimal(v: Double) = String.format(Locale.getDefault(), "%.1f", v)

    private fun stripHtml(html: String): String =
        androidx.core.text.HtmlCompat.fromHtml(html, androidx.core.text.HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim()

    private fun JsonObject.obj(key: String) = this[key] as? JsonObject
    private fun JsonObject.str(key: String) =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.int(key: String) =
        (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.toInt() }
    private fun JsonObject.long(key: String) = (this[key] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.num(key: String) = (this[key] as? JsonPrimitive)?.doubleOrNull
}
