package ani.dantotsu.settings

/**
 * "<lib version>.<extension version>" shown on extension rows. Extension version names normally
 * already start with the lib version (e.g. "16.1.2"); when they don't, the lib version is added.
 */
fun extensionDisplayVersion(libVersion: Double, versionName: String): String {
    val lib = if (libVersion % 1.0 == 0.0) libVersion.toLong().toString() else libVersion.toString()
    return if (versionName.startsWith(lib) || versionName.startsWith("1.")) versionName else "$lib.$versionName"
}
