package eu.kanade.tachiyomi.extension.model

/**
 * Structured reason why an installed extension APK failed to load.
 */
enum class ExtensionLoadFailureReason(val label: String) {
    UNTRUSTED("Untrusted signature"),
    UNSUPPORTED_LIB_VERSION("Unsupported library version"),
    NSFW_RESTRICTED("Filtered by NSFW setting"),
    UNSIGNED("Unsigned APK"),
    MALFORMED("Malformed extension"),
    FAILED("Extension load crash"),
}

/**
 * Diagnostic payload describing why an extension failed to load, including root cause
 * and full stacktrace for extension maintainers.
 */
data class ExtensionLoadError(
    val name: String,
    val pkgName: String,
    val versionName: String,
    val libVersion: Double? = null,
    val reason: ExtensionLoadFailureReason,
    val message: String,
    val stackTrace: String? = null,
    val mediaTypeLabel: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

/**
 * Returns the deepest cause class and message for concise error reporting.
 */
fun Throwable.rootSummary(): String {
    val root = generateSequence(this) { it.cause }.lastOrNull() ?: this
    return listOfNotNull(root::class.simpleName, root.message)
        .filter { it.isNotBlank() }
        .joinToString(": ")
        .ifBlank { this::class.java.simpleName }
}

fun List<ExtensionLoadError>.withFailure(error: ExtensionLoadError): List<ExtensionLoadError> =
    filterNot { it.pkgName == error.pkgName } + error

fun List<ExtensionLoadError>.withoutPackage(pkgName: String): List<ExtensionLoadError> =
    filterNot { it.pkgName == pkgName }

