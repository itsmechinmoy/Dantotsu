package eu.kanade.tachiyomi.source

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga

/**
 * A source that can turn a url from its site into a manga, and optionally a chapter of it. The
 * app calls it for urls the user searches for.
 *
 * Replaces the earlier [eu.kanade.tachiyomi.source.online.ResolvableSource], which stays for
 * extensions built against it.
 *
 * @since tachiyomix 1.7
 */
interface ResolvableSource {

    /** Whether [url] is one this source can [resolve]. Called often; must not use the network. */
    fun isResolvable(url: String): Boolean

    /** What [url] points to. */
    suspend fun resolve(url: String): Resource

    sealed interface Resource {
        class Manga(
            val manga: SManga,
            val chapter: SChapter? = null,
        ) : Resource
    }
}
