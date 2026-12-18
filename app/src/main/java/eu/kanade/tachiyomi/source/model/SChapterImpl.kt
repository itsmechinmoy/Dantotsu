@file:Suppress("PropertyName")

package eu.kanade.tachiyomi.source.model

import kotlinx.serialization.json.JsonObject
import java.io.ObjectInputStream
import java.io.ObjectOutputStream

class SChapterImpl : SChapter {

    override lateinit var url: String

    override lateinit var name: String

    override var volume: String? = null

    override var date_upload: Long = 0

    override var chapter_number: Float = -1f

    // The source's own number when it gave one (tachiyomix 1.7 allows "12a"); chapter_number keeps
    // the value the app sorts by. Saved by the hooks below so the serialVersionUID stays the same.
    @Transient
    private var rawNumber: String? = null

    override var number: String?
        get() = rawNumber ?: if (chapter_number >= 0) {
            if (chapter_number % 1.0f == 0.0f) chapter_number.toInt().toString() else chapter_number.toString()
        } else null
        set(value) {
            val number = value?.trim()?.ifEmpty { null }
            rawNumber = number?.takeIf { it.toFloatOrNull() == null && parseChapterNumber(it) != null }
            parseChapterNumber(number)?.let { chapter_number = it }
        }

    override var scanlator: String?
        get() = scanlators.joinToString(", ").ifBlank { null }
        set(value) {
            scanlators = value?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() } ?: emptyList()
        }

    override var scanlators: List<String> = emptyList()

    override var language: String? = null

    override var locked: Boolean = false
        set(value) {
            field = value
            // A plain locked flag replaces any finer access state set before it
            _contentAccess = null
        }

    @Transient
    private var _contentAccess: SChapter.ContentAccess? = null

    override var contentAccess: SChapter.ContentAccess
        get() = _contentAccess ?: if (locked) SChapter.ContentAccess.Locked else SChapter.ContentAccess.Open
        set(value) {
            locked = value is SChapter.ContentAccess.Locked || value is SChapter.ContentAccess.Scheduled
            _contentAccess = value
        }

    @Transient
    override var stats: SChapter.Stats = SChapter.Stats()

    @Transient
    override var hasMusic: Boolean = false

    override var note: String? = null

    override var thumbnail: SChapter.Thumbnail? = null

    @Transient
    private var _memo: JsonObject? = JsonObject(emptyMap())

    override var memo: JsonObject
        get() = _memo ?: JsonObject(emptyMap())
        set(value) {
            _memo = value
        }

    private fun writeObject(out: ObjectOutputStream) {
        out.defaultWriteObject()
        out.writeMemo(_memo)
        out.writeChapterExtras(ChapterExtras(rawNumber, _contentAccess, stats, hasMusic))
    }

    private fun readObject(input: ObjectInputStream) {
        input.defaultReadObject()
        _memo = input.readMemo() ?: JsonObject(emptyMap())
        val extras = input.readChapterExtras()
        rawNumber = extras.number
        _contentAccess = extras.contentAccess
        stats = extras.stats
        hasMusic = extras.hasMusic
    }
}
