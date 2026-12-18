package ani.dantotsu.connections.comick

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import ani.dantotsu.media.Media

@Serializable
data class ComickToken(
    @SerialName("access_token") val accessToken: String,
    @SerialName("token_type") val tokenType: String = "Bearer",
    @SerialName("expires_in") var expiresIn: Long = 0,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("scope") val scope: String? = null
) : java.io.Serializable

@Serializable
data class ComickUser(
    val id: String? = null,
    val username: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null
) : java.io.Serializable

@Serializable
data class ComickSearchItem(
    val hid: String? = null,
    val slug: String? = null,
    val title: String? = null,
    val md_titles: List<ComickMdTitle>? = null,
    val links: ComickLinks? = null
) : java.io.Serializable

@Serializable
data class ComickMdTitle(
    val title: String? = null
) : java.io.Serializable

@Serializable
data class ComickLinks(
    val al: String? = null,
    val mal: String? = null
) : java.io.Serializable

@Serializable
data class ComickDetailResponse(
    val comic: ComickComicDetail? = null
) : java.io.Serializable

@Serializable
data class ComickComicDetail(
    val hid: String? = null,
    val slug: String? = null,
    val title: String? = null,
    val links: ComickLinks? = null
) : java.io.Serializable

/** A Comick genre (from `/genre/`) or category (from `/category/`), by display name and slug. */
data class ComickGenre(val name: String, val slug: String, val group: String, val count: Int)

/**
 * What the search screen filters on, in its own (AniList) names; [ComickQueries] matches them to
 * Comick slugs. [status]: 1 ongoing, 2 completed, 3 cancelled, 4 hiatus.
 */
data class ComickFilter(
    val genres: List<String> = emptyList(),
    val excludedGenres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val excludedTags: List<String> = emptyList(),
    val status: Int? = null,
    val fromYear: Int? = null,
    val toYear: Int? = null,
)

/** A work on a person's page. Comick gives it by slug only; [ComickQueries.titleBySlug] opens it. */
data class ComickWork(val slug: String, val title: String, val cover: String?, val year: Int?, val role: String, val followers: Int)

data class ComickPerson(
    val name: String,
    val slug: String,
    val image: String?,
    val biographyHtml: String?,
    val alternateNames: List<String>,
    val works: List<ComickWork>,
)

/** A chapter upload in the latest-chapters feed; [at] in epoch milliseconds. */
data class ComickChapterUpdate(
    val media: Media,
    val chapter: String?,
    val volume: String?,
    val title: String?,
    val lang: String?,
    val group: String?,
    val at: Long?,
)

/** An anime episode recently added, or recently rated by [user] with [rating] (1..10). */
data class ComickEpisodeActivity(
    val slug: String,
    val showTitle: String,
    val cover: String?,
    val episode: String?,
    val episodeTitle: String?,
    val at: Long?,
    val rating: Int?,
    val user: String?,
)

/** The search screen's filters as a [ComickFilter]; the year filters both ends to that year. */
fun ani.dantotsu.connections.anilist.AniMangaSearchResults.toComickFilter(): ComickFilter {
    val year = seasonYear ?: startYear
    return ComickFilter(
        genres = genres.orEmpty(),
        excludedGenres = excludedGenres.orEmpty(),
        tags = tags.orEmpty(),
        excludedTags = excludedTags.orEmpty(),
        status = when (status) {
            "RELEASING" -> 1
            "FINISHED" -> 2
            "CANCELLED" -> 3
            "HIATUS" -> 4
            else -> null
        },
        fromYear = year,
        toYear = year,
    )
}
