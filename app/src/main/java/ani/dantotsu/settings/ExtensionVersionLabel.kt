package ani.dantotsu.settings

/**
 * "<lib version>.<extension version>" shown on extension rows. Extension version names normally
 * already start with the lib version (e.g. "16.1.2"); when they don't, the lib version is added.
 */
fun animeExtensionDisplayVersion(libVersion: Double, versionName: String): String {
    val major = libVersion.toInt()
    return if (versionName.startsWith("$major.") || versionName.startsWith("$major")) versionName else "$major.$versionName"
}

fun mangaExtensionDisplayVersion(libVersion: Double, versionName: String): String {
    val lib = if (libVersion == libVersion.toLong().toDouble()) "${libVersion.toLong()}" else "$libVersion"
    return if (versionName.startsWith(lib) || versionName.startsWith("1.")) versionName else "$lib.$versionName"
}
