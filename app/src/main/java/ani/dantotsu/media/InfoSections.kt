package ani.dantotsu.media

import androidx.annotation.StringRes
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/**
 * The sections of the new Info tab under the score card, in their default order: most needed first.
 * Users reorder and hide them in UI settings (or from the bottom of the Info tab). Every section
 * still hides by itself when the media has nothing for it, as before.
 */
enum class InfoSection(@StringRes val title: Int) {
    SYNOPSIS(R.string.description),
    NAMES(R.string.names),
    UPCOMING(R.string.info_upcoming),
    GENRES(R.string.genres),
    TAGS(R.string.tags),
    PREQUEL_SEQUEL(R.string.prequel_sequel),
    RELATIONS(R.string.relations),
    CHARACTERS(R.string.characters),
    STAFF(R.string.staff),
    FOLLOWING(R.string.following),
    TRAILER(R.string.trailer),
    THEMES(R.string.themes),
    RECOMMENDED(R.string.recommended),
    WATCH_ORDER_NEWS(R.string.watch_order_news),
    REVIEWS(R.string.reviews),
    RANKINGS(R.string.rankings),
    EXTERNAL_LINKS(R.string.external_links),
    PRODUCERS(R.string.producers),
    STACKS(R.string.in_stacks),
}

/** Saved as `NAME:1,NAME:0,...`: the order, and whether each section shows. */
object InfoSectionPrefs {

    /** Every section in the saved order; sections added in a later version go to their default place. */
    fun load(): List<Pair<InfoSection, Boolean>> {
        val saved = PrefManager.getVal<String>(PrefName.InfoSections).split(",").mapNotNull { entry ->
            val (name, shown) = entry.split(":").takeIf { it.size == 2 } ?: return@mapNotNull null
            val section = InfoSection.entries.firstOrNull { it.name == name } ?: return@mapNotNull null
            section to (shown != "0")
        }.distinctBy { it.first }
        val result = saved.toMutableList()
        InfoSection.entries.filter { s -> saved.none { it.first == s } }.forEach { missing ->
            result.add(missing.ordinal.coerceAtMost(result.size), missing to true)
        }
        return result
    }

    /** The sections to draw, in order. */
    fun shown(): List<InfoSection> = load().filter { it.second }.map { it.first }

    fun save(order: List<InfoSection>, shown: (InfoSection) -> Boolean) {
        PrefManager.setVal(PrefName.InfoSections, order.joinToString(",") { "${it.name}:${if (shown(it)) 1 else 0}" })
    }

    fun reset() = PrefManager.setVal(PrefName.InfoSections, "")
}
