package com.wmods.wppenhacer.xposed.features.others

import android.content.SharedPreferences
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.xposed.utils.Utils
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/** Sends audio to the transcription provider chosen in the settings. Calls block. */
class TranscriptionClient(private val prefs: SharedPreferences) {

    val provider: String = prefs.getString("transcription_provider", null) ?: PROVIDER_ASSEMBLY_AI

    private val apiKey: String = when (provider) {
        PROVIDER_GROQ -> setting("groq_api_key")
        PROVIDER_CUSTOM -> setting("custom_transcription_key")
        else -> setting("assemblyai_key")
    }

    private val language: String? = normalizeLanguage(setting("transcription_language"))

    /** A custom server may work without a key, for example a self-hosted one. */
    val isConfigured: Boolean
        get() = if (provider == PROVIDER_CUSTOM) {
            setting("custom_transcription_url").isNotEmpty()
        } else {
            apiKey.isNotEmpty()
        }

    /** Returns the provider's answer. The transcript is in "text"; "words" is optional. */
    @Throws(Exception::class)
    fun transcribe(file: File): JSONObject = when (provider) {
        PROVIDER_GROQ -> transcribeWithGroq(file)
        PROVIDER_CUSTOM -> transcribeWithCustomServer(file)
        else -> transcribeWithAssemblyAi(file)
    }

    private fun setting(key: String) = prefs.getString(key, "").orEmpty().trim()

    private fun transcribeWithGroq(file: File): JSONObject {
        val body = audioForm(file, "whisper-large-v3-turbo")
            .addFormDataPart("response_format", "verbose_json")
            .addFormDataPart("timestamp_granularities[]", "word")
            .addFormDataPart("temperature", "0")
            .build()
        return execute(
            Request.Builder()
                .url("https://api.groq.com/openai/v1/audio/transcriptions")
                .addHeader("Authorization", "Bearer $apiKey")
                .post(body)
                .build()
        )
    }

    private fun transcribeWithCustomServer(file: File): JSONObject {
        val url = parseServerUrl(setting("custom_transcription_url"))
            ?: throw TranscriptionException(Utils.getString(R.string.custom_transcription_url_invalid))
        val model = setting("custom_transcription_model").ifEmpty { DEFAULT_CUSTOM_MODEL }
        val request = Request.Builder()
            .url(url)
            .post(audioForm(file, model).addFormDataPart("response_format", "json").build())
        if (apiKey.isNotEmpty()) request.addHeader("Authorization", "Bearer $apiKey")
        return execute(request.build())
    }

    private fun audioForm(file: File, model: String): MultipartBody.Builder {
        val (name, type) = uploadFormat(file.name)
        val form = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", name, file.asRequestBody(type.toMediaType()))
            .addFormDataPart("model", model)
        language?.let { form.addFormDataPart("language", it) }
        return form
    }

    private fun transcribeWithAssemblyAi(file: File): JSONObject {
        val audioUrl = execute(
            assemblyAiRequest("upload")
                .post(file.asRequestBody("application/octet-stream".toMediaType()))
                .build()
        ).getString("upload_url")

        val options = JSONObject().put("audio_url", audioUrl)
        if (language != null) {
            options.put("language_code", language)
        } else {
            options.put("language_detection", true)
        }
        val id = execute(
            assemblyAiRequest("transcript")
                .post(options.toString().toRequestBody("application/json".toMediaType()))
                .build()
        ).getString("id")

        repeat(MAX_POLLING_ATTEMPTS) {
            Thread.sleep(POLLING_DELAY_MS)
            val answer = execute(assemblyAiRequest("transcript/$id").build())
            when (val status = answer.getString("status")) {
                "completed" -> return answer
                "queued", "processing" -> Unit
                "error" -> throw TranscriptionException(answer.optString("error", "Unknown error"))
                else -> throw TranscriptionException("Unexpected status: $status")
            }
        }
        throw TranscriptionException("Timed out waiting for AssemblyAI")
    }

    private fun assemblyAiRequest(path: String) = Request.Builder()
        .url("https://api.assemblyai.com/v2/$path")
        .addHeader("Authorization", apiKey)

    private fun execute(request: Request): JSONObject =
        httpClient.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (!response.isSuccessful) {
                throw TranscriptionException(readApiError(response.code, body), response.code)
            }
            JSONObject(body)
        }

    private fun readApiError(code: Int, body: String): String {
        val message = runCatching {
            val json = JSONObject(body)
            when (val error = json.opt("error")) {
                is JSONObject -> error.optString("message")
                is String -> error
                else -> json.optString("message")
            }
        }.getOrNull()
        return if (message.isNullOrBlank()) "HTTP $code" else "HTTP $code - $message"
    }

    private class TranscriptionException(message: String, httpCode: Int = 0) : Exception(message) {
        val isAuthError = httpCode == 401 || httpCode == 403
    }

    companion object {
        const val PROVIDER_GROQ = "groq"
        const val PROVIDER_ASSEMBLY_AI = "assemblyai"
        const val PROVIDER_CUSTOM = "custom"

        private const val DEFAULT_CUSTOM_MODEL = "whisper-1"
        private const val POLLING_DELAY_MS = 1000L
        private const val MAX_POLLING_ATTEMPTS = 300
        private val LANGUAGE_CODE = Regex("[a-z]{2,3}")

        private val httpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .writeTimeout(120, TimeUnit.SECONDS)
                .callTimeout(300, TimeUnit.SECONDS)
                .followSslRedirects(false)
                .build()
        }

        /**
         * The file name and type to send. OpenAI rejects WhatsApp's ".opus" voice messages by their
         * name, although they are Ogg files that it can read.
         */
        internal fun uploadFormat(fileName: String): Pair<String, String> =
            when (fileName.substringAfterLast('.', "").lowercase()) {
                "m4a", "mp4" -> fileName to "audio/mp4"
                "mp3" -> fileName to "audio/mpeg"
                "wav" -> fileName to "audio/wav"
                "ogg" -> fileName to "audio/ogg"
                "opus" -> "${fileName.substringBeforeLast('.')}.ogg" to "audio/ogg"
                else -> fileName to "application/octet-stream"
            }

        /** Null means the provider detects the language. */
        internal fun normalizeLanguage(value: String): String? =
            value.trim().lowercase().takeIf(LANGUAGE_CODE::matches)

        /** Only HTTPS, so audio and the API key are never sent in clear text. */
        internal fun parseServerUrl(value: String): HttpUrl? =
            value.trim().toHttpUrlOrNull()?.takeIf { it.isHttps }

        fun describeError(error: Throwable): String {
            if (error is TranscriptionException && error.isAuthError) {
                return Utils.getString(R.string.transcription_invalid_api_key)
            }
            val reason = when (error) {
                is SocketTimeoutException -> Utils.getString(R.string.transcription_timeout_error)
                is IOException -> Utils.getString(R.string.transcription_network_error)
                else -> error.message ?: error.javaClass.simpleName
            }
            return Utils.application.getString(R.string.transcription_failed, reason)
        }
    }
}
