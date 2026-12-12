package org.shppointcap.app.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackJournalTest {

    @Test fun roundTrip() {
        val text = TrackJournal.header("track") +
            TrackJournal.line(1000, 49.12345678, -122.87654321) +
            TrackJournal.line(11000, 49.12355678, -122.87644321)
        val r = TrackJournal.parse(text)!!
        assertEquals("track", r.layer)
        assertEquals(2, r.fixes.size)
        assertEquals(49.12345678, r.fixes[0].lat, 1e-9)
        assertEquals(-122.87644321, r.fixes[1].lon, 1e-9)
        assertEquals(1000L, r.startMs)
    }

    @Test fun aLastLineCutByAKillIsIgnored() {
        val text = TrackJournal.header("track") +
            TrackJournal.line(1000, 49.1, -122.8) +
            TrackJournal.line(2000, 49.2, -122.9) + "3000,49.3"
        assertEquals(2, TrackJournal.parse(text)!!.fixes.size)
    }

    @Test fun notAJournal() {
        assertNull(TrackJournal.parse(null))
        assertNull(TrackJournal.parse(""))
        assertNull(TrackJournal.parse("hello\n1,2,3\n"))
    }

    @Test fun headerOnlyHasNoFixes() {
        val r = TrackJournal.parse(TrackJournal.header("Tracks 2026"))!!
        assertEquals("Tracks 2026", r.layer)
        assertTrue(r.fixes.isEmpty())
        assertNull(r.startMs)
    }

    @Test fun impossibleCoordinatesAreDropped() {
        val text = TrackJournal.header("t") + "1,95.0,-122.0\n2,NaN,-122.0\n3,49.0,-122.0\n"
        assertEquals(1, TrackJournal.parse(text)!!.fixes.size)
    }

    @Test fun fixAgeSeconds() {
        assertEquals(5L, FixAge.seconds(1_000_000_000L, 6_500_000_000L))
        assertEquals(0L, FixAge.seconds(9_000_000_000L, 1_000_000_000L)) // clock went backwards: not negative
    }

    @Test fun fixAgeStaleFromTenSeconds() {
        assertFalse(FixAge.isStale(9))
        assertTrue(FixAge.isStale(10))
    }

    @Test fun fixAgeLabels() {
        assertEquals("now", FixAge.label(0))
        assertEquals("now", FixAge.label(1))
        assertEquals("5 s ago", FixAge.label(5))
        assertEquals("STALE 21 s ago", FixAge.label(21))
        assertEquals("STALE 3 min ago", FixAge.label(200))
        assertEquals("STALE 2 h ago", FixAge.label(7300))
    }
}
