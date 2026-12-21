package com.koel.app.data

import android.provider.CallLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Matching a recording to its call-log row (issue #2: long-ringing incoming calls were "Unknown"). */
class CallLogLookupTest {

    private val began = 1_000_000_000L
    private val sec = 1_000L
    private val ended = began + 60 * sec

    /** A row; by default written the moment this call ended, like the real call log does. */
    private fun row(
        date: Long,
        type: Int = CallLog.Calls.INCOMING_TYPE,
        number: String = "+989121112233",
        written: Long = ended,
    ) = LogRow(date, type, number, cachedName = "مریم رضایی", written = written)

    private fun pick(vararg rows: LogRow) = CallLogLookup.pick(rows.toList(), began, ended)

    @Test fun anIncomingCallIsFoundHoweverLongItRang() {
        // Koel now matches the first ring, which is also what the call log is dated from.
        // Answered after 15 s: before the fix the row was looked for from 10 s before answering.
        val ringing = row(began - 80)
        assertEquals(ringing, pick(ringing))
        assertTrue(CallLogLookup.isSure(ringing, began, ended))
    }

    @Test fun anOutgoingCallIsFound() {
        val dialled = row(began - 400, CallLog.Calls.OUTGOING_TYPE)
        assertEquals(dialled, pick(dialled))
    }

    @Test fun takesTheClosestRow() {
        val previous = row(began - 9 * sec, CallLog.Calls.OUTGOING_TYPE, "+911111111111")
        val thisCall = row(began + 200)
        assertEquals(thisCall, pick(previous, thisCall))
    }

    @Test fun aCallThatRangInMeanwhileIsNeverTaken() {
        // Call waiting: a second caller rang during the recorded call and was missed or rejected.
        val missed = row(began + 2 * sec, CallLog.Calls.MISSED_TYPE, "+911111111111")
        val rejected = row(began + 1 * sec, CallLog.Calls.REJECTED_TYPE, "+912222222222")
        assertNull(pick(missed, rejected))
        val thisCall = row(began + 5 * sec)
        assertEquals(thisCall, pick(missed, rejected, thisCall))
    }

    @Test fun plainIncomingOrOutgoingRowsComeFirst() {
        val vendorType = row(began + 10, type = 100)
        val incoming = row(began + 2 * sec)
        assertEquals(incoming, pick(vendorType, incoming))
        assertEquals("used when nothing better is there", vendorType, pick(vendorType))
    }

    @Test fun rowsTooFarAwayAreAnotherCall() {
        assertNull(pick(row(began - 11 * sec), row(began + 11 * sec)))
        assertFalse(CallLogLookup.isSure(row(began - 5 * sec), began, ended))
    }

    @Test fun aCancelledDialJustBeforeIsNotThisCall() {
        // Seen on a real phone: a dial cancelled at once, then a redial 0.3 s later. The first
        // row was written before this call ended, so it is only used if this call's row never comes.
        val cancelled = row(began - 300, CallLog.Calls.OUTGOING_TYPE, "+911111111111", written = began + 100)
        assertFalse(CallLogLookup.isSure(cancelled, began, ended))
        assertEquals("while waiting for this call's row", cancelled, pick(cancelled))
        val thisCall = row(began - 50, CallLog.Calls.OUTGOING_TYPE)
        assertEquals(thisCall, pick(cancelled, thisCall))
        assertTrue(CallLogLookup.isSure(thisCall, began, ended))
    }

    @Test fun aRowWrittenJustBeforeKoelHeardTheCallEndIsThisCall() {
        assertTrue(CallLogLookup.isSure(row(began - 80, written = ended - 300), began, ended))
    }

    @Test fun phonesThatDontSayWhenARowWasWrittenStillGetANameAfterTheWait() {
        val noTime = row(began - 80, written = 0)
        assertEquals(noTime, pick(noTime))
        assertFalse(CallLogLookup.isSure(noTime, began, ended))
    }

    @Test fun aCallKoelOnlyNoticedMidwayIsTheOneThatEndedWithIt() {
        // Koel was restarted during the call and saw it at [began], two minutes after it rang.
        val thisCall = row(began - 120 * sec)
        val earlier = row(began - 600 * sec, CallLog.Calls.OUTGOING_TYPE, "+911111111111", written = began - 400 * sec)
        assertEquals(thisCall, CallLogLookup.pick(listOf(earlier, thisCall), began, ended, sawBegin = false))
        assertTrue(CallLogLookup.isSure(thisCall, began, ended, sawBegin = false))
        assertNull("this call's row isn't written yet", CallLogLookup.pick(listOf(earlier), began, ended, sawBegin = false))
    }

    @Test fun aLeftoverRecordingIsNamedAfterTheCallItWasPartOf() {
        val at = began + 30 * sec // the leftover started 30 s into the call
        val thisCall = row(began - 5 * sec)
        val before = row(began - 300 * sec, CallLog.Calls.OUTGOING_TYPE, "+911111111111", written = began - 200 * sec)
        val after = row(ended + 60 * sec, CallLog.Calls.OUTGOING_TYPE, "+912222222222", written = ended + 90 * sec)
        val missed = row(at - sec, CallLog.Calls.MISSED_TYPE, "+913333333333", written = at + sec)
        assertEquals(thisCall, CallLogLookup.spanning(listOf(before, thisCall, after, missed), at))
        assertNull(CallLogLookup.spanning(listOf(before, after, missed), at))
    }

    @Test fun aLeftoverThatStartedJustBeforeTheCallLogTimeStillMatches() {
        val dialled = row(began + 500, CallLog.Calls.OUTGOING_TYPE)
        assertEquals(dialled, CallLogLookup.spanning(listOf(dialled), began))
    }

    // The call log is written as a call ends, sometimes just after Koel hears that it did.

    private class FakeTime {
        var now = 0L
        val slept = mutableListOf<Long>()
        fun sleep(ms: Long) { slept += ms; now += ms }
    }

    @Test fun waitsForTheRowToBeWritten() {
        val t = FakeTime()
        val reads = mutableListOf<String?>(null, null, "row")
        val found = CallLogLookup.poll(8_000, read = { reads.removeAt(0) }, done = { true }, sleep = t::sleep, clock = { t.now })
        assertEquals("row", found)
        assertEquals(listOf(250L, 500L), t.slept)
    }

    @Test fun doesNotWaitWhenTheRowIsAlreadyThere() {
        val t = FakeTime()
        assertEquals("row", CallLogLookup.poll(8_000, read = { "row" }, done = { true }, sleep = t::sleep, clock = { t.now }))
        assertTrue(t.slept.isEmpty())
    }

    @Test fun givesUpAfterTheWaitWithTheBestItSaw() {
        val t = FakeTime()
        val found = CallLogLookup.poll(8_000, read = { "near" }, done = { false }, sleep = t::sleep, clock = { t.now })
        assertEquals("near", found)
        assertEquals(8_000L, t.now)
    }

    @Test fun givesUpWithNothingWhenNothingCame() {
        val t = FakeTime()
        assertNull(CallLogLookup.poll<String>(8_000, read = { null }, done = { true }, sleep = t::sleep, clock = { t.now }))
        assertEquals(8_000L, t.now)
    }
}
