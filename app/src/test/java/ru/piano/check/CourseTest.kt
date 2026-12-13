package ru.piano.check

import org.junit.Assert.*
import org.junit.Test

class CourseTest {
    private fun play(plan: Plan): Outcome {
        val perf = Performance(plan,0)
        val events = plan.notes.flatMap { tone ->
            val start = (tone.beat-plan.start)*plan.slot
            val stop = start + tone.length * plan.slot - 1_000_000L
            listOf(MidiEvent(Action.DOWN,1,tone.key,90,start,start,true),
                MidiEvent(Action.UP,1,tone.key,0,stop,stop,true))
        }.sortedBy { it.timeNanos }
        for (event in events) {
            if (event.action == Action.DOWN) while(perf.rest!=null) {
                val previous = perf.rest
                perf.advanceRest()
                assertNotEquals(previous,perf.rest)
            }
            perf.accept(event)
        }
        while(perf.rest!=null) perf.advanceRest()
        return requireNotNull(perf.finish()) { plan.toString() }
    }

    @Test fun everyMelodyCanBeLearnedAndChecked() {
        assertEquals((101..135).toList(),melodies.map { it.id }.sorted())
        assertEquals(listOf(134, 135), melodySections.getValue("Николаев").map { it.id })
        assertEquals((course+melodies).size,(course+melodies).distinctBy { it.id }.size)
        for (song in melodies) {
            val p = initialPlan(song.id)
            assertEquals(song,p.item)
            assertEquals(p.material,p.notes)
            if (song.printed == null) {
                assertEquals(Hand.RIGHT,p.hand)
                assertEquals(p.end, p.notes.sumOf { it.length })
                assertTrue(p.notes.all { it.key in PianoKeys.whites && !it.bass })
                assertTrue(p.notes.filter { it.key !in 60..67 }.all { it in song.fingering })
            } else {
                assertEquals(Hand.BOTH, p.hand)
                assertTrue(p.notes.any { it.bass })
                val range = when (song.id) {
                    128 -> 48..86
                    134 -> 50..86
                    else -> 31..84
                }
                assertTrue(p.notes.all { it.key in range })
            }
            val stages = p.melodyStages()
            assertEquals(listOf(Mode.LISTEN,Mode.WAIT,Mode.BEAT,Mode.BEAT,Mode.TEST),stages.map { it.mode })
            assertEquals(listOf(true,true,true,false,false),stages.map { it.guided })
            assertTrue(stages[2].bpm < stages[3].bpm)
            assertEquals(stages[3].bpm, stages.last().bpm)
            assertEquals(listOf(stages.last()),stages.filter { it.exam })
            assertEquals(listOf(stages.last()),stages.filter { it.blindCheck })
            assertEquals(stages[1],LessonState(p,listened=true).next)
            for (i in 1..stages.lastIndex) {
                val stage = stages[i]
                val result = play(stage)
                assertTrue(result.ok)
                assertEquals(stage.notes.size,result.right)
                assertEquals(if(stage.timed) result.right else null,result.rhythm)
                assertEquals(stages.getOrNull(i+1),LessonState(stage,result=result).next)
                assertNull(LessonState(stage,result=result.copy(right=0)).next)
            }
        }
    }

    @Test fun listeningTempoIsIndependentFromPracticeAndCheck() {
        for (song in melodies) {
            val p = initialPlan(song.id)
            assertEquals(song.target,p.bpm)
            assertEquals(song.target,p.restoredTempo(50,p.bpm))
            for (tempo in MIN_LISTEN_BPM..p.maxListenBpm step LISTEN_STEP) {
                val custom = p.copy(bpm=tempo)
                assertEquals(tempo,p.restoredTempo(50,tempo))
                val stages = custom.melodyStages()
                assertEquals(custom,stages.first())
                assertEquals(listOf(tempo,50,50,song.target,song.target),stages.map { it.bpm })
                assertEquals(stages[1],LessonState(custom,listened=true).next)
                for (other in stages.drop(1)) {
                    assertEquals(other.bpm,other.restoredTempo(other.bpm,tempo))
                    assertEquals(custom,other.melodyStages(tempo).first())
                }
            }
        }
        assertEquals(65,initialPlan(1).restoredTempo(65,100))
    }

    @Test fun liveTempoChangesPreservePositionIncludingPartOfABeat() {
        val clock = ListeningClock(80,1_000_000_000L)
        val change = 1_375_000_000L
        assertEquals(375_000_000L,clock.elapsed(change))
        clock.setTempo(change,40)
        assertEquals(375_000_000L,clock.elapsed(change))
        assertEquals(750_000_000L,clock.elapsed(change+750_000_000L))
        clock.setTempo(change+750_000_000L,120)
        assertEquals(1_500_000_000L,clock.elapsed(change+1_250_000_000L))
    }

