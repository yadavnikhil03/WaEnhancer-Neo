package com.wmods.wppenhacer.xposed.features.media

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

class ParallelInputStreamTest {
    private val data = Random(1).nextBytes(10_250)

    private fun range(offset: Long, size: Int) =
        data.copyOfRange(offset.toInt(), offset.toInt() + size)

    private fun open(chunkSize: Int = 1000, fetch: (Long, Int) -> ByteArray) =
        ParallelInputStream(ByteArrayInputStream(data), data.size.toLong(), 4, chunkSize, fetch)

    @Test fun joinsChunksInOrder() {
        open { offset, size ->
            Thread.sleep(Random.nextLong(5))
            range(offset, size)
        }.use { assertArrayEquals(data, it.readBytes()) }
    }

    @Test fun readsByteByByte() {
        open(fetch = ::range).use { stream ->
            data.forEach { assertEquals(it.toInt() and 0xFF, stream.read()) }
            assertEquals(-1, stream.read())
        }
    }

    @Test fun handlesExactMultipleAndSingleChunk() {
        for (chunkSize in listOf(1025, 10_250, 20_000)) {
            open(chunkSize, ::range).use { assertArrayEquals(data, it.readBytes()) }
        }
    }

    @Test fun usesOriginalConnectionWhenRangesFail() {
        open { _, _ -> throw IOException("no ranges") }
            .use { assertArrayEquals(data, it.readBytes()) }
    }

    @Test fun retriesALaterChunkOnce() {
        val failures = AtomicInteger()
        open { offset, size ->
            if (offset == 5000L && failures.getAndIncrement() == 0) throw IOException("lost")
            range(offset, size)
        }.use { assertArrayEquals(data, it.readBytes()) }
        assertEquals(2, failures.get())
    }

    @Test fun shortChunkIsNeverAccepted() {
        open { offset, size -> range(offset, if (offset >= 5000) size - 1 else size) }.use {
            assertThrows(IOException::class.java) { it.readBytes() }
        }
    }

    @Test fun truncatedOriginalFailsInsteadOfEnding() {
        val short = ByteArrayInputStream(data, 0, 500)
        ParallelInputStream(short, data.size.toLong(), 4, 1000, ::range).use {
            assertThrows(IOException::class.java) { it.readBytes() }
        }
    }
}
