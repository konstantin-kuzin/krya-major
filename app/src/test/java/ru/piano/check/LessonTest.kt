package ru.piano.check

import org.junit.Test
import org.junit.Assert.*

class LessonTest {
    private val keys = listOf(60,62,64,65)
    private val scale = keys.mapIndexed { i,k -> Tone(i,k) }
    private val pulse = 1_000_000_000L
    private fun hit(key:Int, ms:Int) = Hit(key,ms * 1_000_000L)
    private fun scaleResult(vararg hits: Hit) = evaluate(scale,hits.toList(),0,4,pulse)
    private fun event(key:Int, ms:Int, action:Action = Action.DOWN) =
        MidiEvent(action,1,key,if (action == Action.UP) 0 else 95,ms*1_000_000L,ms*1_000_000L,true)
    private val perfect = keys.mapIndexed { i,k -> hit(k,i*1000) }

    @Test fun t01() {
        val result = evaluate(scale,perfect,0,4,pulse)
        assertEquals(Outcome(4,4,4,0,0,emptyList()),result)
    }
    @Test fun t02() {
        val r = scaleResult(perfect[0], hit(74,1000),perfect[2],perfect[3])
        assertEquals(3,r.right)
        assertEquals(3,r.rhythm)
        assertTrue(r.issues.single().tip.contains("октаву"))
    }
    @Test fun t03() {
        val r = scaleResult(perfect[0],perfect[2],perfect[3])
        assertEquals(3,r.right)
        assertEquals(3,r.rhythm)
        assertEquals(1,r.issues.size)
    }
    @Test fun t04() {
        val r = evaluate(scale,perfect + hit(67,1500),0,4,pulse)
        assertEquals(5,r.total)
        assertEquals(4,r.rhythm)
    }
    @Test fun t05() {
        val r = scaleResult(perfect[0],hit(62,1150),hit(64,2151),perfect[3])
        assertEquals(4,r.right)
        assertEquals(3,r.rhythm)
        assertTrue(r.issues.single().tip.contains("позже"))
    }
    @Test fun t06() {
        fun together(ms:Int) = evaluate(score.take(2),listOf(hit(48,0),hit(60,ms)),0,4,pulse).together
        assertEquals(1,together(100))
        assertEquals(0,together(101))
    }
    @Test fun t07() {
        val p = Performance(Plan(Mode.WAIT),0,listOf(Tone(0,60),Tone(1,60)))
        p.accept(event(60,0))
        val off = MidiStream().read(byteArrayOf(0x90.toByte(),60,0),0,3,2*pulse,2*pulse).single()
        p.accept(off)
        assertEquals(1,p.index)
        p.accept(event(60,2100))
        assertTrue(p.done)
    }
    private fun perform(plan: Plan, early: Boolean = false): Outcome {
        val p = Performance(plan,0)
        plan.notes.flatMap {
            val t = it.beat*1000
            val short = early && it.key == 55
            listOfNotNull(event(it.key,t), if (short) event(64,t+100,Action.PEDAL) else null,
                event(it.key,t+if (short) 2000 else it.length*1000,Action.UP))
        }.sortedBy { it.timeNanos }.forEach(p::accept)
        return p.finish()!!
    }
    @Test fun t08() {
        val r = perform(examPlan,true)
        assertEquals(2.0,r.holds[1],0.001)
        assertEquals(17,r.right)
        assertFalse(r.ok)
        assertTrue(r.advice(emptyList())!!.tip.contains("две доли"))
    }
    @Test fun t09() {
        val p = Performance(Plan(Mode.FREE),0,scale)
        keys.forEachIndexed { i,k -> p.accept(event(k,i*1000+if(i>=2) 40000 else 0)) }
        val r = p.finish()!!
        assertEquals(4,r.right)
        assertNull(r.rhythm)
        assertTrue(r.issues.isEmpty())
    }
    @Test fun t10() {
        val p = Performance(Plan(),0)
        score.forEach { p.accept(event(it.key,it.beat*1200)) }
        assertFalse(p.hasPlayed)
        assertNull(p.finish())
    }
    @Test fun fullLesson() {
        val r = perform(examPlan)
        assertTrue(r.ok)
        assertEquals(17,r.total)
        assertEquals(17,r.right)
        assertEquals(17,r.rhythm)
        assertEquals(4,r.chords)
        assertEquals(4,r.together)
        for ((hand,count) in listOf(Hand.LEFT to 4,Hand.RIGHT to 13)) {
            val one = perform(examPlan.copy(hand=hand))
            assertEquals(count,one.right)
            assertEquals(0,one.chords)
        }
    }
    @Test fun waitRequiresChordAndNoExtraKey() {
        val p = Performance(Plan(Mode.WAIT,Hand.BOTH),0)
        p.accept(event(48,0))
        p.accept(event(67,20))
        p.accept(event(60,30))
        assertEquals(0,p.index)
        p.accept(event(67,45,Action.UP))
        assertEquals(1,p.index)
        p.accept(event(60,60,Action.UP))
        p.accept(event(62,90))
        assertEquals(2,p.index)
    }
    @Test fun freeCountsMissingTailAndRepeatedNotes() {
        val hits = listOf(hit(60,0),hit(60,50),hit(62,90))
        val r = evaluate(scale,hits,0,4,pulse,free=true)
        assertEquals(2,r.right)
        assertEquals(5,r.total)
    }