    @Test fun aMelodyCanCrossMiddleCWithoutChangingHands() {
        val p = initialPlan(109)
        assertEquals(listOf(59,59,59,57),p.notes.takeLast(4).map { it.key })
        assertEquals(Hand.RIGHT,p.notation().notes.last().staff)
        assertTrue("Ля3" in p.noteGuide(p.end-1))
        assertTrue("До5" in initialPlan(116).noteGuide(4))
        assertEquals(72,initialPlan(116).notation().notes[4].key)
        assertTrue(Tone(0,57).bass)
        assertTrue(Tone(0,60).copy(key=48).bass)
    }

    @Test fun castleWaltzKeepsTheEasyPhraseInsideTheLongerArrangement() {
        val easy = initialPlan(122)
        val longer = initialPlan(123)
        assertEquals(4,easy.bars)
        assertEquals(12,longer.bars)
        assertTrue(easy.bpm < longer.bpm)
        assertEquals(52,easy.notation().notes.first().key)
        assertEquals(55,longer.notation().notes.last { it.bar==4 }.key)
        val middle = longer.copy(first=5,last=8)
        assertEquals(easy.notes.map { Triple(it.key,it.beat*2,it.length*2) },
            middle.notes.map { Triple(it.key,it.beat-middle.start,it.length) })
        assertTrue("полдоли" in longer.noteGuide(0))
        for (phrase in listOf(easy,middle)) {
            assertTrue("3 доли" in phrase.noteGuide(phrase.end-1))
            assertTrue("Ми3" in phrase.noteGuide(phrase.start))
        }
    }

    @Test fun melodyRhythmAndCountInMatchTheNotation() {
        for (song in melodies) {
            val p = initialPlan(song.id).check()
            val meter = when (song.id) {
                134 -> 2
                115,122,123,128,130,131,133,135 -> 3
                else -> 4
            }
            assertEquals(if (song.id == 135) 5*p.pulse/2 else meter*p.pulse, p.countIn)
            assertTrue(mapOf(2 to "двух", 3 to "трёх", 4 to "четырёх").getValue(meter) in p.modeDescription())
            val quarters = when (song.id) {
                128 -> 67 * 3 + 17 * 4
                134 -> 1 + 12 * 2
                135 -> 22 * 3
                else -> meter * p.bars
            }
            assertTrue(p.pulse*quarters - p.slot*p.end in 0L..p.end.toLong())
        }
        val riff = initialPlan(112)
        assertTrue("полторы" in riff.noteGuide(0))
        assertTrue("Держи" in riff.noteGuide(2))
        assertTrue("полдоли" in riff.noteGuide(3))
    }

    @Test fun noteHelpUsesTheActualBarAndDuration() {
        for (song in melodies) {
            val p = initialPlan(song.id)
            p.melody?.fingers?.let { assertEquals(p.notes.size,it.count { c -> c in '1'..'5' }) }
            for (bar in 1..p.bars) {
                val part = p.melodyStages()[1].copy(first=bar,last=bar)
                for (i in part.start until part.end) {
                    if (song.printed != null) {
                        val active = part.notes.filter { i in it.beat until (it.beat + it.length) }
                        if (active.isEmpty()) assertTrue("Пауза" in part.noteGuide(i))
                        active.forEach { n ->
                            val head = song.printed.bars[bar - 1].heads.first { it.key == n.key && it.offset == n.beat - part.start }
                            assertTrue(head.label in part.noteGuide(i))
                        }
                        continue
                    }
                    val n = part.notes.single { i in it.beat until (it.beat+it.length) }
                    assertTrue(noteName(n.key) in part.noteGuide(i))
                    assertTrue(Regex("палец [1-5]").containsMatchIn(part.noteGuide(i)))
                }
                assertEquals(p.copy(mode=Mode.WAIT,bpm=SLOW_TEMPO),LessonState(part,result=play(part)).next)
                assertEquals(p.check(),part.melodyStages().last())
                assertFalse(part.copy(mode=Mode.TEST,bpm=p.item.target).exam)
            }
        }
        assertTrue("полдоли" in initialPlan(101).noteGuide(16))
        assertTrue("ещё раз" in initialPlan(103).noteGuide(1))
        assertTrue("палец 5" in initialPlan(105).noteGuide(4))
    }

