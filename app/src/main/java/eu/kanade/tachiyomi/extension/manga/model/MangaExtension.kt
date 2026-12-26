package eu.kanade.tachiyomi.extension.manga.model

import android.graphics.drawable.Drawable
import eu.kanade.tachiyomi.source.MangaSource
import tachiyomi.domain.source.manga.model.MangaSourceData

import eu.kanade.tachiyomi.extension.model.BaseExtension
import eu.kanade.tachiyomi.extension.model.ExtensionContentWarning
import eu.kanade.tachiyomi.extension.model.InstalledExtension
import eu.kanade.tachiyomi.extension.model.RepoListing

sealed class MangaExtension : BaseExtension {

    data class Installed(
        override val name: String,
        override val pkgName: String,
        override val versionName: String,
        override val versionCode: Long,
        override val libVersion: Double,
        override val lang: String,
        override val isNsfw: Boolean,
        override val hasReadme: Boolean,
        override val hasChangelog: Boolean,
        val pkgFactory: String?,
        val sources: List<MangaSource>,
        val icon: Drawable?,
        override val hasUpdate: Boolean = false,
        override val isObsolete: Boolean = false,
        val isUnofficial: Boolean = false,
        override val repository: String? = null,
        val repoName: String? = null,
        override val signatures: List<String> = emptyList(),
        val migrators: List<eu.kanade.tachiyomi.source.SourceMigrator> = emptyList(),
        override val contentWarning: ExtensionContentWarning =
            if (isNsfw) ExtensionContentWarning.NSFW else ExtensionContentWarning.SAFE,
    ) : MangaExtension(), InstalledExtension

    data class Available(
        override val name: String,
        override val pkgName: String,
        override val versionName: String,
        override val versionCode: Long,
        override val libVersion: Double,
        override val lang: String,
        override val isNsfw: Boolean,
        override val hasReadme: Boolean,
        override val hasChangelog: Boolean,
        val sources: List<AvailableMangaSources>,
        val apkName: String,
        val iconUrl: String,
        override val repository: String,
        val repoName: String? = null,
        override val signingKey: String? = null,
        override val contentWarning: ExtensionContentWarning =
            if (isNsfw) ExtensionContentWarning.NSFW else ExtensionContentWarning.SAFE,
    ) : MangaExtension(), RepoListing

    data class Untrusted(
        override val name: String,
        override val pkgName: String,
        override val versionName: String,
        override val versionCode: Long,
        override val libVersion: Double,
        val signatureHash: String,
        override val lang: String? = null,
        override val isNsfw: Boolean = false,
        override val hasReadme: Boolean = false,
        override val hasChangelog: Boolean = false,
        override val contentWarning: ExtensionContentWarning =
            if (isNsfw) ExtensionContentWarning.NSFW else ExtensionContentWarning.SAFE,
    ) : MangaExtension()
}

data class AvailableMangaSources(
    val id: Long,
    val lang: String,
    val name: String,
    val baseUrl: String,
) {
    fun toSourceData(): MangaSourceData {
        return MangaSourceData(
            id = this.id,
            lang = this.lang,
            name = this.name,
        )
    }
}
