package com.wmods.wppenhacer.xposed.features.privacy

import android.content.SharedPreferences
import android.view.View
import android.widget.Adapter
import com.wmods.wppenhacer.xposed.core.Feature
import com.wmods.wppenhacer.xposed.core.components.FMessageWpp
import com.wmods.wppenhacer.xposed.core.devkit.Unobfuscator
import com.wmods.wppenhacer.xposed.core.devkit.Unobfuscator.getMethodDescriptor
import com.wmods.wppenhacer.xposed.core.devkit.Unobfuscator.loadViewOnceMethod
import com.wmods.wppenhacer.xposed.utils.ReflectionUtils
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
    }

    override fun getPluginName(): String {
        return "View Once"
    }

    private companion object {
        const val STATE_UNOPENED = 0
    }
}