    @Test fun potterIncludesBothPagesAndKeepsTheOriginalMeterChange() {
        val p = initialPlan(128)
        val score = requireNotNull(p.item.printed)
        assertEquals(84, p.bars)
        assertEquals(150, p.bpm)
        assertEquals(107_600_000_000L, p.end * p.slot)
        assertEquals(342, score.bars.sumOf { it.heads.size })
        assertEquals(341, p.notes.size)
        assertEquals(listOf(33, 67), (1..84).filter { b -> p.notes.none { it.bar == b } })
        assertEquals(36, p.notes.first { it.bass }.bar)
        assertEquals(listOf(71,76,79,78,76,83), p.notes.take(6).map { it.key })
        assertEquals(listOf(4,6,9,10,12,16), p.notes.take(6).map { it.beat })
        assertEquals(listOf(62,67,71,86,85), p.notes.filter { it.bar == 46 }.map { it.key })
        assertEquals(listOf(57,69), p.notes.takeLast(2).map { it.key })
        assertTrue(p.notes.takeLast(2).all { it.bar == 84 && p.short(it) })
        assertEquals(6, p.notes.single { it.bar == 44 && it.key == 76 }.length)
        assertEquals(listOf(0), p.copy(last = 1).pauses())
        assertEquals(listOf(p.item.startOf(70) + 2), p.copy(first = 70, last = 70).pauses())
        assertTrue("Си♭4" in p.noteGuide(p.item.startOf(15)))
        assertTrue("До♭5" in p.noteGuide(p.item.startOf(46)))
        assertEquals(402, p.item.startOf(68))
        assertEquals(67, p.item.barAt(401))
        assertEquals(68, p.item.barAt(402))
        assertEquals(84, p.item.barAt(537))
        for (bar in 1..84) {
            val part = p.copy(first = bar, last = bar)
            val meter = if (bar < 68) 3 else 4
            assertEquals(meter * 2, part.end - part.start)
            assertEquals(meter * p.pulse, part.countIn)
            assertTrue(part.notes.all { it.beat >= part.start && it.beat + it.length <= part.end })
            assertTrue((part.start until part.end).all { p.item.barAt(it) == bar })
            val paused = LessonState(p, playing = true, beat = part.end - 1).interrupted("")
            assertEquals(part.start, paused.resumePlan.start)
        }
        for (zoom in listOf(false, true)) for (narrow in listOf(false, true))
            assertEquals((1..84).toList(), score.pages(zoom, if (narrow) 400 else 1000).flatMap { it.toList() })
        val fast = p.copy(mode = Mode.BEAT, first = 68, last = 84)
        assertTrue("четырёх" in fast.modeDescription())
        assertTrue(play(fast).ok)
        val issue = evaluate(fast.notes, emptyList(), fast.start, fast.end, fast.pulse, lesson = 128)
        assertEquals(68, issue.issues.first().bar)
        assertEquals(84, issue.issues.last().bar)
    }

    @Test fun potterKeysAreReachableAndCanSound() {
        val keys = PianoKeys.forScore(requireNotNull(initialPlan(128).item.printed))
        val reachable = keys.whites.indices.flatMap { i ->
            listOf(i + .5f, i + 1f).mapNotNull { keys.hit(it, .25f)?.first }
        }.toSet()
        assertEquals((48..86).toSet(), reachable)
        val piano = PianoSamples { java.io.File("src/main/assets", it).inputStream() }
        for (key in initialPlan(128).notes.map { it.key }.distinct()) {
            assertTrue(key in reachable)
            val output = ShortArray(24000)
            piano.mix(output, 0, 4800, key, 78)
            assertTrue("MIDI $key", output.any { it.toInt() != 0 })
        }
    }

    @Test fun melodyCheckRejectsWrongNotesOrAnInaccuratePulse() {
        val p = initialPlan(103).check()
        fun result(pitch:Int, delay:Long) = evaluate(p.notes,
            p.notes.map { Hit(it.key+pitch,it.beat*p.slot+delay) },0,p.end,p.pulse,lesson=p.lesson)
        assertFalse(result(1,0).ok)
        val late = result(0,200_000_000L)
        assertFalse(late.ok)
        assertEquals(p.notes.size,late.right)
        assertEquals(0,late.rhythm)
        assertNotNull(late.advice(emptyList()))
    }

    @Test fun allEightyScoresHaveValidRhythmsAndRanges() {
        assertEquals((1..20).toList(),course.map { it.id })
        for (item in course) {
            assertEquals(4,item.scores.distinct().size)
            assertEquals(if(item.id in listOf(10,15,19,20)) 8 else 4,item.bars)
            item.scores.forEachIndexed { v,notes ->
                val bars=if(v==0) item.bars else 4
                assertEquals((1..bars).toSet(),notes.map { it.bar }.toSet())
                for(n in notes) {
                    assertTrue(n.key in 48..55 || n.key in 60..67)
                    assertTrue(n.beat+n.length <= n.bar*item.width)
                    if(n.length<item.units) assertTrue(notes.any { it.beat==(n.beat xor 1) && it.length==1 })
                    assertFalse(notes.any { it!==n && it.key==n.key && it.beat in n.beat until n.beat+n.length })
                }
            }
        }
    }

