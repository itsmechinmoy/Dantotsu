package ani.dantotsu.media

import android.graphics.Bitmap
import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.connections.ServiceWrites
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.FuzzyDate
import ani.dantotsu.connections.anilist.api.MediaEdge
import ani.dantotsu.connections.anilist.api.MediaExternalLink
import ani.dantotsu.connections.anilist.api.ExternalLinkType
import ani.dantotsu.connections.anilist.api.MediaList
import ani.dantotsu.connections.anilist.api.MediaStatus
import ani.dantotsu.connections.anilist.api.MediaStreamingEpisode
import ani.dantotsu.connections.anilist.api.MediaType
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.connections.comick.Comick
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.connections.mal.MalAnimeNode
import ani.dantotsu.connections.mal.MalListEntry
import ani.dantotsu.connections.mal.JikanMediaData
import ani.dantotsu.connections.mal.JikanBroadcast
import ani.dantotsu.connections.mal.JikanRelationEntry
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.profile.User
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Serializable
import java.util.Locale
import ani.dantotsu.connections.anilist.api.Media as ApiMedia

data class Media(
    val anime: Anime? = null,
    val manga: Manga? = null,
    val id: Int,

    var idMAL: Int? = null,
    var typeMAL: String? = null,
    /** AniList id of a title that came from another service; used only for ID mapping. */
    var idAnilist: Int? = null,
    /** The [ani.dantotsu.connections.MediaServiceType] id this title came from; null for AniList. */
    var origin: String? = null,

    val name: String?,
    val nameRomaji: String,
    val userPreferredName: String,

    var cover: String? = null,
    var banner: String? = null,
    var clearLogo: String? = null,
    var relation: String? = null,
    var favourites: Int? = null,

    var isAdult: Boolean,
    var isFav: Boolean = false,
    var notify: Boolean = false,

    var userListId: Int? = null,
    var isListPrivate: Boolean = false,
    /** MangaBaka list priority: 10 low, 20 normal, 30 high; null when unknown. */
    var listPriority: Int? = null,
    /**
     * MangaBaka only: its own list state ("considering" and so on). [userStatus] keeps the AniList
     * value the rest of the app reads; "considering" there is PLANNING.
     */
    var listState: String? = null,
    var notes: String? = null,
    var userProgress: Int? = null,
    var userProgressVolumes: Int? = null,
    var userStatus: String? = null,
    var userScore: Int = 0,
    var userRepeat: Int = 0,
    var userUpdatedAt: Long? = null,
    var userStartedAt: FuzzyDate = FuzzyDate(),
    var userCompletedAt: FuzzyDate = FuzzyDate(),
    var inCustomListsOf: MutableMap<String, Boolean>? = null,
    var userFavOrder: Int? = null,

    var status: String? = null,
    var format: String? = null,
    var source: String? = null,
    var countryOfOrigin: String? = null,
    var meanScore: Int? = null,
    var genres: ArrayList<String> = arrayListOf(),
    var tags: ArrayList<String> = arrayListOf(),
    var tagsIsSpoiler: ArrayList<Boolean> = arrayListOf(),
    var description: String? = null,
    var synonyms: ArrayList<String> = arrayListOf(),
    var trailer: String? = null,
    var startDate: FuzzyDate? = null,
    var endDate: FuzzyDate? = null,
    var popularity: Int? = null,

    var timeUntilAiring: Long? = null,

    var characters: ArrayList<Character>? = null,
    var review: ArrayList<Query.Review>? = null,
    var staff: ArrayList<Author>? = null,
    var prequel: Media? = null,
    var sequel: Media? = null,
    var relations: ArrayList<Media>? = null,
    var recommendations: ArrayList<Media>? = null,
    @Transient var recommendationList: ArrayList<ani.dantotsu.connections.anilist.api.Recommendation>? = null,
    @Transient var stats: ani.dantotsu.connections.anilist.api.MediaStats? = null,
    @Transient var rankings: List<ani.dantotsu.connections.anilist.api.MediaRank>? = null,
    var users: ArrayList<User>? = null,
    var vrvId: String? = null,
    var crunchySlug: String? = null,

    var nameMAL: String? = null,
    var folderName: String? = null,
    var shareLink: String? = null,
    var selected: Selected? = null,
    var streamingEpisodes: List<MediaStreamingEpisode>? = null,
    var idKitsu: String? = null,
    var externalLinks: ArrayList<MediaExternalLink>? = null,
    var idIMDB: String? = null,
    var idTMDB: String? = null,

    var cameFromContinue: Boolean = false
) : Serializable {

    /**
     * A loading placeholder card. Comick and MangaBaka titles also use negative ids (so they never
     * reach AniList calls), which is why the origin is checked as well.
     */
    val isSkeleton: Boolean get() = id < 0 && origin == null

    /** The AniList id of this title for mapping and AniList calls, or null when there is none. */
    val anilistId: Int? get() = idAnilist ?: id.takeIf { origin == null && it > 0 }

    constructor(apiMedia: ApiMedia) : this(
        id = apiMedia.id,
        idMAL = apiMedia.idMal,
        popularity = apiMedia.popularity,
        name = apiMedia.title!!.english,
        nameRomaji = apiMedia.title!!.romaji,
        userPreferredName = apiMedia.title!!.userPreferred,
        cover = apiMedia.coverImage?.large ?: apiMedia.coverImage?.medium,
        banner = apiMedia.bannerImage,
        status = apiMedia.status.toString(),
        isFav = apiMedia.isFavourite!!,
        isAdult = apiMedia.isAdult ?: false,
        isListPrivate = apiMedia.mediaListEntry?.private ?: false,
        userListId = apiMedia.mediaListEntry?.id,
        userProgress = apiMedia.mediaListEntry?.progress,
        userProgressVolumes = apiMedia.mediaListEntry?.progressVolumes,
        userScore = apiMedia.mediaListEntry?.score?.toInt() ?: 0,
        userStatus = apiMedia.mediaListEntry?.status?.toString(),
        meanScore = apiMedia.meanScore ?: apiMedia.weightedScore ?: apiMedia.averageScore,
        startDate = apiMedia.startDate,
        endDate = apiMedia.endDate,
        favourites = apiMedia.favourites,
        timeUntilAiring = apiMedia.nextAiringEpisode?.timeUntilAiring?.let { it.toLong() * 1000 },
        anime = if (apiMedia.type == MediaType.ANIME) Anime(
            totalEpisodes = apiMedia.episodes,
            nextAiringEpisode = resolveNextAiringEpisode(apiMedia),
        ) else null,
        manga = if (apiMedia.type == MediaType.MANGA) Manga(
            totalChapters = apiMedia.chapters,
            totalVolumes = apiMedia.volumes
        ) else null,
        format = apiMedia.format?.toString(),
        description = apiMedia.description,
        genres = ArrayList(apiMedia.genres ?: emptyList()),
        externalLinks = apiMedia.externalLinks?.let { ArrayList(it) },
    ) {
        apiMedia.genres?.let { genreList ->
            this.genres = ArrayList(genreList)
        }
        val studioEdges = apiMedia.studios?.edges
        if (!studioEdges.isNullOrEmpty()) {
            val mainNode = studioEdges.firstOrNull { it.isMain == true }?.node
                ?: studioEdges.firstOrNull { it.node?.isAnimationStudio == true }?.node
                ?: studioEdges.firstOrNull()?.node
            if (mainNode != null) {
                this.anime?.mainStudio = Studio(
                    id = mainNode.id.toString(),
                    name = mainNode.name ?: "N/A",
                    isFavourite = mainNode.isFavourite ?: false,
                    favourites = mainNode.favourites ?: 0,
                    imageUrl = null
                )
            }
            val producerNodes = studioEdges.filter { it.isMain != true }.mapNotNull { it.node }
                .filter { it.id.toString() != this.anime?.mainStudio?.id }
            if (producerNodes.isNotEmpty()) {
                this.anime?.producers = ArrayList(producerNodes.map {
                    Studio(
                        id = it.id.toString(),
                        name = it.name ?: "N/A",
                        isFavourite = it.isFavourite ?: false,
                        favourites = it.favourites ?: 0,
                        imageUrl = null
                    )
                })
            }
        } else {
            apiMedia.studios?.nodes?.let { nodes ->
                if (nodes.isNotEmpty()) {
                    val studioNode = nodes.firstOrNull { it.isAnimationStudio == true } ?: nodes[0]
                    this.anime?.mainStudio = Studio(
                        id = studioNode.id.toString(),
                        name = studioNode.name ?: "N/A",
                        isFavourite = studioNode.isFavourite ?: false,
                        favourites = studioNode.favourites ?: 0,
                        imageUrl = null
                    )
                }
            }
            apiMedia.producers?.nodes?.let { nodes ->
                if (nodes.isNotEmpty()) {
                    this.anime?.producers = ArrayList(nodes.map {
                        Studio(
                            id = it.id.toString(),
                            name = it.name ?: "N/A",
                            isFavourite = it.isFavourite ?: false,
                            favourites = it.favourites ?: 0,
                            imageUrl = null
                        )
                    })
                }
            }
        }
        apiMedia.tags?.let { tagList ->
            this.tags = ArrayList(tagList.mapNotNull { it.name })
            this.tagsIsSpoiler = ArrayList(tagList.map { it.isMediaSpoiler == true })
        }
    }

    constructor(mediaList: MediaList) : this(mediaList.media!!) {
        this.userProgress = mediaList.progress
        this.userProgressVolumes = mediaList.progressVolumes
        this.isListPrivate = mediaList.private ?: false
        this.userScore = mediaList.score?.toInt() ?: 0
        this.userStatus = mediaList.status?.toString()
        this.userUpdatedAt = mediaList.updatedAt?.toLong()
        this.userStartedAt = mediaList.startedAt ?: FuzzyDate()
        this.userCompletedAt = mediaList.completedAt ?: FuzzyDate()
        this.genres =
            mediaList.media?.genres?.toMutableList() as? ArrayList<String>? ?: arrayListOf()
        mediaList.media?.tags?.let { tagList ->
            this.tags = ArrayList(tagList.mapNotNull { it.name })
            this.tagsIsSpoiler = ArrayList(tagList.map { it.isMediaSpoiler == true })
        }
    }

    constructor(mediaEdge: MediaEdge) : this(mediaEdge.node!!) {
        this.relation = mediaEdge.relationType?.toString()
    }

    constructor(node: MalAnimeNode, isAnime: Boolean) : this(
        id = node.id,
        idMAL = node.id,
        origin = "mal",
        name = node.alternativeTitles?.en ?: node.title,
        nameRomaji = node.title,
        userPreferredName = node.alternativeTitles?.en ?: node.title,
        cover = node.mainPicture?.large ?: node.mainPicture?.medium,
        banner = node.mainPicture?.large,
        status = when (node.status?.lowercase()) {
            "currently_airing", "currently_publishing" -> "RELEASING"
            "finished_airing", "finished" -> "FINISHED"
            "not_yet_aired", "not_yet_published" -> "NOT_YET_RELEASED"
            "on_hiatus" -> "HIATUS"
            "discontinued" -> "CANCELLED"
            else -> node.status?.replace("_", " ")?.uppercase()
        },
        isAdult = node.rating == "rx",
        meanScore = node.mean?.times(10)?.toInt(),
        popularity = node.popularity,
        format = node.mediaType?.uppercase(),
        source = node.source?.replace("_", " "),
        genres = ArrayList(node.genres?.map { it.name } ?: emptyList()),
        description = node.synopsis,
        startDate = parseIsoDate(node.startDate),
        endDate = parseIsoDate(node.endDate),
        countryOfOrigin = when (node.mediaType?.lowercase()) {
            "manhwa" -> "KR"
            "manhua" -> "CN"
            else -> "JP"
        },
        userStatus = if (isAnime && node.myListStatus?.isRewatching == true ||
                         !isAnime && node.myListStatus?.isRereading == true)
            "REPEATING"
        else
            convertMalStatusToAnilist(node.myListStatus?.status, isAnime),
        userProgress = if (isAnime) node.myListStatus?.numEpisodesWatched else node.myListStatus?.numChaptersRead,
        userScore = node.myListStatus?.score?.times(10) ?: 0,
        anime = if (isAnime) Anime(
            totalEpisodes = if (node.numEpisodes == 0) null else node.numEpisodes,
            season = node.startSeason?.season,
            seasonYear = node.startSeason?.year,
            episodeDuration = node.averageEpisodeDuration?.div(60),
            nextAiringEpisode = if (node.status?.lowercase() == "currently_airing" && node.startDate != null) {
                try {
                    val datePart = node.startDate.substringBefore('T')
                    val parts = datePart.split("-")
                    val year = parts.getOrNull(0)?.toIntOrNull()
                    val month = parts.getOrNull(1)?.toIntOrNull()
                    val day = parts.getOrNull(2)?.toIntOrNull()
                    if (year != null && month != null && day != null) {
                        val parsedStart = java.time.LocalDate.of(year, month, day)
                        val targetDate = java.time.LocalDate.now()
                        val weeks = java.time.temporal.ChronoUnit.WEEKS.between(parsedStart, targetDate)
                        if (weeks in 0..52) {
                            var estimatedEp = (weeks + 1).toInt()
                            val totalEpisodes = if (node.numEpisodes == 0) null else node.numEpisodes
                            if (totalEpisodes != null && totalEpisodes > 0 && estimatedEp > totalEpisodes) {
                                estimatedEp = totalEpisodes
                            }
                            estimatedEp - 1
                        } else {
                            null
                        }
                    } else {
                        null
                    }
                } catch (_: Exception) {
                    null
                }
            } else null
        ) else null,
        manga = if (!isAnime) Manga(
            totalChapters = if (node.numChapters == 0) null else node.numChapters,
        ) else null,
        userStartedAt = parseIsoDate(node.myListStatus?.startDate) ?: FuzzyDate(),
        userCompletedAt = parseIsoDate(node.myListStatus?.finishDate) ?: FuzzyDate(),
    ) {
        val allSynonyms = buildList {
            node.alternativeTitles?.synonyms?.let { addAll(it) }
            node.alternativeTitles?.en?.takeIf { it.isNotBlank() }?.let { add(it) }
            node.alternativeTitles?.ja?.takeIf { it.isNotBlank() }?.let { add(it) }
            node.titleSynonyms?.let { addAll(it) }
        }.distinct()
        if (allSynonyms.isNotEmpty()) {
            this.synonyms = ArrayList(allSynonyms)
        }

        val malType = if (isAnime) "anime" else "manga"
        this.shareLink = "https://myanimelist.net/$malType/${node.id}"

        if (isAnime) {
            this.anime?.mainStudio = node.studios?.firstOrNull()?.let {
                Studio(
                    id = it.id.toString(),
                    name = it.name,
                    isFavourite = false,
                    favourites = null,
                    imageUrl = null
                )
            }
            this.anime?.producers = node.studios
                ?.drop(1)
                ?.map {
                    Studio(
                        id = it.id.toString(),
                        name = it.name,
                        isFavourite = false,
                        favourites = null,
                        imageUrl = null
                    )
                }
                ?.let { ArrayList(it) }
        } else {
            this.manga?.author = node.authors?.firstOrNull()?.let {
                Author(
                    id = it.id,
                    name = it.name,
                    image = null,
                    role = "Author"
                )
            }
            this.staff = node.authors
                ?.map {
                    Author(
                        id = it.id,
                        name = it.name,
                        image = null,
                        role = "Author"
                    )
                }
                ?.let { ArrayList(it) }
        }

        this.recommendations = node.recommendations
            ?.mapNotNull { it.node }
            ?.map {
                Media(
                    id = it.id,
                    idMAL = it.id,
                    origin = "mal",
                    name = it.alternativeTitles?.en ?: it.title,
                    nameRomaji = it.title,
                    userPreferredName = it.alternativeTitles?.en ?: it.title,
                    cover = it.mainPicture?.large ?: it.mainPicture?.medium,
                    banner = it.mainPicture?.large,
                    isAdult = it.rating == "rx",
                    status = null,
                    meanScore = it.mean?.times(10)?.toInt(),
                    popularity = it.popularity,
                    format = it.mediaType?.uppercase(),
                    anime = if (isAnime) Anime(totalEpisodes = it.numEpisodes) else null,
                    manga = if (!isAnime) Manga(totalChapters = it.numChapters) else null
                )
            }
            ?.let { ArrayList(it.distinctBy { media -> media.id }) }

        val relatedNodes = mutableListOf<Triple<MalAnimeNode, String, Boolean>>()
        node.relatedAnime?.forEach { rel ->
            rel.node?.let { relatedNodes.add(Triple(it, rel.relationTypeFormatted ?: rel.relationType ?: "", true)) }
        }
        node.relatedManga?.forEach { rel ->
            rel.node?.let { relatedNodes.add(Triple(it, rel.relationTypeFormatted ?: rel.relationType ?: "", false)) }
        }
        val mappedRelations = relatedNodes
            .map { (relatedNode, relation, isRelAnime) ->
                Media(
                    id = relatedNode.id,
                    idMAL = relatedNode.id,
                    name = relatedNode.alternativeTitles?.en ?: relatedNode.title,
                    nameRomaji = relatedNode.title,
                    userPreferredName = relatedNode.alternativeTitles?.en ?: relatedNode.title,
                    cover = relatedNode.mainPicture?.large ?: relatedNode.mainPicture?.medium,
                    banner = relatedNode.mainPicture?.large,
                    isAdult = relatedNode.rating == "rx",
                    status = null,
                    meanScore = relatedNode.mean?.times(10)?.toInt(),
                    popularity = relatedNode.popularity,
                    format = relatedNode.mediaType?.uppercase(),
                    anime = if (isRelAnime) {
                        Anime(totalEpisodes = relatedNode.numEpisodes)
                    } else null,
                    manga = if (!isRelAnime) {
                        Manga(totalChapters = relatedNode.numChapters)
                    } else null
                ).apply {
                    val relText = relation.uppercase(Locale.US).replace(" ", "_")
                    val fmt = relatedNode.mediaType?.uppercase()
                    this.relation = if (!fmt.isNullOrBlank()) "$relText\n$fmt" else relText
                }
            }
            .distinctBy { it.id }
        if (mappedRelations.isNotEmpty()) {
            this.relations = ArrayList(mappedRelations)
            this.prequel = mappedRelations.firstOrNull { it.relation != null && (it.relation == "PREQUEL" || it.relation!!.startsWith("PREQUEL\n")) }
            this.sequel = mappedRelations.firstOrNull { it.relation != null && (it.relation == "SEQUEL" || it.relation!!.startsWith("SEQUEL\n")) }
        }
    }

    constructor(entry: MalListEntry, isAnime: Boolean) : this(entry.node, isAnime) {
        val ls = entry.listStatus
        this.userProgress = if (isAnime) ls?.numEpisodesWatched else ls?.numChaptersRead
        this.userScore = ls?.score?.times(10) ?: 0
        this.userStatus = if (isAnime && ls?.isRewatching == true ||
                              !isAnime && ls?.isRereading == true)
            "REPEATING"
        else
            convertMalStatusToAnilist(ls?.status, isAnime)
        this.cameFromContinue = true
        ls?.startDate?.let { dateStr ->
            parseIsoDate(dateStr)?.let { this.userStartedAt = it }
        }
        ls?.finishDate?.let { dateStr ->
            parseIsoDate(dateStr)?.let { this.userCompletedAt = it }
        }
    }

    constructor(jikan: JikanMediaData, isAnime: Boolean) : this(
        id = jikan.malId,
        idMAL = jikan.malId,
        origin = "mal",
        name = jikan.titleEnglish ?: jikan.title,
        nameRomaji = jikan.title ?: "",
        userPreferredName = jikan.titleEnglish ?: jikan.title ?: "",
        cover = jikan.images?.jpg?.largeImageUrl ?: jikan.images?.jpg?.imageUrl,
        banner = jikan.images?.jpg?.largeImageUrl,
        status = when (jikan.status?.lowercase()) {
            "currently airing", "publishing" -> "RELEASING"
            "finished airing", "finished" -> "FINISHED"
            "not yet aired", "not yet published" -> "NOT_YET_RELEASED"
            "on hiatus" -> "HIATUS"
            "discontinued" -> "CANCELLED"
            else -> jikan.status?.replace("_", " ")?.uppercase()
        },
        isAdult = jikan.rating?.contains("rx", true) == true,
        meanScore = jikan.score?.times(10)?.toInt(),
        popularity = jikan.popularity,
        favourites = jikan.favorites,
        format = jikan.type?.uppercase(),
        source = jikan.source?.replace("_", " "),
        genres = ArrayList(jikan.genres?.map { it.name } ?: emptyList()),
        description = jikan.synopsis,
        startDate = parseIsoDate(if (isAnime) jikan.aired?.from else jikan.published?.from),
        endDate = parseIsoDate(if (isAnime) jikan.aired?.to else jikan.published?.to),
        countryOfOrigin = when (jikan.type?.lowercase()) {
            "manhwa" -> "KR"
            "manhua" -> "CN"
            else -> "JP"
        },
        anime = if (isAnime) Anime(
            totalEpisodes = if (jikan.episodes == 0) null else jikan.episodes,
            season = jikan.season,
            seasonYear = jikan.year,
            episodeDuration = parseJikanDuration(jikan.duration),
        ) else null,
        manga = if (!isAnime) Manga(
            totalChapters = if (jikan.chapters == 0) null else jikan.chapters,
        ) else null,
    ) {
        this.shareLink = jikan.url
        this.synonyms = ArrayList(
            buildList {
                jikan.titleSynonyms?.let { addAll(it) }
                jikan.titleJapanese?.takeIf { it.isNotBlank() }?.let { add(it) }
            }.distinct()
        )
        this.genres = ArrayList(
            buildList {
                jikan.genres?.forEach { add(it.name) }
                jikan.themes?.forEach { add(it.name) }
                jikan.demographics?.forEach { add(it.name) }
                jikan.explicitGenres?.forEach { add(it.name) }
            }.distinct()
        )
        val mappedExternal = jikan.external
            ?.map {
                MediaExternalLink(
                    id = null,
                    url = it.url,
                    site = it.name ?: "External",
                    siteId = null,
                    type = null,
                    language = null,
                    color = null,
                    icon = null,
                    notes = null
                )
            } ?: emptyList()
        val mappedStreaming = jikan.streaming
            ?.map {
                MediaExternalLink(
                    id = null,
                    url = it.url,
                    site = it.name ?: "Streaming",
                    siteId = null,
                    type = ExternalLinkType.STREAMING,
                    language = null,
                    color = null,
                    icon = null,
                    notes = null
                )
            } ?: emptyList()
        val allLinks = (mappedExternal + mappedStreaming).distinctBy { it.url ?: it.site }
        if (allLinks.isNotEmpty()) {
            this.externalLinks = ArrayList(allLinks)
        }

        val mappedRecommendations = jikan.recommendations
            ?.mapNotNull { it.entry }
            ?.map {
                Media(
                    id = it.malId,
                    idMAL = it.malId,
                    origin = "mal",
                    name = it.title,
                    nameRomaji = it.title ?: "",
                    userPreferredName = it.title ?: "",
                    cover = it.images?.jpg?.largeImageUrl ?: it.images?.jpg?.imageUrl,
                    banner = it.images?.jpg?.largeImageUrl,
                    isAdult = false,
                    status = null,
                    meanScore = null,
                    popularity = null,
                    format = null,
                )
            }
            ?.distinctBy { it.id }
            ?.let { ArrayList(it) }
        if (!mappedRecommendations.isNullOrEmpty()) {
            this.recommendations = mappedRecommendations
        }

        fun mapRelationEntry(entry: JikanRelationEntry?, relation: String?): Media? {
            entry ?: return null
            val isRelAnime = entry.type?.equals("anime", true) == true
            return Media(
                id = entry.malId,
                idMAL = entry.malId,
                origin = "mal",
                name = entry.name,
                nameRomaji = entry.name ?: "",
                userPreferredName = entry.name ?: "",
                cover = null,
                banner = null,
                isAdult = false,
                status = null,
                meanScore = null,
                popularity = null,
                format = entry.type?.uppercase(Locale.US),
                anime = if (isRelAnime) Anime(null, null, null) else null,
                manga = if (!isRelAnime) Manga(null) else null,
            ).apply {
                val relText = relation?.uppercase(Locale.US)?.replace(" ", "_")
                val fmt = entry.type?.uppercase(Locale.US)
                this.relation = if (!relText.isNullOrBlank() && !fmt.isNullOrBlank()) "$relText\n$fmt" else relText
            }
        }
        val mappedRelations = jikan.relations
            ?.flatMap { relation ->
                relation.entry?.mapNotNull { mapRelationEntry(it, relation.relation) } ?: emptyList()
            }
            ?.distinctBy { it.id }
            ?.let { ArrayList(it) }
        if (!mappedRelations.isNullOrEmpty()) {
            this.relations = mappedRelations
            this.prequel = mappedRelations.firstOrNull { it.relation != null && (it.relation == "PREQUEL" || it.relation!!.startsWith("PREQUEL\n")) }
            this.sequel = mappedRelations.firstOrNull { it.relation != null && (it.relation == "SEQUEL" || it.relation!!.startsWith("SEQUEL\n")) }
        }

        if (isAnime) {
            this.anime?.season = jikan.season?.uppercase(Locale.US)
            this.anime?.seasonYear = jikan.year
            this.anime?.op = ArrayList(jikan.theme?.openings ?: emptyList())
            this.anime?.ed = ArrayList(jikan.theme?.endings ?: emptyList())
            this.anime?.mainStudio = jikan.studios?.firstOrNull()?.let {
                Studio(
                    id = it.malId.toString(),
                    name = it.name,
                    isFavourite = false,
                    favourites = null,
                    imageUrl = null
                )
            }
            val producerStudios = buildList {
                jikan.producers?.forEach {
                    add(
                        Studio(
                            id = it.malId.toString(),
                            name = it.name,
                            isFavourite = false,
                            favourites = null,
                            imageUrl = null
                        )
                    )
                }
                jikan.licensors?.forEach {
                    add(
                        Studio(
                            id = it.malId.toString(),
                            name = it.name,
                            isFavourite = false,
                            favourites = null,
                            imageUrl = null
                        )
                    )
                }
            }.distinctBy { it.id }
            if (producerStudios.isNotEmpty()) {
                this.anime?.producers = ArrayList(producerStudios)
            }
            this.trailer = jikan.trailer?.effectiveYoutubeId()

            if (jikan.status?.equals("Currently Airing", true) == true) {
                var nextAiringTime: Long? = null
                if (jikan.broadcast != null) {
                    computeNextAiringFromBroadcast(jikan.broadcast)?.let { (episodeTime) ->
                        this.anime?.nextAiringEpisodeTime = episodeTime
                        nextAiringTime = episodeTime
                    }
                }
                try {
                    val fromDateStr = jikan.aired?.from
                    if (fromDateStr != null) {
                        val datePart = fromDateStr.substringBefore('T')
                        val parts = datePart.split("-")
                        val year = parts.getOrNull(0)?.toIntOrNull()
                        val month = parts.getOrNull(1)?.toIntOrNull()
                        val day = parts.getOrNull(2)?.toIntOrNull()
                        if (year != null && month != null && day != null) {
                            val parsedStart = java.time.LocalDate.of(year, month, day)
                            val targetDate = if (nextAiringTime != null) {
                                java.time.Instant.ofEpochSecond(nextAiringTime).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                            } else {
                                java.time.LocalDate.now()
                            }
                            val weeks = java.time.temporal.ChronoUnit.WEEKS.between(parsedStart, targetDate)
                            if (weeks in 0..52) {
                                var estimatedEp = (weeks + 1).toInt()
                                val totalEpisodes = jikan.episodes ?: 0
                                if (totalEpisodes > 0 && estimatedEp > totalEpisodes) {
                                    estimatedEp = totalEpisodes
                                }
                                this.anime?.nextAiringEpisode = estimatedEp - 1
                            } else {
                                this.anime?.nextAiringEpisode = null
                            }
                        } else {
                            this.anime?.nextAiringEpisode = null
                        }
                    } else {
                        this.anime?.nextAiringEpisode = null
                    }
                } catch (_: Exception) {
                    this.anime?.nextAiringEpisode = null
                }
            }
        } else {
            this.manga?.author = jikan.authors?.firstOrNull()?.person?.let {
                Author(
                    id = it.malId,
                    name = it.name,
                    image = it.images?.jpg?.imageUrl,
                    role = jikan.authors.firstOrNull()?.position ?: "Author"
                )
            }
            this.staff = jikan.authors
                ?.mapNotNull { author ->
                    author.person?.let {
                        Author(
                            id = it.malId,
                            name = it.name,
                            image = it.images?.jpg?.imageUrl,
                            role = author.position ?: "Author"
                        )
                    }
                }
                ?.let { ArrayList(it.distinctBy { author -> author.id }) }
        }
    }

    fun mainName() = name ?: nameMAL ?: nameRomaji
    fun mangaName() = if (countryOfOrigin != "JP") mainName() else nameRomaji
}


