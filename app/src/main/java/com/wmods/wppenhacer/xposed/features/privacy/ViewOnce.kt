package com.wmods.wppenhacer.xposed.features.privacy

import android.content.SharedPreferences
import android.view.View
import android.view.ViewGroup
import android.widget.Adapter
import android.widget.ImageView
import android.widget.TextView
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.xposed.core.Feature
import com.wmods.wppenhacer.xposed.core.components.FMessageWpp
import com.wmods.wppenhacer.xposed.core.devkit.Unobfuscator
import com.wmods.wppenhacer.xposed.core.devkit.Unobfuscator.getMethodDescriptor
import com.wmods.wppenhacer.xposed.core.devkit.Unobfuscator.loadViewOnceMethod
import com.wmods.wppenhacer.xposed.features.listeners.ConversationItemListener
import com.wmods.wppenhacer.xposed.utils.ReflectionUtils
import com.wmods.wppenhacer.xposed.utils.Utils
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap


class ViewOnce(loader: ClassLoader, preferences: SharedPreferences) :
    Feature(loader, preferences) {

    override fun doHook() {
        if (!xprefs.getBoolean("viewonce", false)) return

        val methods = loadViewOnceMethod(classLoader)

        methods.forEach { method ->
            logDebug(getMethodDescriptor(method))
            method.hook {
                before {
                    val returnValue = args[0] as Int
                    val fMessage = FMessageWpp(instance)
                    if (returnValue == 1 && !fMessage.key.isFromMe) {
                        args[0] = 0
                    }
                }
            }
        }

        runCatching { playVoiceInChat(methods) }.onFailure { logDebug(it) }
    }

    /**
     * WhatsApp opens view once voice messages in a full screen viewer. Shows the normal voice row
     * instead, so they play in the chat.
     */
    private fun playVoiceInChat(stateSetters: Array<Method>) {
        val (viewOnceFactory, voiceFactory) = Unobfuscator.loadVoiceRowFactoryMethods(classLoader)
        val messageIndex = viewOnceFactory.parameterTypes.indexOf(FMessageWpp.TYPE)
        val voiceRowFactory by lazy {
            ReflectionUtils.newInstance(voiceFactory.declaringClass)
        }
        val stateGetters = stateSetters.map { it.declaringClass }.associateWith { messageClass ->
            messageClass.declaredMethods.firstOrNull {
                it.parameterCount == 0 && it.returnType == Int::class.javaPrimitiveType
            }?.apply { isAccessible = true }
        }
        val voiceRows = Collections.synchronizedMap(WeakHashMap<View, Boolean>())

        fun playsInChat(message: Any?): Boolean {
            if (!FMessageWpp.TYPE.isInstance(message)) return false
            val fMessage = FMessageWpp(message)
            if (!fMessage.isViewOnceVoice || fMessage.key.isFromMe) return false
            // Any other state has nothing to play, and WhatsApp's own row explains why.
            return stateGetters[message!!.javaClass]?.invoke(message) == STATE_UNOPENED
        }

        viewOnceFactory.hook {
            before {
                if (!playsInChat(args[messageIndex])) return@before
                runCatching { voiceFactory.invoke(voiceRowFactory, *args) as View }
                    .onSuccess {
                        voiceRows[it] = true
                        result = it
                    }
                    .onFailure { logDebug(it) }
            }
        }

        // WhatsApp reuses rows between messages of the same type.
        Unobfuscator.loadConversationAdapterGetViewMethod(classLoader).hook {
            before {
                val row = args[1] as? View ?: return@before
                if (!voiceRows.containsKey(row)) return@before
                val message = (instance as Adapter).getItem(args[0] as Int)
                if (!playsInChat(message)) args[1] = null
            }
        }

        // The normal voice row doesn't show that the message is view once.
        ConversationItemListener.addListener { _, row ->
            if (voiceRows.containsKey(row)) showViewOnceIcon(row)
        }
    }

    private fun showViewOnceIcon(row: ViewGroup) {
        val icon = row.findViewWithTag<ImageView>(ICON_TAG) ?: ImageView(row.context).apply {
            tag = ICON_TAG
            setImageResource(R.drawable.ic_view_once)
            contentDescription = Utils.getString(R.string.view_once_message)
            val dateWrapper =
                row.findViewById<ViewGroup>(Utils.getID("date_wrapper", "id")) ?: return
            val size = Utils.dipToPixels(16)
            val params = ViewGroup.MarginLayoutParams(size, size)
            params.marginEnd = Utils.dipToPixels(3)
            dateWrapper.addView(this, 0, params)
        }
        // The icon is white, which can't be seen on a light bubble.
        row.findViewById<TextView>(Utils.getID("date", "id"))
            ?.let { icon.setColorFilter(it.currentTextColor) }
    }

    override fun getPluginName(): String {
        return "View Once"
    }

    private companion object {
        const val STATE_UNOPENED = 0
        const val ICON_TAG = "view_once_voice_icon"
    }
}