package com.wmods.wppenhacer.xposed.features.media

import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ExecutionException
import java.util.concurrent.Future
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Reads a download of [length] bytes in chunks. The first chunk comes from [original], the
 * connection WhatsApp opened, while [fetch] loads the next ones in parallel.
 *
 * If the first parallel chunk fails, everything is read from [original] as usual.
 */
internal class ParallelInputStream(
    private val original: InputStream,
    private val length: Long,
    private val connections: Int,
    private val chunkSize: Int = 2 * 1024 * 1024,
    private val fetch: (offset: Long, size: Int) -> ByteArray
) : InputStream() {

    private val chunkCount = ((length + chunkSize - 1) / chunkSize).toInt()
    private val executor = ThreadPoolExecutor(
        connections, connections, 30, TimeUnit.SECONDS, LinkedBlockingQueue()
    ) { task ->
        Thread(task, "WAE-Download").apply { isDaemon = true }
    }.apply { allowCoreThreadTimeOut(true) }
    private val pending = HashMap<Int, Future<ByteArray>>()
    private var nextToFetch = 1

    private var sequential = false
    private var closed = false
    private var position = 0L
    private var chunkIndex = 0
    private var chunk = ByteArray(0)

    init {
        fetchAhead()
    }

    override fun read(): Int {
        val single = ByteArray(1)
        return if (read(single, 0, 1) < 0) -1 else single[0].toInt() and 0xFF
    }

    override fun read(buffer: ByteArray, offset: Int, count: Int): Int {
        if (offset < 0 || count < 0 || count > buffer.size - offset) throw IndexOutOfBoundsException()
        if (closed) throw IOException("Stream closed")
        if (count == 0) return 0
        if (position >= length) return -1

        if (!sequential && position >= chunkSize) {
            val index = (position / chunkSize).toInt()
            if (index != chunkIndex) openChunk(index)
        }
        if (sequential || chunkIndex == 0) return readOriginal(buffer, offset, count)

        val start = (position % chunkSize).toInt()
        val read = minOf(count, chunk.size - start)
        chunk.copyInto(buffer, offset, start, start + read)
        position += read
        return read
    }

    private fun readOriginal(buffer: ByteArray, offset: Int, count: Int): Int {
        val end = if (sequential) length else minOf(length, chunkSize.toLong())
        val read = original.read(buffer, offset, minOf(count.toLong(), end - position).toInt())
        if (read < 0) throw IOException("Download ended at $position of $length bytes")
        position += read
        return read
    }

    private fun openChunk(index: Int) {
        val prefetched = pending.remove(index)
        try {
            chunk = prefetched?.get() ?: load(index)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IOException("Download interrupted", e)
        } catch (e: ExecutionException) {
            if (index == 1) {
                // The original connection is still at this position, so it can take over.
                sequential = true
                stopFetching()
                return
            }
            chunk = load(index)
        }
        chunkIndex = index
        if (index == 1) runCatching { original.close() }
        fetchAhead()
    }

    private fun load(index: Int): ByteArray {
        val offset = index.toLong() * chunkSize
        val size = minOf(chunkSize.toLong(), length - offset).toInt()
        return fetch(offset, size).also {
            if (it.size != size) throw IOException("Chunk $index has ${it.size} of $size bytes")
        }
    }

    private fun fetchAhead() {
        while (nextToFetch < chunkCount && nextToFetch - chunkIndex <= connections) {
            val index = nextToFetch++
            pending[index] = executor.submit<ByteArray> { load(index) }
        }
    }

    private fun stopFetching() {
        executor.shutdownNow()
        pending.clear()
    }

    override fun close() {
        if (closed) return
        closed = true
        stopFetching()
        original.close()
    }
}
