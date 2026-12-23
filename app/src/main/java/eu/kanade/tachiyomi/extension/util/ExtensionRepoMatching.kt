package eu.kanade.tachiyomi.extension.util

import ani.dantotsu.parsers.ExtensionRepoMetaHelper
import eu.kanade.tachiyomi.extension.model.InstalledExtension
import eu.kanade.tachiyomi.extension.model.RepoListing

/** A repo the user added, and the key its extensions are signed with when it publishes one. */
data class ExtensionRepo(val url: String, val signingKey: String?)

/** What the added repos list, and which of them could and could not be read. */
data class RepoFetch<T>(
    val listings: List<T> = emptyList(),
    val loaded: List<ExtensionRepo> = emptyList(),
    val failed: List<ExtensionRepo> = emptyList(),
)

private fun isSameRepo(url: String, other: String?): Boolean =
    other != null && ExtensionRepoMetaHelper.cleanRepoKey(url) == ExtensionRepoMetaHelper.cleanRepoKey(other)

/**
 * Whether [listing] is this extension, from a repo whose apks can replace it. Android refuses an
 * apk signed with another key. Only the package name is compared when either key is unknown.
 */
fun InstalledExtension.matches(listing: RepoListing): Boolean =
    listing.pkgName == pkgName &&
        (listing.signingKey == null || signatures.isEmpty() || listing.signingKey in signatures)

/** The newest listing this extension can update to, from its own repo when several have it. */
fun <T : RepoListing> InstalledExtension.findListing(listings: List<T>): T? {
    val matching = listings.filter { matches(it) }
    return matching.filter { it.signingKey != null }.ifEmpty { matching }
        .maxWithOrNull(
            compareBy<T>({ it.versionCode }, { it.libVersion }, { isSameRepo(it.repository, repository) })
        )
}

fun InstalledExtension.isOlderThan(listing: RepoListing): Boolean {
    if (listing.versionName.isNotBlank() && listing.versionName == versionName) return false
    return listing.versionCode > versionCode || listing.libVersion > libVersion + 0.001
}

/**
 * Whether this extension, which no repo in [fetch] lists, is orphaned. While a repo it may come from
 * can't be read the last known answer stays, and one that never came from a repo is not orphaned.
 */
fun InstalledExtension.isOrphanedIn(fetch: RepoFetch<*>): Boolean {
    if (fetch.failed.any { mayComeFrom(it, fetch) }) return isObsolete
    return repository != null || fetch.loaded.any { it.signingKey in signatures }
}

private fun InstalledExtension.mayComeFrom(failed: ExtensionRepo, fetch: RepoFetch<*>): Boolean {
    if (isSameRepo(failed.url, repository) || failed.signingKey in signatures) return true
    val keysUnknown = failed.signingKey == null || signatures.isEmpty()
    return keysUnknown && fetch.loaded.none { isSameRepo(it.url, repository) }
}

/** Repos sharing a key serve the same apks, so only the newest of their listings is kept. */
fun <T : RepoListing> List<T>.mergeSharedKeys(): List<T> =
    groupBy { it.pkgName to (it.signingKey ?: it.repository) }.values
        .map { same -> same.maxWith(compareBy({ it.versionCode }, { it.libVersion })) }
