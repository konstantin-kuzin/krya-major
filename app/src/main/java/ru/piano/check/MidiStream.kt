package ru.piano.check

internal enum class Action { DOWN, UP, PEDAL }

internal data class MidiEvent(
    val action: Action,
    val channel: Int, // 1..16
    val number: Int,
    val value: Int,
    val timeNanos: Long,
    val arrivalNanos: Long,
    val hasTimestamp: Boolean,
)

/** One parser per open MIDI 1.0 byte stream. No reference to the framework's buffer escapes. */
internal class MidiStream {
    private var status = 0
    private var first = -1
    private var started = 0L
    private var received = 0L

    fun read(bytes: ByteArray, offset: Int, count: Int, timestamp: Long, arrival: Long): List<MidiEvent> {
        require(offset >= 0 && count >= 0 && offset <= bytes.size - count)
        val events = mutableListOf<MidiEvent>()
        for (i in offset until offset + count) {
            val b = bytes[i].toInt() and 0xff
            when {
                b >= 0xf8 -> continue // Real-time bytes can appear anywhere.
                b >= 0x80 -> {
                    // System Common and SysEx cancel running status. Ignore their payloads.
                    status = if (b < 0xf0) b else 0
                    first = -1
                    started = timestamp
                    received = arrival
                }
                status == 0 || status in 0xc0..0xdf -> continue // one-byte messages
                first < 0 -> {
                    first = b
                    if (received == 0L) {
                        started = timestamp
                        received = arrival
                    }
                }
                else -> {
                    val number = first
                    first = -1
                    val action = when (status and 0xf0) {
                        0x80 -> Action.UP
                        0x90 -> if (b == 0) Action.UP else Action.DOWN
                        0xb0 -> if (number == 64) Action.PEDAL else null
                        else -> null
                    }
                    if (action != null && (action == Action.PEDAL || number in 21..108)) {
                        events += MidiEvent(
                            action, (status and 15) + 1, number, b,
                            if (started == 0L) received else started, received, started != 0L
                        )
                    }
                    received = 0L
                }
            }
        }
        return events
    }
}
