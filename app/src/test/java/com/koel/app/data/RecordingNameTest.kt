package com.koel.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingNameTest {

    private val ts = "2026-12-14_10-30-00"

    private fun roundTrip(name: String?, number: String?, incoming: Boolean = true): RecordingName.Parts {
        val file = RecordingName.build(ts, incoming, name, number)
        assertTrue("extension: $file", file.endsWith(".m4a"))
        return RecordingName.parse(file.removeSuffix(".m4a"))
    }

    // --- Every script comes back exactly as the contact was saved (issue #1) ---

    @Test fun persianNameIsKept() {
        val p = roundTrip("علی رضایی", "+98 912 345 6789")
        assertEquals("علی رضایی", p.name)
        assertEquals("+989123456789", p.number)
        assertTrue(p.incoming)
        assertEquals(ts, p.timestamp)
    }

    @Test fun persianZeroWidthNonJoinerIsKept() {
        // "Mehdizadeh" with ZWNJ between مهدی and زاده: without it the word is misspelt.
        val name = "مهدی‌زاده"
        assertEquals(name, roundTrip(name, null).name)
    }

    @Test fun persianDigitsInNameAreKept() {
        assertEquals("خانه ۲", roundTrip("خانه ۲", null).name)
    }

    @Test fun arabicUrduNamesAreKept() {
        assertEquals("محمد عبدالله", roundTrip("محمد عبدالله", null).name)
        assertEquals("عمران خان", roundTrip("عمران خان", null).name)
    }

    @Test fun gujaratiVowelSignsAreKept() {
        // િ ી ્ are combining marks: a letters-and-digits-only filter would drop them.
        assertEquals("દીપ ગિરિ", roundTrip("દીપ ગિરિ", null).name)
        assertEquals("ક્ષિતિજ", roundTrip("ક્ષિતિજ", null).name)
    }

    @Test fun hindiConjunctsAreKept() {
        assertEquals("राजेश कुमार", roundTrip("राजेश कुमार", null).name)
        assertEquals("श्रीमती", roundTrip("श्रीमती", null).name)
    }

    @Test fun otherScriptsAreKept() {
        for (name in listOf("Дмитрий Иванов", "王小明", "김민수", "Ελένη", "שרה כהן", "Zoë O'Brien-Smith", "José Núñez")) {
            assertEquals(name, roundTrip(name, "12345").name)
        }
    }

    @Test fun emojiAreKeptWhole() {
        assertEquals("Mom ❤️", roundTrip("Mom ❤️", null).name)
        assertEquals("👨‍👩‍👧 Family",
            roundTrip("👨‍👩‍👧 Family", null).name)
    }

    @Test fun decomposedAccentsAreNormalised() {
        // e + combining acute -> é, so the same contact always gets the same file name.
        assertEquals("André", RecordingName.cleanName("André"))
    }

    @Test fun englishNameStillWorks() {
        val p = roundTrip("John Smith", "+1 (555) 010-9999", incoming = false)
        assertEquals("John Smith", p.name)
        assertEquals("+15550109999", p.number)
        assertFalse(p.incoming)
    }

    @Test fun underscoresInANameAreKept() {
        assertEquals("ali_reza", roundTrip("ali_reza", "123").name)
    }

    // --- What a file name cannot hold is removed ---

    @Test fun reservedCharactersBecomeSpaces() {
        assertEquals("Mom Dad home", RecordingName.cleanName("Mom/Dad: home?"))
        assertEquals("a b c d e f", RecordingName.cleanName("a\\b*c\"d<e>|f"))
    }

    @Test fun bidiOverridesAndControlsAreRemoved() {
        // RLO could make "abc.m4a" display as something else; LRM/RLM/isolates are invisible.
        assertEquals("abc", RecordingName.cleanName("‮abc"))
        assertEquals("علی", RecordingName.cleanName("‏علی‎"))
        assertEquals("علی", RecordingName.cleanName("⁧علی⁩"))
        assertEquals("ab", RecordingName.cleanName("a\u0000\u0007b"))
        assertEquals("ab", RecordingName.cleanName("﻿a­b"))
    }

    @Test fun whitespaceIsTidied() {
        assertEquals("Ali Reza", RecordingName.cleanName("  Ali\t\n  Reza  "))
    }

    @Test fun separatorCannotAppearInsideAName() {
        assertEquals("a_b", RecordingName.cleanName("__a____b__"))
        val p = roundTrip("x__y", "123")
        assertEquals("x_y", p.name)
        assertEquals("123", p.number)
    }

    @Test fun noHiddenOrTrailingDotFiles() {
        assertEquals("hidden", RecordingName.cleanName("...hidden"))
        assertEquals("Dr. Who", RecordingName.cleanName("Dr. Who."))
    }

    @Test fun nothingUsableMeansNoName() {
        assertNull(RecordingName.cleanName(null))
        assertNull(RecordingName.cleanName(""))
        assertNull(RecordingName.cleanName("   "))
        assertNull(RecordingName.cleanName("///"))
        assertNull(RecordingName.cleanName("‮‏"))
    }

    // --- Numbers ---

    @Test fun numbersKeepDigitsAndPlus() {
        assertEquals("+989123456789", RecordingName.cleanNumber("+98 (912) 345-6789"))
        assertEquals("09123456789", RecordingName.cleanNumber("۰۹۱۲۳۴۵۶۷۸۹")) // Persian digits
        assertEquals("0123456", RecordingName.cleanNumber("٠١٢٣٤٥٦")) // Arabic-Indic digits
        assertEquals("9876543210", RecordingName.cleanNumber("९८७६५४३२१०")) // Devanagari digits
    }

    @Test fun hiddenOrEmptyNumbersAreUnknown() {
        assertNull(RecordingName.cleanNumber(null))
        assertNull(RecordingName.cleanNumber(""))
        assertNull(RecordingName.cleanNumber("-1")) // private / withheld
        assertNull(RecordingName.cleanNumber("-2"))
        assertNull(RecordingName.cleanNumber("Private"))
    }

    @Test fun noNameUsesNumber() {
        val file = RecordingName.build(ts, true, null, "+98 912 345 6789")
        assertEquals("${ts}__in__+989123456789.m4a", file)
        val p = RecordingName.parse(file.removeSuffix(".m4a"))
        assertNull(p.name)
        assertEquals("+989123456789", p.number)
    }

    @Test fun nameWithoutNumber() {
        val file = RecordingName.build(ts, true, "علی", null)
        assertEquals("${ts}__in__علی__unknown.m4a", file)
        val p = RecordingName.parse(file.removeSuffix(".m4a"))
        assertEquals("علی", p.name)
        assertNull(p.number)
    }

    @Test fun nothingKnown() {
        val file = RecordingName.build(ts, false, null, null)
        assertEquals("${ts}__out__unknown.m4a", file)
        val p = RecordingName.parse(file.removeSuffix(".m4a"))
        assertNull(p.name)
        assertNull(p.number)
    }

    // --- Length limits: cut between whole characters, stay under 255 bytes ---

    @Test fun longGujaratiNameIsCutBetweenLetters() {
        val long = "ગિરિરાજ ".repeat(40).trim()
        val cut = RecordingName.cleanName(long)!!
        assertTrue(RecordingName.utf8Length(cut) <= RecordingName.MAX_NAME_BYTES)
        assertTrue(long.startsWith(cut))
        val nextChar = long.codePointAt(cut.length)
        val type = Character.getType(nextChar).toByte()
        assertFalse("cut before a vowel sign", type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK)
    }

    @Test fun longPersianNameIsCutSafely() {
        val long = "مهدی‌زاده ".repeat(30).trim()
        val cut = RecordingName.cleanName(long)!!
        assertTrue(RecordingName.utf8Length(cut) <= RecordingName.MAX_NAME_BYTES)
        assertTrue(long.startsWith(cut))
        assertFalse("no joiner left dangling", cut.endsWith("‌"))
    }

    @Test fun longEmojiNameKeepsWholeEmoji() {
        val family = "👨‍👩‍👧" // 18 UTF-8 bytes
        val cut = RecordingName.cleanName(family.repeat(40))!!
        assertEquals(family.repeat(RecordingName.MAX_NAME_BYTES / 18), cut)
    }

    @Test fun noLoneSurrogatesAfterCutting() {
        val cut = RecordingName.cleanName("𝔸".repeat(100))!! // 𝔸, 4 bytes each
        assertEquals(RecordingName.MAX_NAME_BYTES / 4 * 2, cut.length)
        cut.forEachIndexed { i, c ->
            if (Character.isHighSurrogate(c)) assertTrue(Character.isLowSurrogate(cut[i + 1]))
        }
    }

    @Test fun worstCaseFileNameFitsFileSystems() {
        assertTrue(RecordingName.MAX_FILE_NAME_BYTES <= 255)
        val file = RecordingName.build(ts, false, "𝔸".repeat(500), "+" + "9".repeat(200))
        assertTrue(RecordingName.utf8Length(file) <= RecordingName.MAX_FILE_NAME_BYTES)
    }

    // --- Recordings saved by v0.5 and earlier still read sensibly ---

    @Test fun oldEnglishFileReadsAsBefore() {
        val p = RecordingName.parse("2026-10-12_09-15-00__in__John_Smith")
        assertEquals("John Smith", p.name)
        assertNull(p.number)
        assertTrue(p.incoming)
    }

    @Test fun oldNumberFileReadsAsNumber() {
        val p = RecordingName.parse("2026-10-12_09-15-00__out__+919876543210")
        assertNull(p.name)
        assertEquals("+919876543210", p.number)
        assertFalse(p.incoming)
    }

    @Test fun oldFileWithLostPersianNameShowsUnknown() {
        // What v0.5 saved for "علی رضایی": every letter replaced with "_".
        val p = RecordingName.parse("2026-10-16_22-00-00__in__________")
        assertNull(p.name)
    }

    @Test fun oldFileWithRunsOfUnderscoresIsNotMistakenForNewFormat() {
        assertEquals("Mr. Mrs. Shah", RecordingName.parse("2026-10-12_09-15-00__in__Mr.___Mrs._Shah").name)
        val p = RecordingName.parse("2026-10-12_09-15-00__in__John___123")
        assertEquals("John 123", p.name)
        assertNull(p.number)
    }

    @Test fun oldUnknownFile() {
        val p = RecordingName.parse("2026-10-12_09-15-00__in__unknown")
        assertNull(p.name)
        assertNull(p.number)
    }

    @Test fun strangeFileNamesDoNotCrash() {
        RecordingName.parse("")
        RecordingName.parse("random")
        RecordingName.parse("a__b")
        RecordingName.parse("a__in__b__c__d")
    }
}
