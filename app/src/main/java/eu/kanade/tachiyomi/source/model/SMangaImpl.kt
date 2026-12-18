@file:Suppress("PropertyName")

package eu.kanade.tachiyomi.source.model

import kotlinx.serialization.json.JsonObject
import java.io.ObjectInputStream
import java.io.ObjectOutputStream

class SMangaImpl : SManga {

    override lateinit var url: String

    override lateinit var title: String

    override var altTitles: List<String> = emptyList()

    override var artist: String? = null

    override var author: String? = null

    override var description: String? = null

    override var genre: String? = null
        set(value) {
            field = value
            _genres = null
        }

    @Transient
    private var _genres: List<String>? = null

    override var genres: List<String>
        get() {
            return _genres ?: genre?.split(", ")?.map { it.trim() }?.filterNot { it.isBlank() }?.distinct().orEmpty()
        }
        set(value) {
            _genres = value
            genre = value.joinToString(", ")
        }

    override var status: Int = 0

    override var thumbnail_url: String? = null

    override var banner: String? = null

    override var language: String? = null

    override var contentRating: SManga.ContentRating? = null

    // 1.7 members: transient (their classes are not java.io.Serializable) and not saved, since a
    // manga is only ever saved by its url and title
    @Transient
    override var originalLanguage: String? = null

    @Transient
    override var rating: SManga.Rating? = null

    override var score: Int?
        get() = rating?.score
        set(value) {
            rating = value?.let { SManga.Rating(it, rating?.votes) }
        }

    @Transient
    override var externalLinks: List<SManga.ExternalLink> = emptyList()

    @Transient
    override var extraInfo: List<SManga.ExtraInfo> = emptyList()

    @Transient
    override var stats: SManga.Stats = SManga.Stats()

    override var readingMode: SManga.ReadingMode? = null

    // Transient and written by the hooks below, so the serialVersionUID of saved manga stays the same
    @Transient
    private var _trackers: Map<SManga.Tracker, String>? = null

    override var trackers: Map<SManga.Tracker, String>
        get() = _trackers.orEmpty()
        set(value) {
            _trackers = value.takeIf { it.isNotEmpty() }
        }

    override var update_strategy: UpdateStrategy = UpdateStrategy.ALWAYS_UPDATE

    override var initialized: Boolean = false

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
        out.writeTrackers(_trackers)
    }

    private fun readObject(input: ObjectInputStream) {
        input.defaultReadObject()
        _memo = input.readMemo() ?: JsonObject(emptyMap())
        _trackers = input.readTrackers()
    }
}
