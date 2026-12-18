package eu.kanade.tachiyomi.source.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.OptionalDataException
import kotlin.time.Instant

/*
 * Source-model fields added with tachiyomix 1.6 and 1.7 are transient and written after the
 * default fields by private serialization hooks. That leaves the computed serialVersionUID
 * unchanged, so manga and chapters saved by earlier versions still load, with these fields at
 * their defaults. Each value is read in the order written; a stream from an older version simply
 * ends early, which reads as "not saved".
 */

internal fun ObjectOutputStream.writeMemo(memo: JsonObject?) {
    writeObject(memo?.takeIf { it.isNotEmpty() }?.toString())
}

internal fun ObjectInputStream.readMemo(): JsonObject? {
    val json = try {
        readObject() as? String
    } catch (_: OptionalDataException) {
        // Written before the memo was saved
        null
    } ?: return null
    return runCatching { Json.parseToJsonElement(json).jsonObject }.getOrNull()
}

// By constant name, so a tracker added later reads back as absent instead of failing the whole object
internal fun ObjectOutputStream.writeTrackers(trackers: Map<SManga.Tracker, String>?) {
    writeObject(trackers?.takeIf { it.isNotEmpty() }?.mapKeys { it.key.name }?.let(::HashMap))
}

internal fun ObjectInputStream.readTrackers(): Map<SManga.Tracker, String>? {
    val saved = try {
        readObject() as? Map<*, *>
    } catch (_: OptionalDataException) {
        // Written before trackers were saved
        null
    } ?: return null
    return saved.entries.mapNotNull { (key, value) ->
        val tracker = SManga.Tracker.entries.find { it.name == key } ?: return@mapNotNull null
        (value as? String)?.let { tracker to it }
    }.toMap().ifEmpty { null }
}

/** The tachiyomix 1.7 chapter fields that live outside the default serialized form. */
internal class ChapterExtras(
    val number: String?,
    val contentAccess: SChapter.ContentAccess?,
    val stats: SChapter.Stats,
    val hasMusic: Boolean,
)

internal fun ObjectOutputStream.writeChapterExtras(extras: ChapterExtras) {
    val json = buildJsonObject {
        extras.number?.let { put("number", it) }
        when (val access = extras.contentAccess) {
            null -> {}
            SChapter.ContentAccess.Open -> put("access", "open")
            SChapter.ContentAccess.Unlocked -> put("access", "unlocked")
            SChapter.ContentAccess.Locked -> put("access", "locked")
            is SChapter.ContentAccess.Scheduled -> {
                put("access", "scheduled")
                put("unlockAt", access.unlockAt.toEpochMilliseconds())
            }
        }
        extras.stats.views?.let { put("views", it) }
        extras.stats.likes?.let { put("likes", it) }
        if (extras.hasMusic) put("music", true)
    }
    writeObject(json.takeIf { it.isNotEmpty() }?.toString())
}

internal fun ObjectInputStream.readChapterExtras(): ChapterExtras {
    val json = try {
        (readObject() as? String)?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
    } catch (_: OptionalDataException) {
        // Written before these fields were saved
        null
    } ?: JsonObject(emptyMap())
    fun string(key: String) = json[key]?.jsonPrimitive?.takeIf { it.isString }?.content
    fun long(key: String) = json[key]?.jsonPrimitive?.longOrNull
    val access = when (string("access")) {
        "open" -> SChapter.ContentAccess.Open
        "unlocked" -> SChapter.ContentAccess.Unlocked
        "locked" -> SChapter.ContentAccess.Locked
        "scheduled" -> long("unlockAt")?.let { SChapter.ContentAccess.Scheduled(Instant.fromEpochMilliseconds(it)) }
        else -> null
    }
    return ChapterExtras(
        number = string("number"),
        contentAccess = access,
        stats = SChapter.Stats(views = long("views"), likes = long("likes")),
        hasMusic = json["music"]?.jsonPrimitive?.booleanOrNull == true,
    )
}

/**
 * The sortable value of a chapter number as tachiyomix 1.7 writes it: "12", "12.5", or "12a",
 * where a trailing letter counts as tenths ("12a" is 12.1). Null when it isn't a number.
 */
internal fun parseChapterNumber(number: String?): Float? {
    val text = number?.trim()?.ifEmpty { null } ?: return null
    val letter = text.last().takeIf { it.isLetter() }?.lowercaseChar()
    val value = text.removeSuffix(text.last().toString().takeIf { letter != null }.orEmpty()).toFloatOrNull()
        ?: return null
    val tenths = letter?.let { it - 'a' + 1 }
    return if (tenths != null && tenths in 1..9 && '.' !in text) value + tenths / 10f else value
}
