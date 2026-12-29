package com.wmods.wppenhacer.xposed.core.devkit

import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.BatchFindMethodUsingStrings
import org.luckypray.dexkit.query.FindClass
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.enums.StringMatchType
import org.luckypray.dexkit.query.matchers.ClassMatcher
import org.luckypray.dexkit.query.matchers.MethodMatcher
import org.luckypray.dexkit.query.matchers.base.StringMatcher
import org.luckypray.dexkit.result.ClassData
import org.luckypray.dexkit.result.MethodData

/**
 * Finds the methods that use many texts in one pass, which takes about as long as a few
 * single searches. A search for one of them then only has to look at these methods instead of all
 * of WhatsApp. It still checks everything it did before, so the results stay the same.
 */
internal class SearchIndex(bridge: DexKitBridge, texts: Collection<String>) {

    private val byText = HashMap<String, List<MethodData>>()

    init {
        if (texts.isNotEmpty()) {
            val search = BatchFindMethodUsingStrings.create()
            texts.toSet().forEach { search.addSearchGroup(it, listOf(it), StringMatchType.Contains) }
            byText.putAll(bridge.batchFindMethodUsingStrings(search))
        }
    }

    /** Limits the search to the methods that can match. Returns false if there are none. */
    fun narrow(query: FindMethod): Boolean {
        if (query.searchMethods != null || query.searchClasses != null) return true
        val methods = methodsFor(query.matcher ?: return true) ?: return true
        query.searchMethods = methods
        return methods.isNotEmpty()
    }

    /** Limits the search to the classes that can match. Returns false if there are none. */
    fun narrow(query: FindClass): Boolean {
        if (query.searchClasses != null) return true
        val classes = classesFor(query.matcher ?: return true) ?: return true
        query.searchClasses = classes
        return classes.isNotEmpty()
    }

    /** All methods that can match, or null if that is not known. */
    private fun methodsFor(matcher: MethodMatcher): Collection<MethodData>? {
        val known = ArrayList<Collection<MethodData>>()
        matcher.usingStringsMatcher?.mapNotNullTo(known, ::methodsFor)
        matcher.anyOfMatchers?.takeIf { it.isNotEmpty() }?.map { methodsFor(it) ?: return@map null }
            ?.takeIf { null !in it }?.let { options ->
                known.add(options.flatMap { it!! }.distinctBy { it.descriptor })
            }
        return known.minByOrNull { it.size }
    }

    // The index holds the methods with a text that contains the wanted one, in the same case.
    private fun methodsFor(text: StringMatcher): Collection<MethodData>? =
        if (text.ignoreCase || text.matchType == StringMatchType.SimilarRegex) null else byText[text.value]

    private fun classesFor(matcher: ClassMatcher): Collection<ClassData>? {
        val methods = ArrayList<Collection<MethodData>>()
        matcher.usingStringsMatcher?.mapNotNullTo(methods, ::methodsFor)
        matcher.methodsMatcher?.methodsMatcher?.mapNotNullTo(methods, ::methodsFor)
        matcher.anyOfMatchers?.takeIf { it.isNotEmpty() }?.map { classesFor(it) }
            ?.takeIf { null !in it }?.let { options ->
                val any = options.flatMap { it!! }.distinctBy { it.descriptor }
                val fewest = methods.minByOrNull { it.size }
                if (fewest == null || any.size <= fewest.size) return any
            }
        return methods.minByOrNull { it.size }?.let { found ->
            found.distinctBy { it.declaredClassName }.mapNotNull { it.declaredClass }
        }
    }
}
