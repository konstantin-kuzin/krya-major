package ru.piano.check

import org.junit.Assert.*
import org.junit.Test

class PreviewCursorTest {
    @Test fun queuedNotesWaitForTheOutputIncludingTheFirstNoteOfAnExcerpt() {
        val cursor = PreviewCursor()
        cursor.mark(0, 12)
        cursor.mark(480, 13)
        cursor.presented(0)
        assertNull(cursor.beat)
        cursor.presented(1)
        assertEquals(12, cursor.beat)
        cursor.presented(480)
        assertEquals(12, cursor.beat)
        cursor.presented(481)
        assertEquals(13, cursor.beat)
        assertFalse(cursor.waiting)
    }

    @Test fun skipsStaleMarkersAndNeverMovesBackwards() {
        val cursor = PreviewCursor()
        cursor.mark(0, 0)
        cursor.mark(19200, 1)
        cursor.mark(28800, 2)
        cursor.mark(38400, 3)
        cursor.presented(29000)
        assertEquals(2, cursor.beat)
        cursor.presented(0)
        assertEquals(2, cursor.beat)
        assertTrue(cursor.waiting)
    }

    @Test fun onlyListeningWaitsForSoundAndTheExamStaysBlind() {
        val listen = LessonState(initialPlan(134).copy(mode=Mode.LISTEN), playing=true, awaitingSound=true)
        assertFalse(listen.showingBeat)
        val ready = listen.copy(awaitingSound=false)
        assertTrue(ready.showingBeat)
        assertFalse(ready.interrupted("").showingBeat)
        assertTrue(ready.copy(plan=ready.plan.copy(mode=Mode.WAIT)).showingBeat)
        assertFalse(ready.copy(count=1).showingBeat)
        assertFalse(ready.copy(plan=ready.plan.check()).showingBeat)
    }
}
