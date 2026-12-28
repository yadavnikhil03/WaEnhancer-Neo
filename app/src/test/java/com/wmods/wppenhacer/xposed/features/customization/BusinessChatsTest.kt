package com.wmods.wppenhacer.xposed.features.customization

import org.junit.Assert.*
import org.junit.Test

class BusinessChatsTest {
    private val company = "911111111111@s.whatsapp.net"
    private val companyLid = "22222222222222@lid"
    private val shop = "913333333333@s.whatsapp.net"
    private val friend = "914444444444@s.whatsapp.net"
    private var issuers: Map<String, String>? = mapOf(company to "ent:wa", shop to "smb:wa")

    private fun chats(
        shops: Boolean = false,
        always: Set<String> = emptySet(),
        never: Set<String> = emptySet()
    ) = BusinessChats(shops, always, never) { issuers }

    @Test fun separatesCompaniesFromShopsAndPeople() {
        val chats = chats()
        assertTrue(chats.contains(listOf(company)))
        assertFalse(chats.contains(listOf(shop)))
        assertFalse(chats.contains(listOf(friend)))
        assertTrue(chats(shops = true).contains(listOf(shop)))
    }

    @Test fun findsAccountsByEitherName() {
        assertTrue(chats().contains(listOf(companyLid, company)))
        issuers = mapOf(companyLid to "ent:wa")
        assertTrue(chats().contains(listOf(companyLid, company)))
    }

    @Test fun treatsUnknownIssuersAsCompanies() {
        issuers = mapOf(company to "")
        assertTrue(chats().contains(listOf(company)))
    }

    @Test fun chosenContactsComeFirst() {
        assertTrue(chats(always = setOf(friend)).contains(listOf(friend)))
        assertFalse(chats(never = setOf(company)).contains(listOf(companyLid, company)))
        assertFalse(chats(always = setOf(shop), never = setOf(shop)).contains(listOf(shop)))
    }

    @Test fun noticesNewAccounts() {
        val chats = chats()
        assertTrue(chats.refresh())
        assertFalse(chats.refresh())
        assertFalse(chats.contains(listOf(friend)))
        issuers = issuers!! + (friend to "ent:wa")
        assertTrue(chats.refresh())
        assertTrue(chats.contains(listOf(friend)))
    }

    @Test fun keepsTheAccountsWhenReadingFails() {
        val chats = chats()
        chats.refresh()
        issuers = null
        assertFalse(chats.refresh())
        assertTrue(chats.contains(listOf(company)))
        assertFalse(chats().contains(listOf(company)))
    }

    @Test fun readsChosenContacts() {
        assertEquals(setOf(company, shop), BusinessChats.parseContacts("[$company, $shop]"))
        assertEquals(emptySet<String>(), BusinessChats.parseContacts("[]"))
        assertEquals(emptySet<String>(), BusinessChats.parseContacts(""))
        assertEquals(emptySet<String>(), BusinessChats.parseContacts(null))
    }
}