private fun parseIsoDate(dateStr: String?): FuzzyDate? {
    if (dateStr.isNullOrBlank()) return null
    val parts = dateStr.substringBefore('T').split("-")
    val year = parts.getOrNull(0)?.toIntOrNull() ?: return null
    return FuzzyDate(
        year = year,
        month = parts.getOrNull(1)?.toIntOrNull(),
        day = parts.getOrNull(2)?.toIntOrNull(),
    )
}


private fun parseJikanDuration(duration: String?): Int? {
    if (duration.isNullOrBlank() || duration == "Unknown") return null
    val lower = duration.lowercase()
    var totalMinutes = 0
    val hrMatch = Regex("(\\d+)\\s*hr").find(lower)
    val minMatch = Regex("(\\d+)\\s*min").find(lower)
    if (hrMatch != null) totalMinutes += (hrMatch.groupValues[1].toIntOrNull() ?: 0) * 60
    if (minMatch != null) totalMinutes += minMatch.groupValues[1].toIntOrNull() ?: 0
    val secMatch = Regex("(\\d+)\\s*sec").find(lower)
    if (totalMinutes == 0 && secMatch != null) totalMinutes = 1
    return if (totalMinutes > 0) totalMinutes else null
}


private fun convertMalStatusToAnilist(malStatus: String?, isAnime: Boolean): String? {
    return when (malStatus?.lowercase()) {
        "watching", "reading" -> "CURRENT"
        "completed" -> "COMPLETED"
        "on_hold" -> "PAUSED"
        "dropped" -> "DROPPED"
        "plan_to_watch", "plan_to_read" -> "PLANNING"
        "rewatching", "rereading" -> "REPEATING"
        else -> null 
    }
}

