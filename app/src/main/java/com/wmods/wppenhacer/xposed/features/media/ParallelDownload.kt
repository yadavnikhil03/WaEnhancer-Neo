package com.wmods.wppenhacer.xposed.features.media

import android.content.SharedPreferences
import com.wmods.wppenhacer.xposed.core.Feature
import com.wmods.wppenhacer.xposed.core.devkit.Unobfuscator
import java.io.IOException
import java.io.InputStream
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.net.HttpURLConnection
import java.net.URL

/** Downloads large media over several connections. The idea comes from WaEnhancerX. */
class ParallelDownload(classLoader: ClassLoader, preferences: SharedPreferences) :
    Feature(classLoader, preferences) {

    override fun doHook() {
        if (!xprefs.getBoolean("parallel_download", false)) return

        val method = Unobfuscator.loadMediaDownloadResponseMethod(classLoader)
        logDebug(Unobfuscator.getMethodDescriptor(method))
        // The response is replaced with a proxy, which can only stand in for an interface.
        val responseType = method.returnType
        check(responseType.isInterface) { "Download response is not an interface" }

        method.hook {
            after {
                val response = result ?: return@after
                val url = args.firstNotNullOfOrNull { it as? URL } ?: return@after
                val start = args.firstNotNullOfOrNull { it as? Long } ?: 0L
                val length = readContentLength(response)
                if (start < 0 || length < MIN_SIZE) return@after
                runCatching { wrap(responseType, response, url, start, length) }
                    .onSuccess { result = it }
                    .onFailure { log(it) }
            }
        }
    }

    private fun readContentLength(response: Any): Long = runCatching {
        response.javaClass.methods.firstOrNull {
            it.parameterCount == 0 && it.name.equals("getContentLength", ignoreCase = true)
        }?.apply { isAccessible = true }?.invoke(response) as? Number
    }.getOrNull()?.toLong() ?: -1L

    private fun wrap(type: Class<*>, response: Any, url: URL, start: Long, length: Long): Any {
        val interfaces = generateSequence<Class<*>>(response.javaClass) { it.superclass }
            .flatMap { it.interfaces.asSequence() }
            .plus(type)
            .distinct()
            .toList()
            .toTypedArray()
        var parallel: InputStream? = null
        return Proxy.newProxyInstance(response.javaClass.classLoader, interfaces) { _, method, args ->
            val value = try {
                method.isAccessible = true
                method.invoke(response, *(args ?: emptyArray()))
            } catch (e: InvocationTargetException) {
                // WhatsApp handles its own exceptions, not the reflection wrapper.
                throw e.targetException
            }
            if (value !is InputStream) return@newProxyInstance value
            synchronized(response) {
                parallel ?: ParallelInputStream(value, length, CONNECTIONS) { offset, size ->
                    fetchRange(url, start + offset, size, start + length)
                }.also { parallel = it }
            }
        }
    }

    /**
     * Loads one range. [total] must match the size the server reports for the whole file:
     * otherwise the offsets are wrong and the normal download has to be used.
     */
    private fun fetchRange(url: URL, from: Long, size: Int, total: Long): ByteArray {
        val connection = url.openConnection() as? HttpURLConnection
            ?: throw IOException("Not an HTTP address")
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("Range", "bytes=$from-${from + size - 1}")
            connection.setRequestProperty("Accept-Encoding", "identity")
            val range = connection.getHeaderField("Content-Range")
            if (connection.responseCode != HttpURLConnection.HTTP_PARTIAL ||
                range != "bytes $from-${from + size - 1}/$total"
            ) {
                throw IOException("HTTP ${connection.responseCode}, range $range")
            }
            val data = ByteArray(size)
            connection.inputStream.use { input ->
                var read = 0
                while (read < size) {
                    val count = input.read(data, read, size - read)
                    if (count < 0) throw IOException("Range ended at $read of $size bytes")
                    read += count
                }
            }
            return data
        } finally {
            connection.disconnect()
        }
    }

    override fun getPluginName(): String = "Parallel Download"

    private companion object {
        const val CONNECTIONS = 4
        const val MIN_SIZE = 6L * 1024 * 1024
    }
}
