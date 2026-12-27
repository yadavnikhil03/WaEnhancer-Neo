package com.wmods.wppenhacer.xposed.core

internal object SupportedVersions {

    /** Entries look like "2.27.1.xx". That covers 2.27.1.71, but not 2.27.10.5. */
    fun contains(supported: Collection<String>, version: String): Boolean =
        supported.any { "$version.".startsWith(it.removeSuffix("xx")) }
}
