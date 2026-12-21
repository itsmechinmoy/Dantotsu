package ani.dantotsu.others

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import androidx.core.content.ContextCompat
import ani.dantotsu.FileUrl
import ani.dantotsu.R
import ani.dantotsu.currContext
import ani.dantotsu.defaultHeaders
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.parsers.Book
import ani.dantotsu.parsers.Subtitle
import ani.dantotsu.parsers.SubtitleType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import eu.kanade.tachiyomi.animesource.model.Track
import java.io.File

object Download {
    private val INVALID_CHARS = "[\\\\/:*?\"<>|]".toRegex()

    @Suppress("DEPRECATION")
    private fun isPackageInstalled(packageName: String, packageManager: PackageManager): Boolean {
        return try {
            packageManager.getPackageInfo(packageName, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun getDownloadDir(context: Context): File {
        val direct = File("storage/emulated/0/${Environment.DIRECTORY_DOWNLOADS}/Dantotsu/")
        if (!direct.exists()) direct.mkdirs()
        return direct
    }

    /**
     * Sends [episode]'s selected video to the external downloader. 1DM's SDK also gets the
     * chosen [subtitles], saved next to the video under a matching name, and the first of
     * [audioTracks] as a separate audio link for 1DM to merge.
     */
    fun download(
        context: Context,
        episode: Episode,
        animeTitle: String,
        subtitles: List<Subtitle> = emptyList(),
        audioTracks: List<Track> = emptyList(),
    ) {
        toast(context.getString(R.string.downloading))
        val extractor =
            episode.extractors?.find { it.server.name == episode.selectedExtractor } ?: return
        val video =
            if (extractor.videos.size > episode.selectedVideo) extractor.videos[episode.selectedVideo] else return
        val aTitle = animeTitle.replace(INVALID_CHARS, "")
        val title =
            "Episode ${episode.number}${if (episode.title != null) " - ${episode.title}" else ""}".replace(
                INVALID_CHARS,
                ""
            )

        val folder = "/Anime/${aTitle}/"
        val baseName = "$title${if (video.size != null) "(${video.size}p)" else ""}"
        val extras = subtitleItems(baseName, subtitles)
        download(context, video.file, "$baseName.mp4", folder, extras, audioTracks.firstOrNull()?.url)
    }

    /** One item per subtitle, named `<video name>.<language>.<ext>` so players pick it up. */
    private fun subtitleItems(baseName: String, subtitles: List<Subtitle>): List<ExternalDownloadItem> {
        val used = mutableSetOf<String>()
        return subtitles.filter { it.file.url.startsWith("http") }.map { sub ->
            val lang = sub.language.replace(INVALID_CHARS, "").trim().ifEmpty { "sub" }
            val ext = when (sub.type) {
                SubtitleType.VTT -> "vtt"
                SubtitleType.ASS -> "ass"
                SubtitleType.SRT -> "srt"
                SubtitleType.UNKNOWN -> sub.file.url.substringBefore('?').substringAfterLast('.', "")
                    .lowercase().takeIf { it in setOf("vtt", "srt", "ass", "ssa") } ?: "srt"
            }
            var name = "$baseName.$lang.$ext"
            var n = 2
            while (!used.add(name)) name = "$baseName.$lang ${n++}.$ext"
            ExternalDownloadItem(sub.file, name)
        }
    }

    fun download(context: Context, book: Book, pos: Int, novelTitle: String) {
        toast(currContext()?.getString(R.string.downloading))
        val nTitle = novelTitle.replace(INVALID_CHARS, "")
        val title = book.name.replace(INVALID_CHARS, "")

        val folder = "/Novel/${nTitle}/"
        val fileName = "$title.epub"
        val file = book.links[pos]
        download(context, file, fileName, folder)
    }

    fun download(
        context: Context,
        file: FileUrl,
        fileName: String,
        folder: String,
        extras: List<ExternalDownloadItem> = emptyList(),
        audioUrl: String? = null,
    ) {
        if (PrefManager.getVal<Boolean>(PrefName.DownloadWifiOnly) && !ani.dantotsu.isWifiConnected(context)) {
            toast(context.getString(R.string.download_wifi_only_warning))
            return
        }
        if (!file.url.startsWith("http"))
            toast(context.getString(R.string.invalid_url))
        else
            when (PrefManager.getVal(PrefName.DownloadManager) as Int) {
                2 -> adm(context, file, fileName, folder)
                else -> oneDM(context, file, fileName, folder, extras, audioUrl)
            }
    }

    private fun oneDM(
        context: Context,
        file: FileUrl,
        fileName: String,
        folder: String,
        extras: List<ExternalDownloadItem>,
        audioUrl: String?,
    ) {
        val video = ExternalDownloadItem(file.withDefaultHeaders(), fileName, audioUrl)
        val subfolder = "Dantotsu/" + folder.trim('/')
        val wifiOnly = PrefManager.getVal<Boolean>(PrefName.DownloadWifiOnly)
        OneDmSdk.add(context, subfolder, listOf(video) + extras.map { it.copy(file = it.file.withDefaultHeaders()) }, wifiOnly) {
            oneDMIntent(context, file, fileName)
        }
    }

    private fun FileUrl.withDefaultHeaders() = FileUrl(url, defaultHeaders + headers)

    /** The pre-SDK way in: older 1DM builds and ADM Lite. Sends only the link and its headers. */
    private fun oneDMIntent(context: Context, file: FileUrl, fileName: String) {
        val appName =
            if (isPackageInstalled("idm.internet.download.manager.plus", context.packageManager)) {
                "idm.internet.download.manager.plus"
            } else if (isPackageInstalled(
                    "idm.internet.download.manager",
                    context.packageManager
                )
            ) {
                "idm.internet.download.manager"
            } else if (isPackageInstalled(
                    "idm.internet.download.manager.adm.lite",
                    context.packageManager
                )
            ) {
                "idm.internet.download.manager.adm.lite"
            } else {
                ""
            }
        if (appName.isNotEmpty()) {
            val bundle = Bundle()
            defaultHeaders.forEach { a -> bundle.putString(a.key, a.value) }
            file.headers.forEach { a -> bundle.putString(a.key, a.value) }
            // documentation: https://www.apps2sd.info/idmp/faq?id=35
            val intent = Intent(Intent.ACTION_VIEW).apply {
                component = ComponentName(appName, "idm.internet.download.manager.Downloader")
                data = Uri.parse(file.url)
                putExtra("extra_headers", bundle)
                putExtra("extra_filename", fileName)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ContextCompat.startActivity(context, intent, null)
        } else {
            ContextCompat.startActivity(
                context,
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("market://details?id=idm.internet.download.manager")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                null
            )
            toast(currContext()?.getString(R.string.install_1dm))
        }
    }

    private fun adm(context: Context, file: FileUrl, fileName: String, folder: String) {
        if (isPackageInstalled("com.dv.adm", context.packageManager)) {
            val bundle = Bundle()
            defaultHeaders.forEach { a -> bundle.putString(a.key, a.value) }
            file.headers.forEach { a -> bundle.putString(a.key, a.value) }
            // unofficial documentation: https://pastebin.com/ScDNr2if (there is no official documentation)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                component = ComponentName("com.dv.adm", "com.dv.adm.AEditor")
                putExtra("com.dv.get.ACTION_LIST_ADD", "${file.url}<info>$fileName")
                putExtra("com.dv.get.ACTION_LIST_PATH", "${getDownloadDir(context)}$folder")
                putExtra("android.media.intent.extra.HTTP_HEADERS", bundle)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            ContextCompat.startActivity(context, intent, null)
        } else {
            ContextCompat.startActivity(
                context,
                Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.dv.adm")).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK
                ),
                null
            )
            toast(currContext()?.getString(R.string.install_adm))
        }
    }
}
