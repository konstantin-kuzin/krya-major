package ru.piano.check

import org.junit.Assert.*
import org.junit.Test

class InputCheckTest {
    private var state = InputCheck()
    private var clock = 0L
    private val stream = MidiStream()

    private fun send(vararg bytes: Int, delayMs: Int = 100) {
        clock += delayMs * 1_000_000L
        val packet = bytes.map { it.toByte() }.toByteArray()
        state = stream.read(packet, 0, bytes.size, clock, clock).fold(state, InputCheck::accept)
    }

    @Test fun middleCRequiresMatchingRelease() {
        send(0x80, 60, 30, 0x90, 48, 40, 48, 0)
        assertFalse(state.verified)
        assertEquals(48, state.lastNote)
        send(0x90, 60, 40)
        assertFalse(state.verified)
        send(0x81, 60, 31)
        assertFalse(state.verified)
        assertEquals(setOf(60), state.held)
        send(0x80, 60, 41)
        assertTrue(state.verified)
        assertTrue(state.held.isEmpty())
        assertEquals(4, state.history.size)
    }

    @Test fun zeroVelocityAndRepeatedAttacks() {
        send(0x90, 60, 50, 60, 70)
        assertTrue(state.history.first().interrupted)
        assertFalse(state.verified)
        send(60, 0, 60, 0)
        assertTrue(state.verified)
        assertEquals(3, state.history.size)
        send(60, 90, 60, 0)
        assertEquals(1, state.extraNotes)
    }

    @Test fun detectsTwoMoreNotesAndThreeSimultaneousKeys() {
        send(0x90, 60, 72, 60, 0, 62, 70, 62, 0, 64, 70, 64, 0)
        assertEquals(2, state.extraNotes)
        assertTrue(state.chord.isEmpty())
        send(64, 90, 60, 100, 67, 85)
        assertEquals(setOf(60, 64, 67), state.held)
        send(67, 0, 64, 0, 60, 0)
        assertEquals(listOf(60, 64, 67), state.chord)
        assertTrue(state.held.isEmpty())
    }

    @Test fun chordCannotSkipSingleNotesOrPassBeforeRelease() {
        send(0x90, 60, 80, 60, 0)
        send(60, 80, 64, 80, 67, 80, 60, 0, 64, 0, 67, 0)
        assertEquals(0, state.extraNotes)
        assertTrue(state.chord.isEmpty())
        send(62, 80, 62, 0, 64, 80, 64, 0)
        send(60, 80, 64, 80, 67, 80, 60, 0, 64, 0)
        assertTrue(state.chord.isEmpty())
        send(67, 0)
        assertEquals(listOf(60, 64, 67), state.chord)
    }

    @Test fun pedalFromUnselectedChannelCannotPassCheck() {
        send(0xb2, 64, 127, 0x90, 60, 80, 60, 0, 0xb0, 64, 0)
        assertFalse(state.pedalChecked)
    }

    @Test fun sustainNeverReplacesKeyRelease() {
        send(0x90, 60, 1, 0xb0, 64, 64)
        assertTrue(state.pedal == true)
        assertFalse(state.verified)
        send(0x80, 60, 0)
        assertTrue(state.verified)
        assertTrue(state.held.isEmpty())
        assertFalse(state.pedalChecked)
        send(0xb0, 64, 63)
        assertTrue(state.pedal == false)
        assertTrue(state.pedalChecked)
    }

    @Test fun layeredCopiesDoNotCount() {
        send(0x93, 60, 60)
        send(0x94, 60, 79, delayMs = 5)
        send(0x84, 60, 0)
        assertFalse(state.verified)
        send(0x83, 60, 0)
        assertEquals(4, state.channel)
        assertTrue(state.verified)
        assertEquals(2, state.history.size)
    }

    @Test fun channelSwitchRechecksInputAndClearsKeys() {
        send(0x91, 60, 50, 60, 0, 62, 40, 0xb1, 64, 127)
        send(0x92, 70, 88)
        assertEquals(3, state.channel)
        assertFalse(state.verified)
        assertTrue(state.changedChannel)
        assertNull(state.pedal)
        assertEquals(setOf(70), state.held)
        send(70, 0, 60, 60, 60, 0)
        assertTrue(state.verified)
        assertFalse(state.changedChannel)
    }

    @Test fun journalIsBoundedAndNewestFirst() {
        repeat(30) { send(0x90, 60, 100, 60, 0) }
        assertEquals(32, state.history.size)
        assertEquals(clock, state.history[0].event.timeNanos)
        assertEquals(Action.UP, state.history[0].event.action)
    }

    @Test fun noteNamesCoverPianoRange() {
        assertEquals("Ля0", noteName(21))
        assertEquals("До4", noteName(60))
        assertEquals("Фа♯4", noteName(66))
        assertEquals("До8", noteName(108))
    }

    @Test fun outOfOctaveKeyAndTargetBothFitKeyboard() {
        for (key in 21..108) {
            val whites = displayedWhiteKeys(InputCheck(held = setOf(key)))
            assertTrue(60 in whites)
            assertTrue(whites.first() >= 21 && whites.last() <= 108)
            assertTrue(key in whites || (key - 1 in whites && key + 1 in whites))
        }
    }

    @Test fun chordWithBlackKeyAboveVisibleOctaves() {
        val whites = displayedWhiteKeys(InputCheck(held = setOf(48, 62, 73), verified = true))
        assertTrue(48 in whites && 62 in whites && 72 in whites && 74 in whites)
    }
}
