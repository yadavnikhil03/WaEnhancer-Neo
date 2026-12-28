package com.wmods.wppenhacer.xposed.features.customization

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.os.Bundle
import android.view.MenuItem
import android.view.ViewGroup
import android.widget.BaseAdapter
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.yukihookapi.extension.kavaref.hook
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.xposed.core.Feature
import com.wmods.wppenhacer.xposed.core.ViewHookDispatcher
import com.wmods.wppenhacer.xposed.core.WppCore
import com.wmods.wppenhacer.xposed.core.components.FMessageWpp
import com.wmods.wppenhacer.xposed.core.components.WaContactWpp
import com.wmods.wppenhacer.xposed.core.db.MessageStore
import com.wmods.wppenhacer.xposed.core.devkit.Unobfuscator
import com.wmods.wppenhacer.xposed.core.devkit.UnobfuscatorCache
import com.wmods.wppenhacer.xposed.utils.DesignUtils
import com.wmods.wppenhacer.xposed.utils.ReflectionUtils
import com.wmods.wppenhacer.xposed.utils.ReflectionUtils.getObjectField
import com.wmods.wppenhacer.xposed.utils.Utils
import com.wmods.wppenhacer.xposed.utils.WaeCoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.luckypray.dexkit.query.enums.StringMatchType
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Predicate
import java.util.regex.Pattern

