package ru.piano.check

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class TrainerTest {
    private fun event(key:Int,time:Long,v:Int=64,action:Action=Action.DOWN) =
        MidiEvent(action,1,key,v,time,time,true)

    @Test fun answerNamesOnlyAppearWhenReviewingPitchExercises() {
        val named = setOf(Drill.REPEAT, Drill.HIGH, Drill.FIND, Drill.ECHO, Drill.MAJOR,
            Drill.CARDS, Drill.MEMORY, Drill.FADE, Drill.AHEAD, Drill.MOVE)
        for (kind in Drill.values()) {
            val task = exercise(kind, 2, Random(0), listOf(4))
            for (stage in Stage.values()) {
                val labels = Training(task, stage).answerLabels()
                val revealed = stage == Stage.RESULT || stage == Stage.REPLAY
                val beats = if (revealed && kind in named) task.notes.map { it.beat }.toSet() else emptySet()
                assertEquals("$kind $stage", beats, labels.keys)
            }
        }
    }

    @Test fun namesFollowTheCorrectScoreAfterAMistake() {
        val task = exercise(Drill.FIND, 1, Random(0))
        val answer = Training(task, Stage.RESULT, choice = (task.answer + 1) % task.choices.size)
        val label = answer.answerLabels()[task.answer]
        assertEquals(noteName(task.notes[task.answer].key), label)
        assertNotEquals(noteName(task.example[task.answer].key), label)
    }

    @Test fun chordsShareOneCaptionAndBassRetainsItsOctave() {
        val minor = Exercise(Drill.MAJOR, 0, listOf(60, 63, 67).map { Tone(0, it) })
        assertEquals(mapOf(0 to "До4 · Ми♭4 · Соль4"), Training(minor, Stage.RESULT).answerLabels())
        val bass = Exercise(Drill.CARDS, 1, listOf(Tone(0, 48)))
        assertEquals(mapOf(0 to "До3"), Training(bass, Stage.REPLAY).answerLabels())
    }

    @Test fun allLevelsCanBeCompleted() {
        for(kind in Drill.values()) for(level in 0..2) repeat(12) { seed ->
            val t=exercise(kind,level,Random(seed),listOf(1,1,2))
            val tag="$kind $level $seed"
            assertTrue(tag,t.notes.isNotEmpty())
            assertTrue(tag,(t.example+t.notes+t.backing).all { it.beat>=0 && it.beat+it.length<=t.beats })
            if(t.choices.isNotEmpty()) assertTrue(tag,t.answer in t.choices.indices)
            if(kind==Drill.HIGH) return@repeat
            val a=Attempt(if(kind==Drill.FIND) t.copy(notes=listOf(t.notes[t.answer])) else t,0)
            var v=AttemptView()
            val notes=if(kind==Drill.FIND) listOf(t.notes[t.answer]) else t.notes
            val events=notes.flatMap { n ->
                val velocity=when(kind) {
                    Drill.BALANCE -> if(n.bass) 40 else 85
                    Drill.LOUD -> 45+whiteKeys.indexOf(n.key)*8
                    else -> 64
                }
                listOf(event(n.key,n.beat*t.pulse,velocity),
                    event(n.key,(n.beat+n.length)*t.pulse-25000000L,0,Action.UP))
            }
            for(e in events.sortedBy { it.timeNanos }) a.accept(e)?.let { v=it }
            if(kind.timed) v=a.timed()
            assertTrue("$tag $v",v.complete && v.correct)
        }
    }

    @Test fun timedOmissionsAreNotAccepted() {
        Drill.values().filter { it.timed }.forEach {
            val t=exercise(it,0,pattern=listOf(4))
            assertFalse(it.title,Attempt(t,0).timed().correct)
        }
    }

    @Test fun timingAndTouchAreChecked() {
        val chord=Attempt(exercise(Drill.CHORD,0),0)
        chord.accept(event(60,0))
        chord.accept(event(64,100000000))
        assertFalse(chord.accept(event(67,240000000))!!.correct)
        val loud=exercise(Drill.LOUD,0)
        val a=Attempt(loud,0)
        assertFalse(loud.notes.map { a.accept(event(it.key,it.beat*loud.pulse)) }.last()!!.correct)
        val start=Attempt(exercise(Drill.START,0),0)
        start.accept(event(66,240000000))
        assertFalse(start.timed().correct)
    }

    @Test fun gapAndSilentBeats() {
        for(i in 0..2) {
            val gap=exercise(Drill.GAP,i)
            assertEquals(4,gap.notes.size)
            assertEquals(gap.example,(gap.notes+gap.backing).sortedBy { it.beat })
            val silent=exercise(Drill.SILENT,i)
            assertEquals(8,silent.silent.first)
            assertEquals(silent.beats-5,silent.silent.last)
        }
    }

    @Test fun composerRecordsOwnNotesAndRejectsStrays() {
        val t=exercise(Drill.CREATE,0)
        val a=Attempt(t,0)
        val keys=listOf(67,65,64,62)
        keys.forEachIndexed { i,key -> a.accept(event(key,i*t.pulse)) }
        assertEquals(keys,a.timed().recording.map { it.key })
        a.accept(event(80,3*t.pulse))
        assertFalse(a.timed().correct)
    }
}
