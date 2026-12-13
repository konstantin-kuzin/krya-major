package ru.piano.check

import org.junit.Assert.*
import org.junit.Test

class MidiStreamTest {
    private val reader = MidiStream()

    private fun read(vararg bytes: Int, time: Long = 11L, arrival: Long = 15L): List<MidiEvent> =
        reader.read(ByteArray(bytes.size) { bytes[it].toByte() }, 0, bytes.size, time, arrival)

    @Test fun respectsOffsetsAndRunningStatus() {
        val bytes = byteArrayOf(91, 0x9f.toByte(), 60, 127, 60, 0, 0x80.toByte(), 42, 0)
        val events = reader.read(bytes, 1, 5, 90, 110)
        assertEquals(listOf(
            MidiEvent(Action.DOWN, 16, 60, 127, 90, 110, true),
            MidiEvent(Action.UP, 16, 60, 0, 90, 110, true),
        ), events)
    }

    @Test fun splitMessagesKeepInitialTimeAndHandleClock() {
        assertTrue(read(0x91, 60).isEmpty())
        val first = read(0xf8, 92, 63, time = 20, arrival = 22).single()
        assertEquals(11L, first.timeNanos)
        assertEquals(15L, first.arrivalNanos)
        val second = read(0xfe, 103, time = 55, arrival = 60).single()
        assertEquals(63, second.number)
        assertEquals(20L, second.timeNanos)
        assertEquals(2, second.channel)
    }

    @Test fun zeroTimestampFallsBackToCallbackClock() {
        val event = read(0x80, 60, 31, time = 0, arrival = 123).single()
        assertEquals(123L, event.timeNanos)
        assertFalse(event.hasTimestamp)
        assertEquals(Action.UP, event.action)
    }

    @Test fun ignoresNonPianoEventsAndCancelsStatusAfterSystemMessages() {
        val events = read(99, 0x90, 21, 1, 0xf0, 1, 2, 0xf7, 46, 60,
            0xe0, 60, 90, 0xa2, 44, 99, 0xb0, 7, 100, 0xc3, 5, 0xd4, 20,
            0x90, 19, 100, 109, 60, 108, 80, 0xf2, 30, 40, 50, 60)
        assertEquals(listOf(21, 108), events.map { it.number })
    }

    @Test fun newStatusDiscardsBrokenNote() {
        val events = read(0x90, 60, 0xb0, 64, 127, 64, 0, 0x8e, 61, 89)
        assertEquals(listOf(Action.PEDAL, Action.PEDAL, Action.UP), events.map { it.action })
        assertEquals(15, events.last().channel)
    }

    @Test fun allPacketBoundariesGiveSameResult() {
        val raw = intArrayOf(0x90, 60, 99, 0xf8, 64, 80, 67, 87, 0xb0, 64, 64,
            0x80, 60, 0, 64, 0, 67, 0, 0xb0, 64, 63).map { it.toByte() }.toByteArray()
        val expected = reader.read(raw, 0, raw.size, 1L, 2L)
        for (split in 0..raw.size) {
            val r = MidiStream()
            val actual = r.read(raw, 0, split, 1, 2) + r.read(raw, split, raw.size - split, 1, 2)
            assertEquals(expected, actual)
        }
    }
}