class SeparateGroup(loader: ClassLoader, preferences: SharedPreferences) :
    Feature(loader, preferences) {

    private val badgeScope = CoroutineScope(
        Dispatchers.IO + SupervisorJob() + WaeCoroutineExceptionHandler
    )

    @Volatile
    private var unreadChatsSnapshot: List<Any>? = null

    private val splitGroups = xprefs.getBoolean("separategroups", false)
    private val businessChats = if (xprefs.getBoolean("separatebusiness", false)) {
        BusinessChats(
            includeShops = xprefs.getBoolean("business_shops", false),
            always = BusinessChats.parseContacts(xprefs.getString("business_always", null)),
            never = BusinessChats.parseContacts(xprefs.getString("business_never", null)),
            loadIssuers = WppCore::getBusinessIssuers
        )
    } else null

    /** The pages that share the chats, in the order they are shown. */
    private val pages = listOfNotNull(
        CHATS,
        GROUPS.takeIf { splitGroups },
        BUSINESS.takeIf { businessChats != null }
    )

    private val switches = WeakHashMap<Any, HomeChatSwitch>()
    private var lastCounts: Map<Int, Int>? = null

    private var onListChanged: Method? = null

    @Volatile
    private var businessCheck: Job? = null

    companion object {
        const val CHATS = 200
        const val STATUS = 300
        const val GROUPS = 500

        /** Not a tab of WhatsApp. */
        const val BUSINESS = 5500

        private const val BUSINESS_CHECK_MS = 500L

        @JvmField
        @Volatile
        var tabs: List<Int> = emptyList()
        private val tabInstances = ConcurrentHashMap<Int, WeakReference<Any>>()

        fun aliveTab(tabId: Int): Any? = tabInstances[tabId]?.get()

        fun resolveUserJid(chat: Any): FMessageWpp.UserJid? {
            try {
                val clazz = chat.javaClass
                val waContactField = ReflectionUtils.getFieldByExtendType(clazz, WaContactWpp.TYPE)
                if (waContactField != null) {
                    val waContactObj = waContactField.get(chat)
                    if (waContactObj != null) {
                        val waContact = WaContactWpp(waContactObj)
                        val userJid = waContact.userJid
                        if (!userJid.isNull) {
                            return userJid
                        }
                    }
                }
                val userJidField =
                    ReflectionUtils.getFieldByExtendType(clazz, FMessageWpp.UserJid.TYPE_JID)
                if (userJidField != null) {
                    val jidObject = userJidField.get(chat)
                    val userJid = FMessageWpp.UserJid(jidObject)
                    if (!userJid.isNull) {
                        return userJid
                    }
                }

                var jid = getObjectField(chat, "A00")
                if (jid == null) {
                    jid = getObjectField(chat, "A01")
                }
                if (jid != null) {
                    val userJid = FMessageWpp.UserJid(jid)
                    if (!userJid.isNull) {
                        return userJid
                    }
                }

                return null
            } catch (_: Throwable) {
                return null
            }
        }

    }

    override fun doHook() {
        val bottomNavigationViewCls = Unobfuscator.loadBottomNavigationViewClass(classLoader)
        bottomNavigationViewCls.resolve().firstMethod {
            name = "getMaxItemCount"
            superclass()
            emptyParameters()
        }.hook {
            replaceAny { 99 }
        }

        if (pages.size == 1) return

        if (businessChats != null) {
            onListChanged = runCatching {
                Unobfuscator.loadOnConversationsListChangedMethod(classLoader)
            }.onFailure { logDebug(it) }.getOrNull()
        }

        // Setting group icon
        hookTabIcon()

        // Setting up fragments
        hookTabInstance()

        // Setting group tab name
        hookTabName()

        // Setting tab count
        hookTabCount()

        // Modifying tab list order
        hookTabList()

        // The tab stays when the switch cannot be shown
        runCatching { hookSwitch() }.onFailure { logDebug(it) }
    }

    private fun hookSwitch() {
        val pagerClass = WppCore.tabsPagerClass
        val viewPagerClass = classLoader.loadClass("androidx.viewpager.widget.ViewPager")
        val int = Int::class.javaPrimitiveType!!
        val currentItem = viewPagerClass.getMethod("getCurrentItem")
        val showPage = viewPagerClass.declaredMethods.single {
            it.returnType == Void.TYPE && it.parameterTypes.contentEquals(
                arrayOf(int, Boolean::class.javaPrimitiveType)
            )
        }.apply { isAccessible = true }

        ViewHookDispatcher.onAttachedToWindow(this) { view ->
            if (!pagerClass.isInstance(view)) return@onAttachedToWindow
            val switch = switches.getOrPut(view) {
                HomeChatSwitch(view as ViewGroup, pages, currentItem, showPage)
            }
            lastCounts?.let(switch::setCounts)
            switch.attach()
        }
        ViewHookDispatcher.onDetachedFromWindow(this) { view ->
            if (pagerClass.isInstance(view)) switches[view]?.detach()
        }

        pagerClass.resolve().firstMethod {
            name = "setCurrentItem"
            parameters(int)
            superclass()
        }.hook {
            before {
                if (switches[instance]?.isFalseTap(args[0] as Int) == true) result = null
            }
        }

        Unobfuscator.loadBottomNavigationViewClass(classLoader).resolve().optional(silent = true)
            .firstMethodOrNull {
                name = "setSelectedItemId"
                parameters(int)
                superclass()
            }?.hook {
                after { switches.values.forEach { it.syncBar() } }
            }
    }

    override fun getPluginName(): String {
        return "Separate Group"
    }

    private fun hookTabCount() {
        val enableCountMethod = Unobfuscator.loadEnableCountTabMethod(classLoader)
        val badgeWrapperConstructor = Unobfuscator.loadEnableCountTabBadgeWrapper(classLoader)
        val badgeItemConstructor = Unobfuscator.loadEnableCountTabBadgeItem(classLoader)
        val emptyBadgeClass = Unobfuscator.loadEnableCountTabEmptyBadgeClass(classLoader)
        logDebug(Unobfuscator.getMethodDescriptor(enableCountMethod))

        try {
            val unreadChatsMethod = Unobfuscator.loadUnreadChatsSetMethod(classLoader)
            if (unreadChatsMethod == null) {
                logDebug("Unread chats set not found, counting unread chats from the database")
            } else {
                unreadChatsMethod.hook {
                    after {
                        val chats = result as? Collection<*> ?: return@after
                        unreadChatsSnapshot = chats.filterNotNull()
                    }
                }
            }
        } catch (e: Throwable) {
            logDebug(e)
        }

        enableCountMethod.hook {
            before {
                val indexTab = args[2] as Int
                if (indexTab != tabs.indexOf(CHATS)) return@before

                result = null

                badgeScope.launch {
                    val counts = getUnseenChatCounts()
                    withContext(Dispatchers.Main) {
                        showCounts(counts)
                        // With the switch one tab stands for all of them.
                        val shared = switches.values.any { it.isActive }
                        for (page in if (shared) listOf(CHATS) else pages) {
                            if (!tabs.contains(page) || aliveTab(page) == null) continue
                            val count = if (shared) counts.values.sum() else counts[page] ?: 0
                            val badge = if (count <= 0) {
                                ReflectionUtils.getStaticObjectField(emptyBadgeClass, "A00")
                            } else {
                                val params =
                                    ReflectionUtils.initArray(badgeWrapperConstructor.parameterTypes)
                                params[0] = badgeItemConstructor.newInstance(count)
                                badgeWrapperConstructor.newInstance(*params)
                            }
                            invokeOriginal(args[0], badge, tabs.indexOf(page))
                        }
                    }
                }
            }
        }
    }

    /** The number of unread chats on each page. */
    private fun getUnseenChatCounts(): Map<Int, Int> {
        val chats = unreadChatsSnapshot?.map { FMessageWpp.UserJid(it) } ?: readUnseenChats()
        return chats.filterNot { it.isNull || it.isNewsletter || it.isStatus }
            .mapNotNull(::pageOf).groupingBy { it }.eachCount()
    }

    private fun readUnseenChats(): List<FMessageWpp.UserJid> {
        val db = MessageStore.getInstance().getDatabase() ?: return emptyList()

        val sql = """
        SELECT jid.raw_string
        FROM chat
        INNER JOIN jid ON jid._id = chat.jid_row_id
        WHERE chat.unseen_message_count <> 0
          AND chat.hidden = 0
          AND jid.server <> 'newsletter'
          AND NOT (jid.user = 'status' AND jid.server = 'broadcast')
          AND chat.archived = 0
          AND chat.chat_lock = 0
          AND (chat.group_type = 0 OR chat.group_type = 6)
        """.trimIndent()

        return db.rawQuery(sql, null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(FMessageWpp.UserJid(cursor.getString(0)))
            }
        }
    }

    private fun hookTabIcon() {
        val iconTabMethod = Unobfuscator.loadIconTabMethod(classLoader)
        logDebug(Unobfuscator.getMethodDescriptor(iconTabMethod))
        val menuAddAndroidX = Unobfuscator.loadAddMenuAndroidX(classLoader)
        logDebug(menuAddAndroidX.toString())
        val customizeGroupIcon = ThreadLocal.withInitial { false }

        menuAddAndroidX.hook {
            after {
                if (customizeGroupIcon.get() != true) return@after
                if (args.size <= 2) return@after
                val menuItem = result as? MenuItem ?: return@after
                when (args[1] as Int) {
                    GROUPS -> menuItem.setIcon(
                        Utils.getID(
                            "home_tab_communities_selector",
                            "drawable"
                        )
                    )

                    BUSINESS -> menuItem.icon = DesignUtils.getDrawable(R.drawable.ic_business)
                }
            }
        }

        iconTabMethod.hook {
            before {
                customizeGroupIcon.set(true)
            }
            after {
                customizeGroupIcon.remove()
            }
        }
    }

    @SuppressLint("ResourceType")
    private fun hookTabName() {
        val tabNameMethod = Unobfuscator.loadTabNameMethod(classLoader)
        tabNameMethod.hook {
            before {
                when (args[0] as Int) {
                    GROUPS -> result = UnobfuscatorCache.getInstance().getString("groups")
                    BUSINESS -> result = Utils.getString(R.string.business_tab)
                }
            }
        }
    }

    private fun hookTabInstance() {
        val cFragClass = Unobfuscator.findFirstClassUsingName(
            classLoader,
            StringMatchType.EndsWith,
            ".ConversationsFragment"
        )

        val getTabMethod = Unobfuscator.loadGetTabMethod(classLoader)
        logDebug(Unobfuscator.getMethodDescriptor(getTabMethod))

        val methodTabInstance = Unobfuscator.loadTabFragmentMethod(classLoader)
        logDebug(Unobfuscator.getMethodDescriptor(methodTabInstance))

        val recreateFragmentMethod = Unobfuscator.loadRecreateFragmentConstructor(classLoader)

        val pattern = Pattern.compile("android:switcher:\\d+:(\\d+)")

        val fragmentClass = Unobfuscator.loadFragmentClass(classLoader)

        recreateFragmentMethod.hook {
            after {
                val string: String
                val arg0 = args[0]
                if (arg0 is Bundle) {
                    @Suppress("DEPRECATION")
                    val state = arg0.getParcelable<android.os.Parcelable>("state") ?: return@after
                    string = state.toString()
                } else {
                    string = args[2].toString()
                }
                val matcher = pattern.matcher(string)
                if (matcher.find()) {
                    val tabId = matcher.group(1)?.toIntOrNull() ?: return@after
                    if (tabId in pages) {
                        val fragmentField = ReflectionUtils.getFieldByType(
                            instance.javaClass,
                            fragmentClass
                        )
                        val convFragment =
                            ReflectionUtils.getObjectField(fragmentField, instance)
                        tabInstances.remove(tabId)
                        if (convFragment != null) {
                            tabInstances[tabId] = WeakReference(convFragment)
                        }
                    }
                }
            }
        }

        getTabMethod.hook {
            before {
                val tabId = tabs[args[0] as Int]
                if (tabId in pages) {
                    val convFragment = cFragClass.declaredConstructors.first {
                        it.parameterCount == 0
                    }.newInstance()
                    result = convFragment
                }
            }
            after {
                val tabId = tabs[args[0] as Int]
                tabInstances.remove(tabId)
                result?.let { tabInstances[tabId] = WeakReference(it) }
            }
        }

        methodTabInstance.hook {
            after {
                val chatsList = result as List<*>
                val resultList = filterChat(instance, chatsList)
                result = resultList
            }
        }

        val fabintMethod = Unobfuscator.loadFabMethod(classLoader)
        logDebug(Unobfuscator.getMethodDescriptor(fabintMethod))

        fabintMethod.hook {
            after {
                pages.drop(1).firstOrNull { aliveTab(it) == instance }?.let { result = it }
            }
        }

        val publishResultsMethod = Unobfuscator.loadGetFiltersMethod(classLoader)
        logDebug(Unobfuscator.getMethodDescriptor(publishResultsMethod))

        publishResultsMethod.hook {
            before {
                val filters = args[1]
                if (filters?.javaClass == publishResultsMethod.parameterTypes[1]) {
                    result = null
                    return@before
                }
                val chatsList = ReflectionUtils.getObjectField(filters, "values") as List<*>
                val baseField = ReflectionUtils.getFieldByExtendType(
                    publishResultsMethod.declaringClass,
                    BaseAdapter::class.java
                ) ?: return@before
                val convField = ReflectionUtils.getFieldByType(baseField.type, cFragClass)
                val thiz = convField!!.get(baseField.get(instance)) ?: return@before
                val resultList = filterChat(thiz, chatsList)
                ReflectionUtils.setObjectField(filters, "values", resultList)
                ReflectionUtils.setIntField(filters, "count", resultList.size)
            }
        }
    }

    private fun filterChat(thiz: Any, chatsList: List<*>): List<*> {
        val page = pages.firstOrNull { aliveTab(it) == thiz } ?: return chatsList
        checkBusinesses()

        val editableChatList = ArrayListFilter(
            { userJid -> pageOf(userJid) == page },
            includeWhenUnresolved = page == CHATS && !splitGroups
        )
        @Suppress("UNCHECKED_CAST")
        editableChatList.addAll(chatsList as Collection<Any>)
        return editableChatList
    }

    /** The page that shows the chat, or null if none of them does. */
    private fun pageOf(jid: FMessageWpp.UserJid): Int? = when {
        jid.isGroup || jid.isBroadcast -> if (splitGroups) GROUPS else CHATS
        jid.isContact -> if (isBusiness(jid)) BUSINESS else CHATS
        else -> if (splitGroups) null else CHATS
    }

    private fun isBusiness(jid: FMessageWpp.UserJid) =
        businessChats?.contains(listOfNotNull(jid.phoneRawString, jid.userRawString)) == true

    /**
     * WhatsApp can learn that a chat is with a business only after the chat is in the list. So the
     * accounts are read again shortly after the list was filtered, away from the main thread.
     */
    private fun checkBusinesses() {
        val businessChats = businessChats ?: return
        if (businessCheck?.isActive == true) return
        businessCheck = badgeScope.launch {
            delay(BUSINESS_CHECK_MS)
            if (!businessChats.refresh()) return@launch
            val counts = getUnseenChatCounts()
            withContext(Dispatchers.Main) {
                showCounts(counts)
                val onListChanged = onListChanged ?: return@withContext
                pages.mapNotNull(::aliveTab).forEach { onListChanged.invoke(it) }
            }
        }
    }

    private fun showCounts(counts: Map<Int, Int>) {
        lastCounts = counts
        switches.values.forEach { it.setCounts(counts) }
    }

    private fun hookTabList() {
        val onCreateTabList = Unobfuscator.loadTabListMethod(classLoader)
        logDebug(Unobfuscator.getMethodDescriptor(onCreateTabList))

        onCreateTabList.hook {
            after {
                val updatedTabs = result as? ArrayList<Int> ?: return@after
                // Last one first, as each takes the place next to the chats.
                for (page in pages.drop(1).reversed()) {
                    if (page in updatedTabs) continue
                    updatedTabs.add(if (updatedTabs.isEmpty()) 0 else 1, page)
                }
                tabs = updatedTabs
            }
        }
    }


    class ArrayListFilter(
        private val filter: Predicate<FMessageWpp.UserJid>,
        private val includeWhenUnresolved: Boolean,
    ) : ArrayList<Any>() {


        fun addAllFromList(elements: List<*>) {
            for (chat in elements) {
                if (chat != null && shouldInclude(chat)) {
                    super.add(chat)
                }
            }
        }

        override fun add(index: Int, element: Any) {
            if (shouldInclude(element)) {
                super.add(index, element)
            }
        }

        override fun add(element: Any): Boolean {
            if (shouldInclude(element)) {
                return super.add(element)
            }
            return true
        }

        override fun addAll(elements: Collection<Any>): Boolean {
            for (chat in elements) {
                if (shouldInclude(chat)) {
                    super.add(chat)
                }
            }
            return true
        }

        private fun shouldInclude(chat: Any): Boolean {
            val userJid = resolveUserJid(chat) ?: return includeWhenUnresolved
            return filter.test(userJid)
        }
    }

}