    @Test fun p04TrainingRestartsAtCurrentBarAndExamStartsOver() {
        for (mode in Mode.values()) {
            val p = examPlan.copy(mode=mode)
            val state = LessonState(p,playing=true,beat=10).interrupted("Нет связи")
            assertFalse(state.playing)
            assertTrue(state.paused)
            assertNull(state.result)
            assertTrue(state.history.isEmpty())
            assertEquals(if (mode.independent) 1 else 3,state.resumePlan.first)
        }
    }

    @Test fun successRequiresFourBassesAndNoPedal() {
        val notes = examPlan.notes
        val hits = notes.map { Hit(it.key,it.beat*pulse,(it.beat+it.length)*pulse) }
        assertFalse(evaluate(notes,hits,0,16,pulse,2).ok)
        assertFalse(evaluate(notes,hits.drop(1),0,16,pulse).ok)
        hits.first().up = 3_500_000_000L
        assertTrue(evaluate(notes,hits,0,16,pulse).ok)
        hits.first().up = 3_499_999_999L
        assertFalse(evaluate(notes,hits,0,16,pulse).ok)
    }

    @Test fun allBeginnerScoresHaveFourBarsAndThreeDistinctReadingVariants() {
        for (id in 1..4) {
            val lesson=study(id)
            assertEquals(4,lesson.scores.distinct().size)
            val keys=when(id) {
                1 -> setOf(60,64,67)
                2 -> setOf(60,62,64,65,67)
                3 -> setOf(48,52,55)
                else -> setOf(48,50,52,53,55)
            }
            lesson.scores.forEach { notes ->
                assertEquals((0..15).toList(),notes.map { it.beat })
                assertEquals(keys,notes.map { it.key }.toSet())
                assertTrue(notes.all { it.length==1 && it.finger in 1..5 })
            }
        }
    }

    @Test fun beginnerChecksIgnoreTempoAndHaveNoBassHoldRequirement() {
        for (id in 1..4) for (variant in 0..3) {
            val plan=initialPlan(id).copy(mode=if(variant==0) Mode.FREE else Mode.SIGHT,variant=variant)
            val perf=Performance(plan,0)
            for (note in plan.notes) {
                val time=note.beat*600 + if (note.beat>=8) 25000 else 0
                perf.accept(event(note.key,time))
                perf.accept(event(note.key,time+200,Action.UP))
            }
            val result=perf.finish()!!
            assertEquals(16,result.right)
            assertTrue(result.ok)
            assertTrue(result.holds.isEmpty())
            assertNull(result.rhythm)
            assertEquals(variant>0,plan.exam)
        }
    }

