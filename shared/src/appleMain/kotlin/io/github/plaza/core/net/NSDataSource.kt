@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.plaza.core.net

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.plus
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import okio.Buffer
import okio.Source
import okio.Timeout
import platform.Foundation.NSData
import platform.posix.memcpy

/**
 * A closeable view of an NSURLSession body. Only one 8 KiB scratch array crosses the Native boundary,
 * not a second, image-sized ByteArray followed by a third full copy in an Okio Buffer. Coil can drain
 * this directly to its disk cache. NSURLSession still holds the completed NSData until close.
 */
class NSDataSource(data: NSData) : Source {
    private var data: NSData? = data
    private var scratch: ByteArray? = ByteArray(8_192)
    private var position = 0L

    override fun read(sink: Buffer, byteCount: Long): Long {
        require(byteCount >= 0) { "byteCount < 0" }
        val current = checkNotNull(data) { "Source is closed" }
        if (byteCount == 0L) return 0
        val remaining = current.length.toLong() - position
        if (remaining == 0L) return -1
        val bytes = checkNotNull(scratch)
        val count = minOf(byteCount, remaining, bytes.size.toLong()).toInt()
        bytes.usePinned { pinned ->
            memcpy(
                pinned.addressOf(0),
                requireNotNull(current.bytes).reinterpret<ByteVar>() + position,
                count.toULong(),
            )
        }
        sink.write(bytes, 0, count)
        position += count
        return count.toLong()
    }

    override fun timeout(): Timeout = Timeout.NONE

    override fun close() {
        data = null
        scratch = null
    }
}
