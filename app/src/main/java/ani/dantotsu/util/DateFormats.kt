package ani.dantotsu.util

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** java.time based replacements for one-off `SimpleDateFormat(...).format(Date())` calls. */
fun formatNow(pattern: String, locale: Locale = Locale.getDefault()): String =
    LocalDateTime.now().format(DateTimeFormatter.ofPattern(pattern, locale))

fun formatEpochMillis(millis: Long, pattern: String, locale: Locale = Locale.getDefault()): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern(pattern, locale))
