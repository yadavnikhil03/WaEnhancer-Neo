package com.wmods.wppenhacer.xposed.features.customization

/**
 * Tells chats with businesses apart from the others. WhatsApp keeps a certificate for every business
 * account. Its issuer shows whether it is a company, which sends its messages through the WhatsApp
 * Business Platform, or a shop that uses the WhatsApp Business app.
 *
 * [loadIssuers] returns the issuer for the jid of each business account, or null if it failed.
 */
class BusinessChats(
    private val includeShops: Boolean,
    private val always: Set<String>,
    private val never: Set<String>,
    private val loadIssuers: () -> Map<String, String>?
) {

    @Volatile
    private var accounts: Set<String>? = null

    /** [jids] are the names of one chat, which can have a phone number and a @lid. */
    fun contains(jids: Collection<String>): Boolean {
        if (jids.any(never::contains)) return false
        if (jids.any(always::contains)) return true
        if (accounts == null) refresh()
        val known = accounts ?: return false
        return jids.any(known::contains)
    }

    /** Reads the accounts again and returns whether they are different now. */
    @Synchronized
    fun refresh(): Boolean {
        val issuers = loadIssuers()
        // The list from before is better than none, which would move all chats back.
        if (issuers == null) {
            if (accounts == null) accounts = emptySet()
            return false
        }
        val found = issuers.filterValues { includeShops || !it.startsWith(SHOP_ISSUER) }.keys
        if (found == accounts) return false
        accounts = found
        return true
    }

    companion object {
        private const val SHOP_ISSUER = "smb:"

        /** Reads the contacts that were chosen in the settings, which are saved as "[a, b]". */
        fun parseContacts(value: String?): Set<String> = value.orEmpty()
            .removeSurrounding("[", "]")
            .split(',')
            .map(String::trim)
            .filterTo(HashSet(), String::isNotEmpty)
    }
}
