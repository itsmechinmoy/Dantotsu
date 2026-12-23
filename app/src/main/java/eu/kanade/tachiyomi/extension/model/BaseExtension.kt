package eu.kanade.tachiyomi.extension.model

enum class ExtensionContentWarning {
    SAFE,
    MIXED,
    NSFW;

    val isRestricted: Boolean
        get() = this != SAFE

    fun badgeLabel(): String = when (this) {
        SAFE -> ""
        MIXED -> "(Mixed)"
        NSFW -> "(18+)"
    }
}

interface BaseExtension {
    val name: String
    val pkgName: String
    val versionName: String
    val versionCode: Long
    val libVersion: Double
    val lang: String?
    val isNsfw: Boolean
    val contentWarning: ExtensionContentWarning
        get() = if (isNsfw) ExtensionContentWarning.NSFW else ExtensionContentWarning.SAFE
    val hasReadme: Boolean
    val hasChangelog: Boolean
}

/** An extension on the device. */
interface InstalledExtension : BaseExtension {
    /** SHA-256 digests of the certificates its apk is signed with. */
    val signatures: List<String>
    val hasUpdate: Boolean

    /** Orphaned: the repo it came from no longer has it, so it gets no more updates. */
    val isObsolete: Boolean
    val repository: String?
}

/** An extension as a repo lists it. */
interface RepoListing : BaseExtension {
    /** SHA-256 digest of the certificate the repo signs with, null when it doesn't publish one. */
    val signingKey: String?
    val repository: String
}
