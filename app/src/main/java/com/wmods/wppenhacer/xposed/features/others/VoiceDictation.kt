package com.wmods.wppenhacer.xposed.features.others

import android.Manifest
import android.app.Activity
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.xposed.core.Feature
import com.wmods.wppenhacer.xposed.core.WppCore
import com.wmods.wppenhacer.xposed.core.WppCore.ActivityChangeState.ChangeType
import com.wmods.wppenhacer.xposed.utils.DesignUtils
import com.wmods.wppenhacer.xposed.utils.Utils
import java.io.File
import java.util.WeakHashMap

/**
 * Adds a button to the message field that records speech and types the transcript.
 * The idea comes from WaEnhancerX. Everything except the transcription runs on the main thread.
 */
class VoiceDictation(classLoader: ClassLoader, preferences: SharedPreferences) :
    Feature(classLoader, preferences) {

    private enum class State { IDLE, RECORDING, TRANSCRIBING }

    private class Recording(
        val recorder: MediaRecorder,
        val file: File,
        val field: EditText,
        val activity: Activity
    ) {
        val startedAt = SystemClock.elapsedRealtime()
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val buttons = WeakHashMap<TextView, Drawable>()
    private var pressedField: TextView? = null
    private var state = State.IDLE
    private var recording: Recording? = null
    private lateinit var client: TranscriptionClient

    override fun doHook() {
        if (!xprefs.getBoolean("audio_transcription", false)) return
        if (!xprefs.getBoolean("voice_dictation", false)) return
        client = TranscriptionClient(xprefs)
        if (!client.isConfigured) return

        TextView::class.java.getDeclaredMethod("onTouchEvent", MotionEvent::class.java).hook {
            before {
                val field = instance as? EditText ?: return@before
                if (field !in buttons) return@before
                if (onTouch(field, args[0] as MotionEvent)) result = true
            }
        }

        WppCore.addListenerActivity { activity, type ->
            when (type) {
                ChangeType.RESUMED -> attach(activity, ATTACH_ATTEMPTS)
                ChangeType.PAUSED -> if (recording?.activity === activity) cancel()
                else -> Unit
            }
        }
    }

    private fun attach(activity: Activity, attempts: Int) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (WppCore.getCurrentConversation() !== activity) return
        val field = activity.findViewById<View>(Utils.getID("entry", "id")) as? EditText
        if (field == null) {
            // The message field can be created after the screen is shown.
            if (attempts > 1) {
                activity.window.decorView.postDelayed({ attach(activity, attempts - 1) }, 400)
            }
            return
        }
        if (field !in buttons) showButton(field, State.IDLE)
    }

    private fun showButton(field: TextView, state: State) {
        val icons = field.compoundDrawablesRelative
        // Leave an icon that WhatsApp put there.
        if (icons[2] != null && icons[2] !== buttons[field]) return
        val color = if (state == State.RECORDING) Color.RED else DesignUtils.getPrimaryTextColor()
        val icon = DesignUtils.getDrawable(
            if (state == State.RECORDING) R.drawable.ic_stop else R.drawable.ic_dictation
        ).mutate().apply {
            setTint(color)
            alpha = if (state == State.TRANSCRIBING) 70 else 170
            val size = Utils.dipToPixels(22)
            setBounds(0, 0, size, size)
        }
        field.setCompoundDrawablesRelative(icons[0], icons[1], icon, icons[3])
        buttons[field] = icon
    }

    /** Returns true when the touch belongs to the button and must not reach the text. */
    private fun onTouch(field: EditText, event: MotionEvent): Boolean {
        val icon = buttons[field] ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressedField = null
                if (field.compoundDrawablesRelative[2] !== icon || !isOnButton(field, event)) {
                    return false
                }
                pressedField = field
            }

            MotionEvent.ACTION_UP -> {
                if (pressedField !== field) return false
                pressedField = null
                if (isOnButton(field, event)) onClick(field)
            }

            MotionEvent.ACTION_CANCEL -> {
                if (pressedField !== field) return false
                pressedField = null
            }

            else -> return pressedField === field
        }
        return true
    }

    private fun isOnButton(field: EditText, event: MotionEvent): Boolean =
        if (field.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
            event.x <= field.totalPaddingLeft
        } else {
            event.x >= field.width - field.totalPaddingRight
        }

    private fun onClick(field: EditText) {
        when (state) {
            State.IDLE -> start(field)
            State.RECORDING -> stop()
            State.TRANSCRIBING -> Unit
        }
    }

    private fun start(field: EditText) {
        val activity = WppCore.getCurrentActivity() ?: return
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            Utils.showToast(Utils.getString(R.string.voice_dictation_no_permission), Toast.LENGTH_LONG)
            return
        }
        val file = File.createTempFile("wae_dictation", ".m4a", activity.cacheDir)
        val recorder = createRecorder()
        try {
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioChannels(1)
            recorder.setAudioSamplingRate(44_100)
            recorder.setAudioEncodingBitRate(64_000)
            recorder.setMaxDuration(MAX_DURATION_MS)
            recorder.setOutputFile(file.absolutePath)
            recorder.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) stop()
            }
            recorder.prepare()
            recorder.start()
        } catch (e: Exception) {
            log(e)
            recorder.release()
            file.delete()
            Utils.showToast(Utils.getString(R.string.voice_dictation_record_failed), Toast.LENGTH_LONG)
            return
        }
        recording = Recording(recorder, file, field, activity)
        setState(State.RECORDING, field)
        Utils.showToast(Utils.getString(R.string.voice_dictation_recording))
    }

    @Suppress("DEPRECATION")
    private fun createRecorder(): MediaRecorder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(Utils.application)
        } else {
            MediaRecorder()
        }

    /** Ends the recording. Returns null when nothing usable was recorded. */
    private fun finishRecording(): Recording? {
        val current = recording ?: return null
        recording = null
        // stop() throws when no audio was captured.
        val stopped = runCatching { current.recorder.stop() }.isSuccess
        current.recorder.release()
        if (stopped && SystemClock.elapsedRealtime() - current.startedAt >= MIN_DURATION_MS) {
            return current
        }
        current.file.delete()
        return null
    }

    private fun cancel() {
        val field = recording?.field ?: return
        finishRecording()?.file?.delete()
        setState(State.IDLE, field)
    }

    private fun stop() {
        val field = recording?.field ?: return
        val finished = finishRecording()
        if (finished == null) {
            setState(State.IDLE, field)
            Utils.showToast(Utils.getString(R.string.voice_dictation_too_short))
            return
        }
        setState(State.TRANSCRIBING, field)
        Utils.executor.execute {
            val answer = runCatching { client.transcribe(finished.file).optString("text").trim() }
            finished.file.delete()
            mainHandler.post {
                setState(State.IDLE, field)
                answer.onSuccess { insert(field, it) }.onFailure {
                    logDebug(it)
                    Utils.showToast(TranscriptionClient.describeError(it), Toast.LENGTH_LONG)
                }
            }
        }
    }

    private fun setState(newState: State, field: EditText) {
        state = newState
        showButton(field, newState)
    }

    private fun insert(field: EditText, text: String) {
        if (text.isEmpty()) {
            Utils.showToast(Utils.getString(R.string.voice_dictation_no_speech))
            return
        }
        if (!field.isAttachedToWindow) {
            // The chat was closed in the meantime.
            Utils.setToClipboard(text)
            Utils.showToast(Utils.getString(R.string.copied_to_clipboard))
            return
        }
        val content = field.text
        val start = minOf(field.selectionStart, field.selectionEnd).coerceIn(0, content.length)
        val end = maxOf(field.selectionStart, field.selectionEnd).coerceIn(start, content.length)
        val needsSpace = start > 0 && !content[start - 1].isWhitespace()
        content.replace(start, end, if (needsSpace) " $text" else text)
    }

    override fun getPluginName(): String = "Voice Dictation"

    private companion object {
        const val ATTACH_ATTEMPTS = 4
        const val MIN_DURATION_MS = 700L
        const val MAX_DURATION_MS = 5 * 60 * 1000
    }
}
