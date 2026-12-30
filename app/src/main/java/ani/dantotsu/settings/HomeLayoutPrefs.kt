package ani.dantotsu.settings

import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/**
 * Per-service Home section layout (like Dartotsu): each tracker keeps its own visibility/order and
 * only offers the sections it can actually fill. AniList keeps using the original prefs.
 *
 * Section indices match `R.array.home_layouts`:
 * 0 Continue Watching, 1 Favourite Anime, 2 Planned Anime, 3 Continue Reading, 4 Favourite Manga,
 * 5 Planned Manga, 6 Recommended, 7 Social Feeds, 8 Missed Sequels.
 */
object HomeLayoutPrefs {
    const val SECTION_COUNT = 9
    const val SOCIAL = 7

    fun supported(service: MediaServiceType = MediaServiceType.current()): List<Int> = when (service) {
        MediaServiceType.ANILIST -> (0 until SECTION_COUNT).toList()
        MediaServiceType.MAL -> listOf(0, 1, 2, 3, 4, 5, 6, 8)
        // Neither MangaBaka nor Comick has favourites; Comick also has anime.
        MediaServiceType.MANGABAKA -> listOf(3, 5, 6)
        MediaServiceType.COMICK -> listOf(0, 2, 3, 5, 6)
        MediaServiceType.EXTENSIONS -> emptyList()
    }

    fun hasFixedFirst(service: MediaServiceType = MediaServiceType.current()) =
        service == MediaServiceType.ANILIST

    private fun defaultShow(service: MediaServiceType): List<Boolean> {
        val sup = supported(service)
        return when (service) {
            MediaServiceType.ANILIST -> PrefName.HomeLayout.data.default as List<Boolean>
            else -> (0 until SECTION_COUNT).map { it in sup }
        }
    }

    private fun showKey(s: MediaServiceType) = "home_layout_show_${s.id}"
    private fun orderKey(s: MediaServiceType) = "home_layout_order_${s.id}"
    private fun supportedKey(s: MediaServiceType) = "home_layout_supported_${s.id}"

    /**
     * The sections the service offered when its layout was last saved. A section added since then
     * starts at its default instead of the "off" it was saved as while unsupported. Layouts saved
     * before this was recorded offered sections 3..6.
     */
    private fun savedSupported(service: MediaServiceType): List<Int>? {
        val raw = PrefManager.getCustomVal<String>(supportedKey(service), "")
        if (raw.isNotEmpty()) return raw.split(",").mapNotNull { it.toIntOrNull() }
        return when (service) {
            MediaServiceType.MANGABAKA, MediaServiceType.COMICK -> listOf(3, 4, 5, 6)
            else -> null
        }
    }

    /** Visibility per section index; unsupported sections are always false. */
    fun show(service: MediaServiceType = MediaServiceType.current()): List<Boolean> {
        val sup = supported(service)
        val stored: List<Boolean> = if (service == MediaServiceType.ANILIST) {
            PrefManager.getVal(PrefName.HomeLayout)
        } else {
            PrefManager.getCustomVal<String>(showKey(service), "").split(",")
                .mapNotNull { it.toBooleanStrictOrNull() }
        }
        val def = defaultShow(service)
        val wasOffered = if (service == MediaServiceType.ANILIST || stored.isEmpty()) null else savedSupported(service)
        return (0 until SECTION_COUNT).map { i ->
            val fallback = def.getOrElse(i) { true }
            i in sup && if (wasOffered != null && i !in wasOffered) fallback else stored.getOrElse(i) { fallback }
        }
    }

    /** Order of the reorderable, supported sections. */
    fun order(service: MediaServiceType = MediaServiceType.current()): List<Int> {
        val sup = supported(service)
        val stored: List<Int> = if (service == MediaServiceType.ANILIST) {
            PrefManager.getVal(PrefName.HomeLayoutOrder)
        } else {
            PrefManager.getCustomVal<String>(orderKey(service), "").split(",").mapNotNull { it.toIntOrNull() }
        }
        val base = stored.filter { it in sup }.distinct()
        return base + sup.filter { it !in base && !(hasFixedFirst(service) && it == SOCIAL) }
    }

    fun save(service: MediaServiceType, show: List<Boolean>, order: List<Int>) {
        if (service == MediaServiceType.ANILIST) {
            PrefManager.setVal(PrefName.HomeLayout, show)
            PrefManager.setVal(PrefName.HomeLayoutOrder, order)
        } else {
            PrefManager.setCustomVal(showKey(service), show.joinToString(","))
            PrefManager.setCustomVal(orderKey(service), order.joinToString(","))
            PrefManager.setCustomVal(supportedKey(service), supported(service).joinToString(","))
        }
    }
}
