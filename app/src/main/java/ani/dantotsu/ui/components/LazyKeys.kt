package ani.dantotsu.ui.components

/**
 * Keys for a lazy list of data that can hold one id twice: AniList credits a person on a title once
 * per role, and its result pages can overlap. A lazy list crashes on a repeated key, so the first
 * keeps the id and each later one is numbered.
 */
fun <T> List<T>.uniqueKeys(id: (T) -> Any): List<String> {
    val seen = HashMap<String, Int>()
    return map { item ->
        val key = id(item).toString()
        val repeat = seen.merge(key, 1, Int::plus)!! - 1
        if (repeat == 0) key else "$key#$repeat"
    }
}