    @Test fun wrongOctaveAndMissingTailFailSightReading() {
        val plan=initialPlan(3).copy(mode=Mode.SIGHT,variant=1)
        val perf=Performance(plan,0)
        plan.notes.take(12).forEach { perf.accept(event(it.key+12,it.beat*500)) }
        val result=perf.finish()!!
        assertFalse(result.ok)
        assertEquals(0,result.right)
        assertEquals(16,result.total)
        assertTrue(result.issues.any { it.tip.contains("октаву") })
    }

    @Test fun waitForEachRepeatedKeyInAllFourLessons() {
        for (id in 1..4) {
            val plan=initialPlan(id).copy(mode=Mode.WAIT)
            val perf=Performance(plan,0)
            plan.notes.forEach {
                perf.accept(event(it.key,it.beat*500))
                perf.accept(event(it.key,it.beat*500+50,Action.UP))
                assertEquals(it.beat+1,perf.index)
            }
            assertTrue(perf.finish()!!.ok)
        }
    }

    @Test fun waitMarksCorrectionAndKeepsExtraPressVisible() {
        val perf = Performance(Plan(mode=Mode.WAIT),0,scale)
        perf.accept(event(61,0))
        assertEquals(mapOf(scale[0] to NoteMark.WRONG),perf.feedback(0).marks)
        perf.accept(event(61,10,Action.UP))
        perf.accept(event(60,20))
        assertEquals(mapOf(scale[0] to NoteMark.CORRECT),perf.feedback(0).marks)
        assertEquals(setOf(1),perf.feedback(0).extraBars)
    }

    @Test fun heldNoteDoesNotCountTwice() {
        val repeated = listOf(Tone(0,60),Tone(1,60))
        val perf = Performance(Plan(mode=Mode.WAIT),0,repeated)
        perf.accept(event(60,0))
        assertEquals(setOf(repeated.first()),perf.feedback(0).marks.keys)
        perf.accept(event(60,10,Action.UP))
        perf.accept(event(60,20))
        assertEquals(repeated.toSet(),perf.finalAssessment()!!.feedback.marks.keys)
    }

    @Test fun timedFeedbackWaitsForLateNotesAndDistinguishesRhythm() {
        val perf = Performance(Plan(mode=Mode.TEST,bpm=60,lesson=6),0,scale)
        perf.accept(event(60,0))
        assertEquals(mapOf(scale[0] to NoteMark.CORRECT),perf.feedback(pulse).marks)
        assertEquals(NoteMark.WRONG,perf.feedback(2*pulse).marks[scale[1]])
        perf.accept(event(64,2220))
        assertEquals(NoteMark.TIMING,perf.feedback(2220000000L).marks[scale[2]])
        assertEquals(NoteMark.WRONG,perf.finalAssessment()!!.feedback.marks[scale[3]])
    }

    @Test fun chordShowsOnlyPlayedNotesUntilWindowCloses() {
        val chord = listOf(Tone(0,60),Tone(0,64))
        val perf = Performance(Plan(mode=Mode.BEAT,lesson=17),0,chord)
        perf.accept(event(64,0))
        assertEquals(mapOf(chord[1] to NoteMark.CORRECT),perf.feedback(0).marks)
        perf.accept(event(60,50))
        assertEquals(chord.associateWith { NoteMark.CORRECT },perf.feedback(50000000).marks)
    }

    @Test fun freeAndSightReadingLeaveFutureNotesNeutral() {
        for (mode in listOf(Mode.FREE,Mode.SIGHT)) {
            val perf = Performance(Plan(mode=mode,lesson=1),0,scale)
            perf.accept(event(60,0))
            assertEquals(mapOf(scale[0] to NoteMark.CORRECT),perf.feedback(0).marks)
            perf.accept(event(61,800))
            assertEquals(NoteMark.WRONG,perf.feedback(pulse).marks[scale[1]])
            assertEquals(4,perf.finalAssessment()!!.feedback.marks.size)
        }
        assertEquals(Feedback(),Performance(Plan(),0,scale).feedback(0))
    }
}
