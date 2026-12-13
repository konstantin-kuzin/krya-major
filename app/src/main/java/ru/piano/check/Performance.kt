package ru.piano.check

/** MIDI times and the reference clock share the monotonic nanosecond time base. */
internal class Performance(val plan: Plan, var origin: Long, val notes: List<Tone> = plan.notes) {
    private val groups = notes.groupBy { it.beat }.values.toList()
    private val hits = mutableListOf<Hit>()
    private val held = mutableMapOf<Int,Hit>()
    private val mistakes = mutableListOf<Issue>()
    private var path = emptyList<Pair<Int?, List<Hit>>>()
    private var pedalBar: Int? = null
    var index = 0
        private set
    val current get() = groups.getOrNull(index).orEmpty()
    private val rests = if (plan.mode==Mode.WAIT) plan.pauses().toMutableList() else mutableListOf()
    val rest get() = rests.firstOrNull()?.takeIf { it < (current.firstOrNull()?.beat ?: plan.end) }
    val cursor get() = rest ?: current.firstOrNull()?.beat ?: plan.end-1
    val done get() = index == groups.size && rest==null
    fun advanceRest() {
        if (rest!=null && held.isEmpty()) rests.removeAt(0)
    }
    val hasPlayed get() = hits.isNotEmpty()
    val wrong get() = held.keys - allowed()
    private fun allowed(): Set<Int> {
        val q = current.firstOrNull()?.beat ?: return emptySet()
        return notes.filter { q in it.beat until (it.beat + it.length) }.map { it.key }.toSet()
    }

    fun accept(e: MidiEvent) {
        if (plan.mode == Mode.LISTEN) return
        val t = e.timeNanos - origin
        if (t < (if (plan.timed) -400_000_000L else 0L) || t >= (plan.end - plan.start) * plan.slot && plan.timed) return
        if (e.action == Action.PEDAL) {
            if (e.value >= 64 && pedalBar == null) pedalBar = plan.item.barAt(plan.start + (t / plan.slot).toInt())
            return
        }
        val prev = held.remove(e.number)
        prev?.up = t
        if (e.action == Action.DOWN) {
            prev?.broken = true
            val hit = Hit(e.number,t)
            held[e.number] = hit
            hits += hit
            if (plan.mode.free && !plan.timed) {
                path = align(groups,hits,true)
                index = path.count { it.first != null }
            }
            if (rest!=null) mistakes += Issue(plan.item.barAt(cursor),0,"Во время паузы не нажимай клавиши.")
            else if (plan.mode == Mode.WAIT && !done && e.number !in allowed())
                mistakes += Issue(current.first().bar,0,"Лишняя нота ${noteName(e.number)}. Проверь положение руки.")
        }
        if (plan.mode == Mode.WAIT && !done && rest==null && wrong.isEmpty() &&
            current.all { held[it.key] != null && consumed.none { old -> old === held[it.key] } }) {
            current.forEach { consumed.add(held.getValue(it.key)) }
            index++
        }
    }

    private val consumed = mutableListOf<Hit>()
    fun feedback(elapsed: Long): Feedback = when (plan.mode) {
        Mode.LISTEN -> Feedback()
        Mode.WAIT -> {
            val marks = groups.take(index).flatten().associateWith { NoteMark.CORRECT }.toMutableMap()
            // The previous note may still be held while the cursor has already moved.
            val stray = wrong.any { key -> consumed.none { it === held[key] } }
            if (rest == null) for (tone in current) {
                val hit = held[tone.key]
                if (hit != null && consumed.none { it === hit }) marks[tone] = NoteMark.CORRECT
                else if (stray) marks[tone] = NoteMark.WRONG
            }
            Feedback(marks,mistakes.map { it.bar }.toSet())
        }
        else -> grade(elapsed).feedback
    }

    private fun grade(elapsed: Long?) = assess(notes,hits,plan.start,plan.end,plan.pulse,pedalBar,
        !plan.timed,plan.lesson,elapsed,path.takeIf { !plan.timed && elapsed != null })

    fun finish() = finalAssessment()?.outcome

    fun finalAssessment(): Assessment? = when (plan.mode) {
        Mode.LISTEN -> null
        Mode.WAIT -> if (done) Assessment(
            Outcome(notes.size,notes.size + mistakes.size,null,0,0,mistakes),feedback(0)
        ) else null
        else -> grade(null)
    }
}
