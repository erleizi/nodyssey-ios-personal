package io.github.plaza.core.net

import io.github.plaza.core.toNSData
import okio.Buffer
import okio.buffer
import okio.use
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class NSDataSourceTest {
    @Test
    fun largeBodyIsReadAcrossChunkBoundariesWithoutTruncationOrReordering() {
        val bytes = ByteArray(65_537) { (it % 251).toByte() }
        val source = NSDataSource(bytes.toNSData())
        val sink = Buffer()
        var read = 0L
        while (true) {
            val count = source.read(sink, Long.MAX_VALUE)
            if (count == -1L) break
            read += count
        }
        assertEquals(bytes.size.toLong(), read)
        assertContentEquals(bytes, sink.readByteArray())
        source.close()
    }

    @Test
    fun smallReadsZeroReadsAndEofRespectTheSourceContract() {
        val source = NSDataSource(byteArrayOf(1, 2, 3).toNSData())
        val sink = Buffer()
        assertEquals(0L, source.read(sink, 0))
        assertEquals(1L, source.read(sink, 1))
        assertEquals(2L, source.read(sink, 10))
        assertEquals(0L, source.read(sink, 0))
        assertEquals(-1L, source.read(sink, 10))
        assertContentEquals(byteArrayOf(1, 2, 3), sink.readByteArray())
        source.close()
        source.close()
        assertFailsWith<IllegalStateException> { source.read(sink, 1) }
    }

    @Test
    fun emptyBodyWorksThroughTheBufferedSourceUsedByCoil() {
        NSDataSource(byteArrayOf().toNSData()).buffer().use { source ->
            assertEquals(true, source.exhausted())
            assertContentEquals(byteArrayOf(), source.readByteArray())
        }
    }

    @Test
    fun negativeReadsAreRejectedWithoutConsumingData() {
        NSDataSource(byteArrayOf(42).toNSData()).use { source ->
            val sink = Buffer()
            assertFailsWith<IllegalArgumentException> { source.read(sink, -1) }
            assertEquals(1L, source.read(sink, 1))
            assertEquals(42, sink.readByte().toInt())
        }
    }
}
