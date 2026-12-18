package ani.dantotsu.others

import ani.dantotsu.FileUrl
import ani.dantotsu.client
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.tryWithSuspend
import ani.dantotsu.util.Logger
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.net.URLEncoder

object Kitsu {

    suspend fun getKitsuEpisodesDetails(media: Media): Map<String, Episode>? {
        Logger.log("Kitsu : title=${media.mainName()}")
        return try {
            tryWithSuspend {
                // GraphQL by the title's tracker id first, then the REST API by title
                episodesFromGraphQL(media)?.takeIf { it.isNotEmpty() } ?: episodesFromRest(media)
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Looks the title up by its AniList id, else its MAL id; a Comick title's own id is neither. */
    private suspend fun episodesFromGraphQL(media: Media): Map<String, Episode>? {
        val externalId = media.anilistId ?: media.idMAL ?: return null
        val externalSite = if (media.anilistId != null) "ANILIST_ANIME" else "MYANIMELIST_ANIME"
        return try {
            val mapping = client.post(
                "https://kitsu.io/api/graphql",
                mapOf("Content-Type" to "application/json", "Accept" to "application/json"),
                data = mapOf("query" to lookupQuery(externalId, externalSite))
            ).parsed<KitsuGraphQLResponse>().data?.lookupMapping ?: return null
            Logger.log("Kitsu : Used GraphQL Method (1st Priority)")
            media.idKitsu = mapping.id
            mapping.episodes?.nodes?.mapNotNull { it?.toEpisode() }?.toMap()
        } catch (e: Exception) {
            Logger.log("Kitsu GraphQL failed: ${e.message}")
            null
        }
    }

    private fun lookupQuery(externalId: Int, externalSite: String) =
        """
        query {
          lookupMapping(externalId: ${externalId}, externalSite: ${externalSite}) {
            __typename
            ... on Anime {
              id
              episodes(first: 2000) {
                nodes {
                  number
                  titles {
                    canonical
                  }
                  description(locales: ["en", "en-us"])
                  thumbnail {
                    original {
                      url
                    }
                  }
                }
              }
            }
          }
        }""".trimIndent()

    private fun GraphQLNode.toEpisode(): Pair<String, Episode>? {
        val num = number?.toString() ?: return null
        return num to Episode(
            number = num,
            title = titles?.canonical,
            desc = description?.en ?: description?.enUs,
            thumb = FileUrl[thumbnail?.original?.url]
        )
    }

    /** Finds the title by name and reads all of its episodes, a page at a time. */
    private suspend fun episodesFromRest(media: Media): Map<String, Episode>? {
        val title = URLEncoder.encode(media.mainName(), "utf-8")
        val searchUrl = "https://kitsu.io/api/edge/anime?filter[text]=$title&page[limit]=1"
        val animeId = client.get(searchUrl).parsed<KitsuAnimeSearch>().data?.firstOrNull()?.id ?: return null
        media.idKitsu = animeId
        Logger.log("Kitsu : Used REST API Method (2nd Priority)")

        val allEpisodes = mutableMapOf<String, Episode>()
        var offset = 0
        while (true) {
            val episodesUrl =
                "https://kitsu.io/api/edge/anime/$animeId/episodes?page[limit]=$EPISODE_PAGE_SIZE&page[offset]=$offset&sort=number"
            val episodesRes = client.get(episodesUrl).parsed<KitsuEpisodes>()
            val pageEpisodes = episodesRes.data?.mapNotNull { it.attributes?.toEpisode() }?.toMap()
            if (pageEpisodes != null) allEpisodes.putAll(pageEpisodes)
            if (episodesRes.links?.next == null || pageEpisodes.isNullOrEmpty()) break
            offset += EPISODE_PAGE_SIZE
        }
        return allEpisodes
    }

    private const val EPISODE_PAGE_SIZE = 20

    private val sourceNote = Regex("\\(Source:.*\\)")

    private fun EpisodeAttributes.toEpisode(): Pair<String, Episode>? {
        val num = number?.toString() ?: return null
        val epNum = if (num.endsWith(".0")) num.substringBefore(".") else num
        return epNum to Episode(
            number = epNum,
            title = canonicalTitle,
            desc = (synopsis ?: description)?.replace(sourceNote, "")?.trim(),
            thumb = FileUrl[thumbnail?.original],
            extra = mapOf(
                "season" to seasonNumber.toString(),
                "airDate" to airdate.toString(),
                "length" to length.toString()
            )
        )
    }

    @Serializable
    data class KitsuGraphQLResponse(
        val data: GraphQLData? = null
    )

    @Serializable
    data class GraphQLData(
        val lookupMapping: LookupMapping? = null
    )

    @Serializable
    data class LookupMapping(
        val id: String? = null,
        val episodes: GraphQLEpisodes? = null
    )

    @Serializable
    data class GraphQLEpisodes(
        val nodes: List<GraphQLNode?>? = null
    )

    @Serializable
    data class GraphQLNode(
        val number: Int? = null,
        val titles: GraphQLTitles? = null,
        val description: GraphQLDescription? = null,
        val thumbnail: GraphQLThumbnail? = null
    )

    @Serializable
    data class GraphQLDescription(
        val en: String? = null,
        @SerialName("en-us") val enUs: String? = null
    )

    @Serializable
    data class GraphQLThumbnail(
        val original: GraphQLOriginal? = null
    )

    @Serializable
    data class GraphQLOriginal(
        val url: String? = null
    )

    @Serializable
    data class GraphQLTitles(
        val canonical: String? = null
    )

    @Serializable
    data class KitsuAnimeSearch(
        val data: List<AnimeData>? = null
    )

    @Serializable
    data class AnimeData(
        val id: String? = null,
        val type: String? = null
    )

    @Serializable
    data class KitsuEpisodes(
        val data: List<EpisodeData>? = null,
        val meta: Meta? = null,
        val links: Links? = null
    )

    @Serializable
    data class EpisodeData(
        val id: String? = null,
        val type: String? = null,
        val attributes: EpisodeAttributes? = null
    )

    @Serializable
    data class EpisodeAttributes(
        val synopsis: String? = null,
        val description: String? = null,
        val canonicalTitle: String? = null,
        val seasonNumber: Int? = null,
        val number: Int? = null,
        val airdate: String? = null,
        val length: Int? = null,
        val thumbnail: EpisodeThumbnail? = null
    )

    @Serializable
    data class EpisodeThumbnail(
        val original: String? = null
    )

    @Serializable
    data class Meta(
        val count: Int? = null
    )

    @Serializable
    data class Links(
        val first: String? = null,
        val next: String? = null,
        val last: String? = null
    )
}