    @Test fun playEveryStudyAndReadingAtTargetTempo() {
        for(id in 1..20) for(v in 0..3) {
            val p=if(id<=4 && v==0) initialPlan(id).copy(mode=Mode.FREE) else initialPlan(id).check(v)
            val r=play(p)
            assertTrue("$p $r",r.ok)
            assertEquals(p.notes.size,r.right)
            assertTrue(r.issues.isEmpty())
            if(id<=4) assertNull(r.rhythm) else assertEquals(r.right,r.rhythm)
            assertEquals(r.chords,r.together)
        }
    }

    @Test fun separateHandsAndWaitMode() {
        for(id in 1..20) {
            val base=initialPlan(id)
            for(hand in if(base.single) listOf(base.hand) else Hand.values().toList()) {
                val p=base.copy(hand=hand,mode=Mode.WAIT)
                assertTrue(play(p).ok)
                if(!p.beginner) assertTrue(play(p.copy(mode=Mode.BEAT)).ok)
            }
        }
    }

    @Test fun countsAndTargetTempo() {
        for(id in 5..20) {
            val p=initialPlan(id).check()
            assertTrue(p.exam)
            assertEquals(if(id in listOf(9,11,12,14,17)) 50 else 60,p.bpm)
            assertEquals(p.pulse * if(id==16 || id==19) 3 else 4,p.countIn)
            assertEquals(p.countIn*p.last,p.slot*p.end)
        }
        assertEquals(50,initialPlan(20).check(1).bpm)
        assertEquals(4,initialPlan(20).check(1).last)
    }

    @Test fun restsDoNotAbsorbEarlyNotes() {
        val p=initialPlan(8).check()
        val r=evaluate(p.notes,listOf(Hit(64,2_800_000_000)),0,p.end,p.pulse,lesson=8)
        assertEquals(0,r.right)
        assertEquals(p.notes.size+1,r.total)
        val late=evaluate(p.notes,listOf(Hit(64,2_850_000_000)),0,p.end,p.pulse,lesson=8)
        assertEquals(1,late.right)
    }

    @Test fun lessonSevenTracksWithoutPenalizingLength() {
        val p=initialPlan(7).check()
        val r=evaluate(p.notes,p.notes.map { Hit(it.key,it.beat*p.slot,it.beat*p.slot+p.slot) },0,p.end,p.pulse,lesson=7)
        assertTrue(r.ok)
        assertEquals(List(p.notes.size){1.0},r.holds)
    }

    @Test fun threeNoteChordsNeedMiddleVoice() {
        val p=initialPlan(17).check()
        assertTrue(p.groups.all { it.size==3 })
        val hits=p.groups.flatMap { it.sortedBy { n->n.key }.filterIndexed { i,_->i!=1 } }.map { Hit(it.key,it.beat*p.slot) }
        val r=evaluate(p.notes,hits,0,p.end,p.pulse,lesson=17)
        assertFalse(r.ok)
        assertEquals(0,r.together)
    }

    @Test fun articulationAndDynamicsUseSameNotes() {
        val p=initialPlan(18)
        assertEquals(p.notes.take(8).map { it.key },p.notes.drop(8).map { it.key })
        assertFalse(p.short(p.notes.first()))
        assertTrue(p.short(p.notes.last()))
        val d=initialPlan(19)
        assertTrue(d.velocity(d.notes.last())>d.velocity(d.notes.first()))
    }

    @Test fun baselineIsSeparateAndDoesNotPassTheCourse() {
        val p=initialPlan(20).check(4)
        assertTrue(p.probe)
        assertFalse(p.exam)
        assertEquals(50,p.bpm)
        assertFalse(p.material in study(20).scores)
        assertTrue(play(p).ok)
    }

    @Test fun modeHelpOnlyMentionsFinishWhenButtonIsAvailable() {
        for (id in 1..20) {
            val base=initialPlan(id)
            val modes=Mode.values().map { base.copy(mode=it) } + base.check(1)
            for (p in modes) {
                assertEquals(p.mode.free && !p.timed, "Завершить" in p.modeDescription())
            }
        }
        assertTrue("сравним" in initialPlan(20).check(4).modeDescription())
    }
}
