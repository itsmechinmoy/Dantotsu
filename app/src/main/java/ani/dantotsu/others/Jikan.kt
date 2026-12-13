package ani.dantotsu.others

import ani.dantotsu.Mapper
import ani.dantotsu.client
import ani.dantotsu.connections.mal.JikanEdge
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.tryWithSuspend
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

object Jikan {

    val apiUrls = listOf(
        "https://jikanfortheweebs.midnightignite.me/v4/",
        "https://api.tenrai.org/v1/",
        "${JikanEdge.BASE}/"
    )

    suspend inline fun <reified T : Any> query(endpoint: String): T? {
        val cleanEndpoint = endpoint.removePrefix("/")
        for (base in apiUrls) {
            val edge = base == "${JikanEdge.BASE}/"
            val url = if (edge) JikanEdge.url(cleanEndpoint) ?: continue else "$base$cleanEndpoint"
            val res = tryWithSuspend {
                val response = kotlinx.coroutines.withTimeoutOrNull(5_000L) { client.get(url) }
                if (response != null && response.code in 200..299) {
                    if (edge) JikanEdge.convert(cleanEndpoint, response.text)?.let { Mapper.parse<T>(it) }
                    else response.parsed<T>()
                } else null
            }
            if (res != null) return res
        }
        return null
    }

    suspend fun getEpisodes(
        malId: Int,
        onPageLoaded: ((Map<String, Episode>) -> Unit)? = null
    ): Map<String, Episode> {
        var hasNextPage = true
        var page = 0
        val eps = mutableMapOf<String, Episode>()
        while (hasNextPage) {
            if (page > 0) kotlinx.coroutines.delay(1000)
            page++
            var res = query<EpisodeResponse>("anime/$malId/episodes?page=$page")
            if (res == null && page > 1) {
                kotlinx.coroutines.delay(1500)
                res = query<EpisodeResponse>("anime/$malId/episodes?page=$page")
            }
            res?.data?.forEach {
                val ep = it.malID.toString()
                eps[ep] = Episode(
                    ep, title = it.title,
                    //Personal revenge with 34566 :prayge:
                    filler = if (malId != 34566) it.filler else true,
                    date = it.aired?.substringBefore("T")
                )
            }
            if (eps.isNotEmpty()) {
                onPageLoaded?.invoke(eps.toMap())
            }
            hasNextPage = res?.pagination?.hasNextPage == true
        }
        return eps
    }

    @Serializable
    data class EpisodeResponse(
        val pagination: Pagination? = null,
        val data: List<Datum>? = null
    ) {
        @Serializable
        data class Datum(
            @SerialName("mal_id")
            val malID: Int,
            val title: String? = null,
            val filler: Boolean,
            val aired: String? = null,
            //            val recap: Boolean,
        )

        @Serializable
        data class Pagination(
            @SerialName("has_next_page")
            val hasNextPage: Boolean? = null
        )
    }

}
