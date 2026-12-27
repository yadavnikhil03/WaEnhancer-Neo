package com.wmods.wppenhacer.xposed.features.others

import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.Toast
import com.highcapable.yukihookapi.hook.param.HookParam
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.xposed.core.Feature
import com.wmods.wppenhacer.xposed.core.components.FMessageWpp
import com.wmods.wppenhacer.xposed.core.devkit.Unobfuscator
import com.wmods.wppenhacer.xposed.features.general.PropsHook
import com.wmods.wppenhacer.xposed.utils.ReflectionUtils
import com.wmods.wppenhacer.xposed.utils.Utils
import org.json.JSONObject
import java.lang.reflect.Constructor
import java.lang.reflect.Method

class AudioTranscript(
    classLoader: ClassLoader,
    preferences: SharedPreferences
) : Feature(classLoader, preferences) {

    private val mainHandler = Handler(Looper.getMainLooper())

    private val queuedMessages = LruCache<String, Boolean>(MAX_QUEUED_MESSAGES)

    @Volatile
    private var transcriptionQueue: Any? = null

    @Throws(Throwable::class)
    override fun doHook() {
        if (!xprefs.getBoolean(PREF_AUDIO_TRANSCRIPTION, false)) {
            return
        }

        val client = TranscriptionClient(xprefs)
        if (!client.isConfigured) return

        val transcribeMethod = Unobfuscator.loadTranscribeMethod(classLoader)
        val transcriptionSegmentClass = Unobfuscator.loadTranscriptSegment(classLoader)

        transcribeMethod.hook {
            before {
                handleTranscriptionHook(
                    param = this,
                    client = client,
                    transcriptionSegmentClass = transcriptionSegmentClass
                )
            }
        }

        runCatching { skipModelDownload() }.onFailure { log(it) }

        if (xprefs.getBoolean(PREF_AUTO_TRANSCRIPTION, false)) {
            runCatching { transcribeAutomatically() }.onFailure { log(it) }
            runCatching { transcribeSentMessages() }.onFailure { log(it) }
        }
    }

    private fun skipModelDownload() {
        val needsModel = Unobfuscator.loadTranscriptionNeedsModelMethod(classLoader)
        val isEnabled = Unobfuscator.loadTranscriptionEnabledMethod(classLoader)
        val isEligible = Unobfuscator.loadTranscriptionEligibleMethod(classLoader)

        PropsHook.integers[TRANSCRIPTION_ENGINE_PROP] = TRANSCRIPTION_ENGINE_UNITY

        needsModel.hook {
            before { result = false }
        }
        isEnabled.hook {
            before { result = true }
        }
        isEligible.hook {
            before { args[1] = true }
        }
    }

    private fun transcribeAutomatically() {
        val isEligible = Unobfuscator.loadTranscriptionEligibleMethod(classLoader)
            .apply { isAccessible = true }
        // They are then shown in the chat like other voice messages, see ViewOnce.
        val includeViewOnceVoice = xprefs.getBoolean("viewonce", false)

        Unobfuscator.loadShouldAutoTranscribeMethod(classLoader).hook {
            after {
                if (result == true) return@after
                val message = args[0] ?: return@after
                val fMessage = FMessageWpp(message)
                val isIncluded = !fMessage.isViewOnce || (includeViewOnceVoice && fMessage.isViewOnceVoice)
                if (!isIncluded) return@after
                val eligible = isEligible.invoke(instance, message, true) as? Boolean ?: return@after
                if (eligible) queuedMessages.put(fMessage.key.messageID, true)
                result = eligible
            }
        }
    }

    private fun transcribeSentMessages() {
        val isEligible = Unobfuscator.loadTranscriptionEligibleMethod(classLoader)
            .apply { isAccessible = true }
        val requestConstructor = Unobfuscator.loadTranscriptionRequestConstructor(classLoader)
            .apply { isAccessible = true }
        val enqueue = Unobfuscator.loadTranscriptionEnqueueMethod(classLoader)
            .apply { isAccessible = true }
        val statusField = Unobfuscator.loadFmessageStatusField(classLoader)
            .apply { isAccessible = true }
        val textField = Unobfuscator.loadTranscriptionTextField(classLoader)
            .apply { isAccessible = true }
        val messageType = requestConstructor.parameterTypes.first()
        val mediaDataField = ReflectionUtils.findFieldUsingFilter(messageType) {
            it.type == textField.declaringClass
        }.apply { isAccessible = true }
        val config by lazy { ReflectionUtils.newInstance(isEligible.declaringClass) }

        enqueue.declaringClass.declaredConstructors.toList().hookAll {
            after { transcriptionQueue = instance }
        }

        fun onMessageChanged(message: Any) {
            if (!messageType.isInstance(message)) return
            val fMessage = FMessageWpp(message)
            if (!isSentVoiceMessage(fMessage, statusField.getInt(message))) return
            val transcription = mediaDataField.get(message)?.let { textField.get(it) as? String }
            if (!transcription.isNullOrBlank()) return
            if (queuedMessages.put(fMessage.key.messageID, true) != null) return

            Utils.executor.execute {
                runCatching {
                    if (isEligible.invoke(config, message, true) != true) return@runCatching
                    val target = transcriptionQueue
                        ?: ReflectionUtils.newInstance(enqueue.declaringClass)
                    enqueue.invoke(target, createAutomaticRequest(requestConstructor, message))
                }.onFailure { logDebug(it) }
            }
        }

        Unobfuscator.loadMessageChangedNotifyMethods(classLoader).toList().hookAll {
            after {
                val changed = args[0] ?: return@after
                val messages = changed as? Collection<*> ?: listOf(changed)
                messages.filterNotNull().forEach { message ->
                    runCatching { onMessageChanged(message) }.onFailure { logDebug(it) }
                }
            }
        }
    }

    private fun isSentVoiceMessage(fMessage: FMessageWpp, status: Int): Boolean {
        if (fMessage.mediaType != MEDIA_TYPE_VOICE_NOTE) return false
        if (status !in SENT_STATUSES) return false
        if (System.currentTimeMillis() - fMessage.timeStamp > MAX_SENT_AGE_MS) return false
        val key = fMessage.key
        if (!key.isFromMe || key.remoteJid.isStatus) return false
        return fMessage.loadedMediaFile?.exists() == true
    }

    private fun createAutomaticRequest(constructor: Constructor<*>, message: Any): Any {
        val types = constructor.parameterTypes
        val args = Array<Any?>(types.size) { index ->
            when {
                index == 0 -> message
                types[index] == Boolean::class.javaPrimitiveType -> index == types.lastIndex
                types[index] == Int::class.javaPrimitiveType -> 0
                else -> null
            }
        }
        return constructor.newInstance(*args)
    }

    @Throws(Throwable::class)
    private fun handleTranscriptionHook(
        param: HookParam,
        client: TranscriptionClient,
        transcriptionSegmentClass: Class<*>
    ) {
        val pttTranscriptionRequest = param.args[0]
        val fieldFMessage = ReflectionUtils.getFieldByExtendType(
            pttTranscriptionRequest!!.javaClass,
            FMessageWpp.TYPE
        ) ?: return

        val fmessageObj = fieldFMessage.get(pttTranscriptionRequest)
        val fmessage = FMessageWpp(fmessageObj)
        val file = fmessage.mediaFile

        if (file == null) {
            Utils.showToast(
                Utils.getString(R.string.download_not_available),
                Toast.LENGTH_LONG
            )
            return
        }

        if (!file.exists()) {
            return
        }

        val callback = param.args[1] ?: return
        val onComplete = ReflectionUtils.findMethodUsingFilterIfExists(callback.javaClass) { method ->
            method.parameterCount == ON_COMPLETE_PARAMETER_COUNT
        } ?: return
        val onFailure = ReflectionUtils.findMethodUsingFilterIfExists(callback.javaClass) { method ->
            method.parameterCount == ON_FAILURE_PARAMETER_COUNT &&
                method.parameterTypes[1] == Int::class.javaPrimitiveType
        }

        param.result = null

        Utils.executor.execute {
            try {
                val responseJson = client.transcribe(file)
                val transcript = responseJson.optString(JSON_TEXT).trim()
                if (transcript.isEmpty()) {
                    throw IllegalStateException("Empty transcript")
                }
                val segments = buildTranscriptionSegments(
                    responseJson = responseJson,
                    transcript = transcript,
                    provider = client.provider,
                    transcriptionSegmentClass = transcriptionSegmentClass
                )

                mainHandler.post {
                    try {
                        ReflectionUtils.callMethod(
                            onComplete,
                            callback,
                            fmessageObj,
                            transcript,
                            segments,
                            TRANSCRIPTION_STATUS_SUCCESS
                        )
                    } catch (t: Throwable) {
                        logDebug(t)
                    }
                }
            } catch (t: Throwable) {
                logDebug("Transcription failed (${client.provider})", t)
                Utils.showToast(TranscriptionClient.describeError(t), Toast.LENGTH_LONG)
                notifyFailure(onFailure, callback, fmessageObj)
            }
        }
    }

    private fun notifyFailure(onFailure: Method?, callback: Any, fmessageObj: Any?) {
        if (onFailure == null) return
        mainHandler.post {
            try {
                ReflectionUtils.callMethod(
                    onFailure,
                    callback,
                    fmessageObj,
                    TRANSCRIPTION_ERROR_GENERIC
                )
            } catch (t: Throwable) {
                logDebug(t)
            }
        }
    }

    private fun buildTranscriptionSegments(
        responseJson: JSONObject,
        transcript: String,
        provider: String,
        transcriptionSegmentClass: Class<*>
    ): ArrayList<Any> {
        val segments = ArrayList<Any>()
        val wordsArray = responseJson.optJSONArray(JSON_WORDS) ?: return segments

        var currentPosition = 0

        for (index in 0 until wordsArray.length()) {
            val wordObject = wordsArray.getJSONObject(index)
            val wordText = wordObject.optString(JSON_TEXT, wordObject.optString(JSON_WORD))

            var startChar = transcript.indexOf(wordText, currentPosition)
            if (startChar == INDEX_NOT_FOUND) {
                startChar = currentPosition
            }

            val length = wordText.length
            val timing = getWordTiming(wordObject, provider)
            val duration = timing.endMs - timing.startMs
            val safeDuration = if (duration < 100) 100 else duration

            val segment = ReflectionUtils.newInstance(
                transcriptionSegmentClass,
                startChar,
                length,
                DEFAULT_CONFIDENCE,
                timing.startMs,
                safeDuration
            )

            segments.add(segment)
            currentPosition = startChar + length
        }

        return segments
    }

    private fun getWordTiming(wordObject: JSONObject, provider: String): WordTiming {
        return if (provider != TranscriptionClient.PROVIDER_ASSEMBLY_AI) {
            // Groq and other OpenAI-compatible servers use seconds, AssemblyAI milliseconds.
            WordTiming(
                startMs = (wordObject.getDouble(JSON_START) * MILLISECONDS_IN_SECOND).toInt(),
                endMs = (wordObject.getDouble(JSON_END) * MILLISECONDS_IN_SECOND).toInt()
            )
        } else {
            WordTiming(
                startMs = wordObject.getLong(JSON_START).toInt(),
                endMs = wordObject.getLong(JSON_END).toInt()
            )
        }
    }

    override fun getPluginName(): String {
        return "Audio Transcript"
    }

    private data class WordTiming(
        val startMs: Int,
        val endMs: Int
    )

    private companion object {
        private const val PREF_AUDIO_TRANSCRIPTION = "audio_transcription"
        private const val PREF_AUTO_TRANSCRIPTION = "auto_transcription"

        private const val TRANSCRIPTION_ENGINE_PROP = 7027
        private const val TRANSCRIPTION_ENGINE_UNITY = 1

        private const val MEDIA_TYPE_VOICE_NOTE = 2
        private const val MAX_QUEUED_MESSAGES = 200
        private const val MAX_SENT_AGE_MS = 24 * 60 * 60 * 1000L

        private val SENT_STATUSES = setOf(4, 5, 8, 13)

        private const val JSON_TEXT = "text"
        private const val JSON_WORD = "word"
        private const val JSON_WORDS = "words"
        private const val JSON_START = "start"
        private const val JSON_END = "end"

        private const val DEFAULT_CONFIDENCE = 100
        private const val INDEX_NOT_FOUND = -1
        private const val ON_COMPLETE_PARAMETER_COUNT = 4
        private const val TRANSCRIPTION_STATUS_SUCCESS = 1
        private const val MILLISECONDS_IN_SECOND = 1000
        private const val ON_FAILURE_PARAMETER_COUNT = 2
        private const val TRANSCRIPTION_ERROR_GENERIC = 1
    }
}
