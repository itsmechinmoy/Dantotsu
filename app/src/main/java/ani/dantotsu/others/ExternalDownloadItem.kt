package ani.dantotsu.others

import ani.dantotsu.FileUrl

/** One file handed to an external downloader: the link with its headers, and the name to save it as. */
data class ExternalDownloadItem(
    val file: FileUrl,
    val fileName: String,
    /** A separate audio link the downloader merges with [file]. */
    val audioUrl: String? = null,
)
