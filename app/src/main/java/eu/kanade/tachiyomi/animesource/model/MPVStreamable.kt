package eu.kanade.tachiyomi.animesource.model

import java.nio.ByteBuffer

/**
 * Custom stream source provided by extensions to supply raw video bytes (e.g. via OkHttp) to libmpv.
 *
 * @since extensions-lib 18
 */
interface MPVStreamable {
    fun read(buffer: ByteBuffer): Int
    fun seek(position: Long): Long
    fun size(): Long
    fun cancel()
    fun close()
}
