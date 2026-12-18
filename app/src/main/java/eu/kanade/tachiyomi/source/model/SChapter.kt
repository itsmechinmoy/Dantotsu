@file:Suppress("PropertyName")

package eu.kanade.tachiyomi.source.model

import kotlinx.serialization.json.JsonObject
import java.io.Serializable
import kotlin.time.Instant

interface SChapter : Serializable {

    var url: String

    var name: String

    /**
     * Volume number in string format.
     *
     * @since tachiyomix 1.7
     */
    var volume: String?
        get() = null
        set(_) {}

    var date_upload: Long

    var chapter_number: Float

    /**
     * Chapter number in string format.
     *
     * @since tachiyomix 1.7
     */
    var number: String?
        get() = if (chapter_number >= 0) {
            if (chapter_number % 1.0f == 0.0f) chapter_number.toInt().toString() else chapter_number.toString()
        } else null
        set(value) {
            val num = value?.toFloatOrNull()
            if (num != null) chapter_number = num
        }

    var scanlator: String?
        get() = scanlators.joinToString(", ").ifBlank { null }
        set(value) {
            scanlators = value?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() } ?: emptyList()
        }

    var scanlators: List<String>
        get() = emptyList()
        set(_) {}

    /**
     * Language of the chapter content.
     *
     * @since tachiyomix 1.7
     */
    var language: String?
        get() = null
        set(_) {}

    /**
     * Whether the chapter is currently locked or otherwise inaccessible.
     *
     * @since tachiyomix 1.7
     */
    var locked: Boolean
        get() = false
        set(_) {}

    /**
     * Whether the chapter can be read: open, unlocked by the user, locked, or locked until a time.
     *
     * @since tachiyomix 1.7
     */
    var contentAccess: ContentAccess
        get() = if (locked) ContentAccess.Locked else ContentAccess.Open
        set(value) {
            locked = value is ContentAccess.Locked || value is ContentAccess.Scheduled
        }

    /**
     * View and like counts on the source.
     *
     * @since tachiyomix 1.7
     */
    var stats: Stats
        get() = Stats()
        set(_) {}

    /**
     * Whether some pages of the chapter have music, given by [Page.musicKey].
     *
     * @since tachiyomix 1.7
     */
    var hasMusic: Boolean
        get() = false
        set(_) {}

    /**
     * Optional note associated with the chapter.
     *
     * @since tachiyomix 1.7
     */
    var note: String?
        get() = null
        set(_) {}

    /**
     * Extra metadata associated with the chapter.
     *
     * @since tachiyomix 1.6
     */
    var memo: JsonObject

    /**
     * Preview image of the chapter, when the source has one.
     *
     * @since tachiyomix 1.7
     */
    var thumbnail: Thumbnail?
        get() = null
        set(_) {}

    /**
     * @property url absolute URL of the image.
     * @property aspectRatio width divided by height.
     */
    class Thumbnail(val url: String, val aspectRatio: Double = 1.0) : Serializable

    data class Stats(
        val views: Long? = null,
        val likes: Long? = null,
    )

    sealed interface ContentAccess {
        /** Free to read. */
        data object Open : ContentAccess

        /** Paid or earned content the user has unlocked. */
        data object Unlocked : ContentAccess

        /** Not readable without unlocking it on the source. */
        data object Locked : ContentAccess

        /** Locked until [unlockAt], when it becomes free. */
        data class Scheduled(val unlockAt: Instant) : ContentAccess
    }

    fun copyFrom(other: SChapter) {
        name = other.name
        url = other.url
        date_upload = other.date_upload
        chapter_number = other.chapter_number
        number = other.number
        volume = other.volume
        scanlator = other.scanlator
        scanlators = other.scanlators
        language = other.language
        locked = other.locked
        contentAccess = other.contentAccess
        note = other.note
        stats = other.stats
        hasMusic = other.hasMusic
        memo = other.memo
        thumbnail = other.thumbnail
    }

    companion object {
        fun create(): SChapter {
            return SChapterImpl()
        }
    }
}