private fun computeNextAiringFromBroadcast(broadcast: JikanBroadcast): Pair<Long, Nothing?>? {
    val dayStr = broadcast.day?.removeSuffix("s")?.lowercase() ?: return null
    val timeStr = broadcast.time ?: return null
    val tzStr = broadcast.timezone ?: "Asia/Tokyo"

    val dayOfWeek = when (dayStr) {
        "monday" -> java.time.DayOfWeek.MONDAY
        "tuesday" -> java.time.DayOfWeek.TUESDAY
        "wednesday" -> java.time.DayOfWeek.WEDNESDAY
        "thursday" -> java.time.DayOfWeek.THURSDAY
        "friday" -> java.time.DayOfWeek.FRIDAY
        "saturday" -> java.time.DayOfWeek.SATURDAY
        "sunday" -> java.time.DayOfWeek.SUNDAY
        else -> return null
    }

    return try {
        val zone = java.time.ZoneId.of(tzStr)
        val timeParts = timeStr.split(":")
        val hour = timeParts[0].toInt()
        val minute = timeParts.getOrNull(1)?.toInt() ?: 0

        val now = java.time.ZonedDateTime.now(zone)
        var nextAiring = now.with(java.time.temporal.TemporalAdjusters.nextOrSame(dayOfWeek))
            .withHour(hour).withMinute(minute).withSecond(0).withNano(0)

        if (!nextAiring.isAfter(now)) {
            nextAiring = now.with(java.time.temporal.TemporalAdjusters.next(dayOfWeek))
                .withHour(hour).withMinute(minute).withSecond(0).withNano(0)
        }

        Pair(nextAiring.toEpochSecond(), null)
    } catch (_: Exception) {
        null
    }
}

