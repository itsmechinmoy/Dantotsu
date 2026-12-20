package ani.dantotsu.media.novel.novelreader

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.system.Os
import android.system.OsConstants
import ani.dantotsu.util.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.LocalizedString
import org.readium.r2.shared.publication.Manifest
import org.readium.r2.shared.publication.Metadata
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.PerResourcePositionsService
import org.readium.r2.shared.util.AbsoluteUrl
import org.readium.r2.shared.util.Try
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.data.Container
import org.readium.r2.shared.util.data.ReadError
import org.readium.r2.shared.util.getEquivalent
import org.readium.r2.shared.util.mediatype.MediaType
import org.readium.r2.shared.util.resource.Resource
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import kotlin.concurrent.thread

/**
 * Opens a CBZ / CBR / CB7 comic (whatever its extension says) without unpacking it first.
 *
 * Readium reads no RAR or 7z, and opening a big CBZ through it is slow. Instead this lists the
 * pages from the archive headers (libarchive skips the image data, so it is quick), unpacks a
 * page the moment the reader asks for it, and unpacks the rest in order in the background into
 * the cache. A ZIP that holds a book (EPUB, zipped FB2) is left to Readium.
 */
object ComicArchivePublication {

    private val RAR_MAGIC = byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07) // "Rar!\x1A\x07"
    private val SEVEN_ZIP_MAGIC = byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C)
    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04) // "PK\x03\x04"

    /** Entries that make a ZIP a book (EPUB, zipped FB2 / HTML) rather than a comic. */
    private val BOOK_EXTENSIONS = setOf("opf", "ncx", "xhtml", "html", "htm", "fb2")

    private val IMAGE_TYPES = mapOf(
        "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png", "webp" to "image/webp",
        "gif" to "image/gif", "bmp" to "image/bmp", "avif" to "image/avif", "jxl" to "image/jxl",
        "tif" to "image/tiff", "tiff" to "image/tiff",
    )

    /**
     * The publication for [uri] when it is a comic archive (CBZ, CBR, CB7, also misnamed), or
     * null for any other file, an EPUB included.
     */
    fun openIfArchive(context: Context, uri: Uri): Publication? {
        val isZip = when (archiveKind(context, uri)) {
            ArchiveKind.ZIP -> true
            ArchiveKind.RAR_OR_7Z -> false
            null -> return null
        }

        val (displayName, reportedSize) = queryNameAndSize(context, uri)
        val title = (displayName ?: uri.lastPathSegment ?: "Comic")
            .substringAfterLast('/').substringBeforeLast('.')
        val root = File(context.cacheDir, "comic_pages")
        val pageDir = File(root, "$uri|$reportedSize".hashCode().toUInt().toString(16))
        val hadPageDir = pageDir.exists()
        pageDir.mkdirs()

        val source = MappedArchive.open(context, uri, pageDir)
        val listing = try {
            source.listPages()
        } catch (e: Throwable) {
            source.release()
            if (isZip) {
                // leave a ZIP this reader cannot list to Readium
                if (!hadPageDir) pageDir.deleteRecursively()
                return null
            }
            throw e
        }
        if (isZip && (listing.isBook || listing.pages.isEmpty())) {
            source.release()
            if (!hadPageDir) pageDir.deleteRecursively()
            return null
        }
        val pages = listing.pages
        if (pages.isEmpty()) {
            source.release()
            error("No images found in the archive")
        }
        // only the open comic keeps its unpacked pages
        root.listFiles()?.forEach { if (it != pageDir) it.deleteRecursively() }

        val container = ArchivePageContainer(source, pages, pageDir)
        val links = pages.mapIndexed { i, page ->
            Link(
                href = page.url,
                mediaType = page.mediaType,
                rels = if (i == 0) setOf("cover") else emptySet()
            )
        }
        val manifest = Manifest(
            metadata = Metadata(
                conformsTo = setOf(Publication.Profile.DIVINA),
                localizedTitle = LocalizedString(title)
            ),
            readingOrder = links
        )
        container.startPrefetch()
        return Publication(
            manifest = manifest,
            container = container,
            servicesBuilder = Publication.ServicesBuilder(
                positions = PerResourcePositionsService.createFactory(MediaType("image/*")!!)
            )
        )
    }

    private enum class ArchiveKind { ZIP, RAR_OR_7Z }

    private fun archiveKind(context: Context, uri: Uri): ArchiveKind? {
        val header = ByteArray(6)
        val read = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                var total = 0
                while (total < header.size) {
                    val n = input.read(header, total, header.size - total)
                    if (n < 0) break
                    total += n
                }
                total
            } ?: 0
        }.getOrDefault(0)
        return when {
            read < ZIP_MAGIC.size -> null
            header.copyOf(ZIP_MAGIC.size).contentEquals(ZIP_MAGIC) -> ArchiveKind.ZIP
            read < header.size -> null
            header.contentEquals(RAR_MAGIC) || header.contentEquals(SEVEN_ZIP_MAGIC) -> ArchiveKind.RAR_OR_7Z
            else -> null
        }
    }

    private fun queryNameAndSize(context: Context, uri: Uri): Pair<String?, Long> {
        if (uri.scheme == "file") {
            val file = File(uri.path ?: "")
            return file.name to file.length()
        }
        return runCatching {
            context.contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null
            )?.use { c ->
                if (!c.moveToFirst()) return@use null
                val name = c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let(c::getString)
                val size = c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 }?.let(c::getLong) ?: -1L
                name to size
            }
        }.getOrNull() ?: (null to -1L)
    }

    internal class Listing(val pages: List<Page>, val isBook: Boolean)

    internal class Page(
        val name: String,
        /** Position of the entry among all archive headers, to find it again. */
        val headerIndex: Int,
        val size: Long,
        val mediaType: MediaType,
        val url: Url,
    )

    /**
     * The archive file mapped into memory. Every reader opens its own libarchive handle on the
     * mapping (a handle is not thread safe, the mapping is read only). The mapping is released
     * only once no handle uses it.
     */
    internal class MappedArchive private constructor(private val address: Long, private val size: Long) {
        private var users = 0

        @Volatile
        var released = false
            private set

        /** Runs [block] with a fresh handle; null once the archive is released. */
        fun <T> withHandle(block: (Long) -> T): T? {
            synchronized(this) {
                if (released) return null
                users++
            }
            try {
                val archive = Archive.readNew()
                try {
                    Archive.setCharset(archive, Charsets.UTF_8.name().toByteArray())
                    Archive.readSupportFilterAll(archive)
                    Archive.readSupportFormatAll(archive)
                    Archive.readOpenMemoryUnsafe(archive, address, size)
                    return block(archive)
                } finally {
                    Archive.readFree(archive)
                }
            } finally {
                val unmap = synchronized(this) { --users == 0 && released }
                if (unmap) unmap()
            }
        }

        private fun unmap() {
            runCatching { Os.munmap(address, size) }
        }

        fun listPages(): Listing = withHandle { archive ->
            val pages = mutableListOf<Page>()
            val seen = HashSet<String>()
            var isBook = false
            var headerIndex = -1
            while (true) {
                // reading the next header skips the image data of the previous one
                val entry = Archive.readNextHeader(archive).takeUnless { it == 0L } ?: break
                headerIndex++
                if (ArchiveEntry.filetype(entry) != ArchiveEntry.AE_IFREG) continue
                val name = ArchiveEntry.pathnameUtf8(entry)
                    ?: ArchiveEntry.pathname(entry)?.decodeToString() ?: continue
                val fileName = name.substringAfterLast('/')
                val extension = fileName.substringAfterLast('.', "").lowercase()
                if (extension in BOOK_EXTENSIONS || name.equals("META-INF/container.xml", ignoreCase = true)) {
                    isBook = true
                    break
                }
                if (fileName.startsWith('.') || name.startsWith("__MACOSX")) continue
                val type = IMAGE_TYPES[extension] ?: continue
                val url = Url.fromDecodedPath(name) ?: continue
                if (!seen.add(name)) continue
                pages += Page(
                    name = name,
                    headerIndex = headerIndex,
                    size = if (ArchiveEntry.sizeIsSet(entry)) ArchiveEntry.size(entry) else -1L,
                    mediaType = MediaType(type) ?: MediaType.BINARY,
                    url = url,
                )
            }
            // same page order as Readium's own comic parser (by path)
            Listing(pages.sortedBy { it.url.toString() }, isBook)
        } ?: Listing(emptyList(), isBook = false)

        /** Releases the mapping now, or when the last handle in use is done; never blocks. */
        fun release() {
            val unmap = synchronized(this) {
                if (released) return
                released = true
                users == 0
            }
            if (unmap) unmap()
        }

        companion object {
            fun open(context: Context, uri: Uri, workDir: File): MappedArchive {
                var pfd = context.contentResolver.openFileDescriptor(uri, "r")
                    ?: error("Cannot open $uri")
                if (pfd.statSize <= 0) {
                    // a provider that only streams (no real file): keep a local copy to map
                    pfd.close()
                    val copy = File(workDir, "source")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        copy.outputStream().use { input.copyTo(it, 1 shl 16) }
                    } ?: error("Cannot read $uri")
                    pfd = ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY)
                }
                return pfd.use {
                    val size = it.statSize
                    val address = Os.mmap(0, size, OsConstants.PROT_READ, OsConstants.MAP_PRIVATE, it.fileDescriptor, 0)
                    MappedArchive(address, size)
                }
            }
        }
    }

    /** Serves the pages to Readium, unpacking each one into [pageDir] the first time it is read. */
    internal class ArchivePageContainer(
        private val source: MappedArchive,
        private val pages: List<Page>,
        private val pageDir: File,
    ) : Container<Resource> {

        private val pageLocks = Array(pages.size) { Any() }
        private val byUrl: Map<Url, Int> = pages.withIndex().associate { it.value.url to it.index }
        private val byHeader: Map<Int, Int> = pages.withIndex().associate { it.value.headerIndex to it.index }

        override val entries: Set<Url> = pages.mapTo(LinkedHashSet()) { it.url }

        override fun get(url: Url): Resource? = byUrl.getEquivalent(url)?.let { PageResource(it) }

        override fun close() = source.release()

        private fun pageFile(index: Int) = File(pageDir, index.toString())

        /** Unpacks the pages in order, so pages ahead of the reader are usually ready. */
        fun startPrefetch() {
            thread(name = "comic-archive-prefetch", isDaemon = true) {
                runCatching {
                    source.withHandle { archive ->
                        var headerIndex = -1
                        while (!source.released) {
                            Archive.readNextHeader(archive).takeUnless { it == 0L } ?: break
                            headerIndex++
                            val index = byHeader[headerIndex] ?: continue
                            synchronized(pageLocks[index]) {
                                if (!pageFile(index).exists()) writePage(archive, index)
                            }
                        }
                    }
                }.onFailure { Logger.log(it) }
            }
        }

        /** The unpacked page, extracting it now when the background pass has not reached it yet. */
        fun extract(index: Int): File {
            val file = pageFile(index)
            if (file.exists()) return file
            synchronized(pageLocks[index]) {
                if (file.exists()) return file
                source.withHandle { archive ->
                    val target = pages[index].headerIndex
                    var headerIndex = -1
                    while (headerIndex < target) {
                        Archive.readNextHeader(archive).takeUnless { it == 0L }
                            ?: error("Page ${pages[index].name} not found")
                        headerIndex++
                    }
                    writePage(archive, index)
                } ?: error("Archive closed")
            }
            return file
        }

        /** Writes the entry the handle is positioned at, then moves it in place whole. */
        private fun writePage(archive: Long, index: Int) {
            val tmp = File(pageDir, "$index.tmp")
            ParcelFileDescriptor.open(
                tmp,
                ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
            ).use { Archive.readDataIntoFd(archive, it.fd) }
            if (!tmp.renameTo(pageFile(index))) {
                tmp.delete()
                error("Cannot store page ${pages[index].name}")
            }
        }

        private inner class PageResource(private val index: Int) : Resource {
            override val sourceUrl: AbsoluteUrl? = null

            override suspend fun properties(): Try<Resource.Properties, ReadError> =
                Try.success(Resource.Properties())

            override suspend fun length(): Try<Long, ReadError> {
                val known = pages[index].size
                if (known >= 0) return Try.success(known)
                return readCatching { extract(index).length() }
            }

            override suspend fun read(range: LongRange?): Try<ByteArray, ReadError> = readCatching {
                val file = extract(index)
                if (range == null) {
                    FileInputStream(file).use { it.readBytes() }
                } else {
                    RandomAccessFile(file, "r").use { raf ->
                        val start = range.first.coerceAtLeast(0)
                        val end = minOf(range.last, raf.length() - 1)
                        if (start > end) return@use ByteArray(0)
                        val bytes = ByteArray((end - start + 1).toInt())
                        raf.seek(start)
                        raf.readFully(bytes)
                        bytes
                    }
                }
            }

            override fun close() {}

            private suspend fun <T> readCatching(block: () -> T): Try<T, ReadError> =
                withContext(Dispatchers.IO) {
                    try {
                        Try.success(block())
                    } catch (e: Exception) {
                        Logger.log(e)
                        Try.failure(ReadError.Decoding(e))
                    }
                }
        }
    }
}
