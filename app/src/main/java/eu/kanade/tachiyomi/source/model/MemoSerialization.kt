package eu.kanade.tachiyomi.source.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.OptionalDataException

/*
 * JsonObject is not java.io.Serializable, so the memo field stays transient and is written after
 * the default fields as a JSON string. Keeping the field transient and the hooks private leaves the
 * computed serialVersionUID unchanged, so manga and chapters saved by earlier versions still load
 * (with an empty memo). Extensions such as MangaFire keep the data they need to load pages in memo.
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
