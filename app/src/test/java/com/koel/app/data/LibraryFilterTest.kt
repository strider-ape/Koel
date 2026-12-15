package com.koel.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LibraryFilterTest {

    private fun rec(name: String?, number: String?, incoming: Boolean = true) =
        Recording(File("x.m4a"), name, number, incoming, startedAt = 0, durationMs = null)

    private val bhavin = rec("Bhavin Bhai BMWi", "+916356633838")
    private val maryam = rec("مریم رضایی", "+989123456789", incoming = false)
    private val stranger = rec(null, "+919876543210")
    private val hidden = rec(null, null, incoming = false)
    private val all = listOf(bhavin, maryam, stranger, hidden)

    private fun search(q: String) = LibraryFilter.apply(all, q, CallFilter.ALL)

    @Test fun emptySearchShowsEverything() {
        assertEquals(all, search(""))
        assertEquals(all, search("   "))
    }

    @Test fun namesMatchAnywhereIgnoringCase() {
        assertEquals(listOf(bhavin), search("bmw"))
        assertEquals(listOf(bhavin), search("BHAI"))
        assertEquals(listOf(maryam), search("رضایی"))
    }

    @Test fun numbersMatchByDigitsHoweverTheyAreTyped() {
        assertEquals(listOf(stranger), search("98765 43210"))
        assertEquals(listOf(stranger), search("+91 98765"))
        assertEquals(listOf(bhavin), search("6356-633"))
        assertEquals(listOf(maryam), search("۹۱۲۳")) // Persian digits
        assertEquals(listOf(stranger), search("९८७६")) // Devanagari digits
    }

    @Test fun digitsInsideANameSearchDoNotMatchNumbers() {
        assertTrue(search("Bhai 63").isEmpty())
    }

    @Test fun unknownCallerCanBeFoundByItsLabel() {
        assertEquals(listOf(hidden), search("unknown"))
    }

    @Test fun filters() {
        assertEquals(listOf(bhavin, stranger), LibraryFilter.apply(all, "", CallFilter.INCOMING))
        assertEquals(listOf(maryam, hidden), LibraryFilter.apply(all, "", CallFilter.OUTGOING))
        assertEquals(listOf(stranger, hidden), LibraryFilter.apply(all, "", CallFilter.UNKNOWN))
    }

    @Test fun searchAndFilterTogether() {
        assertEquals(listOf(stranger), LibraryFilter.apply(all, "9876", CallFilter.UNKNOWN))
        assertTrue(LibraryFilter.apply(all, "bhavin", CallFilter.OUTGOING).isEmpty())
        assertFalse(LibraryFilter.matches(hidden, "1"))
    }

    @Test fun starredShowsOnlyStarredCalls() {
        val starred = maryam.copy(starred = true)
        val list = listOf(bhavin, starred, stranger)
        assertEquals(listOf(starred), LibraryFilter.apply(list, "", CallFilter.STARRED))
        assertEquals(listOf(starred), LibraryFilter.apply(list, "رضایی", CallFilter.STARRED))
        assertTrue(LibraryFilter.apply(list, "bhavin", CallFilter.STARRED).isEmpty())
    }
}
