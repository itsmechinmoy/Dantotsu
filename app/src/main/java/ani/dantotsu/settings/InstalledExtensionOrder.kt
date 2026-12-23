package ani.dantotsu.settings

import eu.kanade.tachiyomi.extension.model.InstalledExtension

private val InstalledExtension.displayGroup: Int
    get() = when {
        hasUpdate -> 0
        isObsolete -> 1
        else -> 2
    }

/** The order the user dragged the sources into, which the source picker follows too. */
internal fun <T : InstalledExtension> List<T>.inUserOrder(names: List<String>): List<T> {
    val places = names.withIndex().associate { it.value to it.index }
    return sortedBy { places[it.name] ?: Int.MAX_VALUE }
}

/** Updates first, then orphaned extensions, each keeping the user's order. */
internal fun <T : InstalledExtension> List<T>.inDisplayOrder(): List<T> = sortedBy { it.displayGroup }

/**
 * This user order after [moved] was dragged to its place in [displayed]. Only that extension moves,
 * so the ones shown on top for an update or as orphaned don't become the first sources.
 */
internal fun <T : InstalledExtension> List<T>.afterDrag(moved: T, displayed: List<T>): List<T> {
    val shown = displayed.map { it.pkgName }
    val before = inDisplayOrder().map { it.pkgName }.filter { it in shown }
    if (shown == before) return this

    val at = shown.indexOf(moved.pkgName)
    val above = displayed.getOrNull(at - 1)
    val below = displayed.getOrNull(at + 1)
    // The row above can be from another group, whose place in the user's order says nothing here
    val useBelow = above == null ||
        (above.displayGroup != moved.displayGroup && below?.displayGroup == moved.displayGroup)
    val neighbour = (if (useBelow) below else above) ?: return this

    val rest = filterNot { it.pkgName == moved.pkgName }
    val index = rest.indexOfFirst { it.pkgName == neighbour.pkgName }
    if (index == -1) return this
    return rest.toMutableList().apply { add(if (useBelow) index else index + 1, moved) }
}