fun Media?.deleteFromList(
    scope: CoroutineScope,
    onSuccess: suspend () -> Unit,
    onError: suspend (e: Exception) -> Unit,
    onNotFound: suspend () -> Unit
) {
    val id = this?.userListId
    val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
    scope.launch {
        withContext(Dispatchers.IO) {
            this@deleteFromList?.let { media ->
                if (rescueMode) {
                    
                    val pending = ani.dantotsu.connections.PendingDeletion(
                        mediaId = media.id,
                        idMAL = media.idMAL,
                        isAnime = media.anime != null,
                    )
                    val existing: List<ani.dantotsu.connections.PendingDeletion> =
                        PrefManager.getVal(PrefName.PendingDeletions, listOf())
                    val updated = existing.filterNot { it.mediaId == media.id } + pending
                    PrefManager.setVal(PrefName.PendingDeletions, updated)
                    val removeList = PrefManager.getCustomVal<Set<String>>("removeList", emptySet())
                    PrefManager.setCustomVal("removeList", removeList.minus(media.id.toString()))
                    try {
                        MAL.query.deleteList(media.anime != null, media.idMAL)
                        ServiceWrites.mirrorDelete(media)
                    } catch (_: Exception) { /* Non-AniList delete failed; AniList sync still queued */ }
                    onSuccess()
                } else if (ServiceWrites.isolatedFor(media) != null) {
                    // Comick / MangaBaka active: remove there, and from every other signed-in service it maps to.
                    if (ServiceWrites.deleteIsolated(media) == true) {
                        media.userStatus = null
                        media.listState = null
                        media.userProgressVolumes = null
                        media.userProgress = null
                        media.userScore = 0
                        media.userListId = null
                        val removeList = PrefManager.getCustomVal<Set<String>>("removeList", emptySet())
                        PrefManager.setCustomVal("removeList", removeList.minus(media.id.toString()))
                        onSuccess()
                    } else {
                        onNotFound()
                    }
                } else {
                    // AniList is looked up by the title's AniList id only: a MAL title's own id is a
                    // MAL id, which AniList would read as a different title.
                    val alId = media.anilistId
                    val listId = if (Anilist.token != null && alId != null) {
                        id.takeIf { media.origin == null } ?: Anilist.query.userMediaDetails(media.copy(id = alId)).userListId
                    } else null
                    val onMal = MAL.token != null && media.idMAL != null
                    if (listId == null && !onMal) {
                        onNotFound()
                    } else {
                        try {
                            listId?.let { Anilist.mutation.deleteList(it) }
                            MAL.query.deleteList(media.anime != null, media.idMAL)
                            ServiceWrites.mirrorDelete(media)

                            val removeList = PrefManager.getCustomVal<Set<String>>("removeList", emptySet())
                            PrefManager.setCustomVal(
                                "removeList", removeList.minus(media.id.toString())
                            )

                            onSuccess()
                        } catch (e: Exception) {
                            onError(e)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Uses `previousAiringEpisode` only while the anime is still releasing (and below any known total)
 * so finished shows don't display `progress | total | total`.
 */
private fun resolveNextAiringEpisode(apiMedia: ApiMedia): Int? {
    val nextEp = apiMedia.nextAiringEpisode?.episode
    if (nextEp != null) return nextEp - 1
    val prevEp = apiMedia.previousAiringEpisode?.episode ?: return null
    if (apiMedia.status != MediaStatus.RELEASING) return null
    val total = apiMedia.episodes
    return prevEp.takeIf { total == null || it < total }
}

fun emptyMedia() = Media(
    id = 0,
    name = "No media found",
    nameRomaji = "No media found",
    userPreferredName = "",
    isAdult = false,
    isFav = false,
    isListPrivate = false,
    userScore = 0,
    userStatus = "",
    format = "",
)

object MediaSingleton {
    var media: Media? = null
    var bitmap: Bitmap? = null
}
