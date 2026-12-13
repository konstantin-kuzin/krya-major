package ru.piano.check

private val names = listOf("До", "До♯", "Ре", "Ре♯", "Ми", "Фа", "Фа♯", "Соль", "Соль♯", "Ля", "Ля♯", "Си")
internal fun noteNameWithoutOctave(note: Int) = names[note % 12]
internal fun noteName(note: Int) = noteNameWithoutOctave(note) + (note / 12 - 1)
internal const val MIDDLE_C = 60

internal data class Entry(val event: MidiEvent, val interrupted: Boolean = false)

internal data class InputCheck(
    val channel: Int? = null,
    val changedChannel: Boolean = false,
    val held: Set<Int> = emptySet(),
    val lastNote: Int? = null,
    val pedal: Boolean? = null,
    val pedalPressed: Boolean = false,
    val pedalChecked: Boolean = false,
    val verified: Boolean = false,
    val extraNotes: Int = 0,
    val group: Set<Int> = emptySet(),
    val pendingChord: List<Int> = emptyList(),
    val chord: List<Int> = emptyList(),
    val history: List<Entry> = emptyList(),
) {
    fun accept(event: MidiEvent): InputCheck {
        val key = event.number
        val down = event.action == Action.DOWN
        if (channel != null && channel != event.channel) {
            // A layered voice can repeat the primary attack on another channel.
            if (!down) return this
            val previous = history.firstOrNull {
                it.event.channel == channel && it.event.action == Action.DOWN && it.event.number == key
            }
            if (previous != null && kotlin.math.abs(event.timeNanos - previous.event.timeNanos) < 40_000_000L) {
                return this
            }
            return InputCheck(changedChannel = true).accept(event)
        }
        if (event.action == Action.UP && key !in held) return this
        val entry = Entry(event, down && key in held)
        if (event.action == Action.PEDAL && channel == null) return this
        val updated = copy(history = listOf(entry) + history.take(31))
        if (event.action == Action.PEDAL) {
            val pressed = event.value >= 64
            return updated.copy(
                pedal = pressed,
                pedalPressed = pedalPressed || pressed,
                pedalChecked = pedalChecked || (!pressed && pedalPressed),
            )
        }
        val keys = if (down) held + key else held - key
        val passed = !down && key == MIDDLE_C
        // A group lasts from the first press until all keys have been released.
        val currentGroup = if (down) group + key else group
        val single = verified && keys.isEmpty() && currentGroup.size == 1
        val candidate = if (extraNotes == 2 && keys.size >= 3 && down) keys.sorted() else pendingChord
        return updated.copy(
            channel = event.channel,
            changedChannel = changedChannel && !passed,
            held = keys,
            lastNote = if (down) key else lastNote,
            verified = verified || passed,
            extraNotes = if (single) minOf(2, extraNotes + 1) else extraNotes,
            group = if (keys.isEmpty()) emptySet() else currentGroup,
            pendingChord = if (keys.isEmpty()) emptyList() else candidate,
            chord = if (keys.isEmpty() && candidate.isNotEmpty()) candidate else chord,
        )
    }
}
