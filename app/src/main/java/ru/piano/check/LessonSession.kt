package ru.piano.check

import android.content.Context
import android.media.midi.MidiDevice
import android.os.Handler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs

internal data class LessonState(
    val plan: Plan = Plan(), val playing: Boolean = false, val paused: Boolean = false,
    val beat: Int = 0, val count: Int = 0, val message: String = "",
    val awaitingSound: Boolean = false,
    val feedback: Feedback = Feedback(),
    val result: Outcome? = null, val advice: Issue? = null, val history: List<String> = emptyList(),
    val passed: Boolean = false, val success: Int = 0, val failures: Int = 0,
    val hints: Int = 0, val loop: Boolean = false, val large: Boolean = false,
    val listenBpm: Int = if (plan.listeningToMelody) plan.bpm else plan.item.target,
    val listened: Boolean = false, val seen: Int = 0, val rest:Boolean=false, val reflection:String="", val baselineSummary:String=""
) {
    val showingBeat get() = playing && count == 0 && !awaitingSound && !plan.mode.independent
    val bar get() = plan.item.barAt(beat)
    val resumePlan get() = if (paused && !plan.mode.independent) plan.copy(first=bar) else plan
    fun interrupted(reason: String) = copy(playing=false,paused=true,awaitingSound=false,count=0,message=reason,hints=0,
        beat=if (plan.mode.independent) plan.start else plan.item.startOf(bar))
    val next: Plan? get() = when {
        plan.melody != null -> nextMelodyStage()
        plan.beginner && listened -> plan.copy(mode=Mode.WAIT)
        plan.beginner && result?.ok==true && plan.mode==Mode.WAIT -> plan.copy(mode=Mode.FREE,first=1,last=4)
        plan.beginner && result?.ok==true && plan.mode==Mode.FREE -> plan.check(seen%3+1)
        plan.beginner || plan.mode==Mode.SIGHT -> null
        plan.variant!=0 -> initialPlan(plan.lesson)
        plan.lesson!=13 -> when {
            listened -> plan.copy(mode=Mode.WAIT)
            result==null -> null
            plan.mode==Mode.WAIT || plan.mode==Mode.FREE -> plan.copy(mode=Mode.BEAT)
            !result.ok && failures>=3 -> plan.copy(mode=Mode.BEAT,bpm=maxOf(40,plan.bpm-10))
            !result.ok -> null
            plan.exam -> plan.check(seen%3+1)
            plan.first!=1 || plan.last!=plan.bars || plan.hand!=plan.item.hand ->
                plan.copy(first=1,last=plan.bars,hand=plan.item.hand)
            plan.bpm<plan.item.target -> plan.copy(bpm=plan.bpm+5)
            else -> plan.check()
        }
        listened && plan.hand == Hand.LEFT -> plan.copy(hand=Hand.BOTH)
        listened -> Plan(Mode.BEAT,Hand.LEFT,bpm=plan.bpm)
        result == null -> null
        plan.mode == Mode.FREE || plan.mode == Mode.WAIT -> plan.copy(mode=Mode.BEAT)
        !result.ok && failures >= 3 -> plan.copy(bpm=maxOf(40,plan.bpm-10),mode=Mode.BEAT)
        !result.ok -> null
        plan.exam -> plan.check(seen%3+1)
        plan.hand != Hand.BOTH -> Plan(Mode.BEAT,Hand.BOTH,if(plan.first>2) 3 else 1,if(plan.first>2) 4 else 2,plan.bpm)
        plan.last <= 2 && success >= 2 -> plan.copy(first=3,last=4)
        plan.last <= 2 -> null
        plan.bpm < 60 -> Plan(Mode.BEAT,Hand.BOTH,bpm=plan.bpm+5)
        else -> examPlan
    }
}

/** All session transitions, incoming events and note-offs run on MidiController's worker. */
internal class LessonSession(
    private val context: Context, private val worker: Handler, piano: PianoSamples, private val device: () -> MidiDevice?,
    private val input: () -> Panel, private val silence: () -> Unit
) {
    private val catalog = context.getSharedPreferences("course",Context.MODE_PRIVATE)
    val currentLesson get() = catalog.getInt("current",1)
    private var lessonId = catalog.getInt("active",currentLesson)
    private fun storage(id:Int) = context.getSharedPreferences("lesson$id-v1",Context.MODE_PRIVATE)
    private var prefs = storage(lessonId)
    fun passed(id:Int) = storage(id).getBoolean("passed",false)
    fun open(id:Int) = worker.post {
        if (!s.playing && id != lessonId) {
            lessonId=id
            val edit = catalog.edit().putInt("active",id)
            if (study(id).melody == null) edit.putInt("current",id)
            edit.apply()
            prefs=storage(id)
            log=JSONArray(prefs.getString("results","[]"))
            s=restore()
        }
    }
    private var log = JSONArray(prefs.getString("results","[]"))
    private val session = UUID.randomUUID().toString()
    private val audio = LessonAudio(piano)
    private var performance: Performance? = null
    private var listeningClock: ListeningClock? = null
    private var startNs = 0L
    private var calibration = mutableListOf<Long>()
    private var samples = 0
    private var unstable = 0
    private var stampBeat = -1
    private var usedHints = false
    private fun history() = (log.length()-1 downTo 0).take(100).map {
        val row = log.getJSONObject(it)
        SimpleDateFormat("dd.MM · HH:mm",Locale.getDefault()).format(java.util.Date(row.getLong("date"))) +
            "   " + row.getString("label") + "\n" + row.getString("summary") +
            (if (row.getBoolean("ok")) "\nПолучилось" else "\n" + row.optString("advice","Повтори отрывок")) +
            (if(row.has("reflection")) "\nНа слух · " + row.getString("reflection") else "")
    }
    private fun baselineSummary():String {
        if (lessonId!=20) return ""
        for (i in 0 until log.length()) {
            val row=log.getJSONObject(i)
            if (row.optBoolean("probe")) return row.getString("summary")
        }
        return ""
    }
    private fun restore(): LessonState {
        val initial = initialPlan(lessonId)
        val listenBpm = prefs.getInt("listenBpm",initial.bpm).coerceIn(MIN_LISTEN_BPM,initial.maxListenBpm)
        val saved = initial.copy(
            mode=Mode.valueOf(prefs.getString("mode","LISTEN")!!),
            hand=Hand.valueOf(prefs.getString("hand",initial.hand.name)!!),
            first=prefs.getInt("first",1), last=prefs.getInt("last",initial.last), variant=prefs.getInt("variant",0))
        val plan = saved.copy(bpm=saved.restoredTempo(prefs.getInt("bpm",initial.bpm),listenBpm))
        return LessonState(plan,listenBpm=listenBpm,baselineSummary=baselineSummary(),seen=prefs.getInt("seen",0),beat=prefs.getInt("beat",plan.start),paused=prefs.getBoolean("paused",false),
            passed=prefs.getBoolean("passed",false),history=history(),large=prefs.getBoolean("large",false))
    }
    private val mutable = MutableStateFlow(restore())
    val state = mutable.asStateFlow()
    private var s: LessonState
        get() = mutable.value
        set(value) { mutable.value = value }

    private fun save() {
        val p = s.plan
        prefs.edit().putInt("variant",p.variant).putInt("seen",s.seen).putString("mode",p.mode.name).putString("hand",p.hand.name)
            .putInt("first",p.first).putInt("last",p.last).putInt("bpm",p.bpm)
            .apply { if (p.listeningToMelody) putInt("listenBpm",p.bpm) }
            .putBoolean("large",s.large).putInt("beat",if (p.mode.independent) p.start else p.item.startOf(s.bar))
            .putBoolean("paused",s.paused || s.playing).apply()
    }

    fun select(plan: Plan) = worker.post {
        if (!s.playing && plan.lesson==lessonId) {
            val seen = if (plan.mode==Mode.SIGHT && plan.variant!=s.plan.variant && plan.variant==s.seen%3+1) s.seen+1 else s.seen
            s = LessonState(plan,listenBpm=s.listenBpm,baselineSummary=s.baselineSummary,seen=seen,beat=plan.start,history=s.history,passed=s.passed,large=s.large,
                loop=s.loop && plan.mode == Mode.BEAT)
            save()
        }
    }
    fun reset() = worker.post {
        if (!s.playing) {
            log = JSONArray()
            prefs.edit().clear().apply()
            s = LessonState(initialPlan(lessonId))
        }
    }
    fun changeListenTempo(delta: Int) = worker.post {
        val p = s.plan
        if (!p.listeningToMelody) return@post
        val bpm = if (delta==0) p.item.target else (p.bpm+delta).coerceIn(MIN_LISTEN_BPM,p.maxListenBpm)
        if (bpm==p.bpm) return@post
        listeningClock?.setTempo(System.nanoTime(),bpm)
        s = s.copy(plan=p.copy(bpm=bpm),listenBpm=bpm)
        save()
    }

    fun toggleSize() = worker.post { s=s.copy(large=!s.large); save() }
    fun toggleLoop() = worker.post { s=s.copy(loop=!s.loop) }
    fun hint() = worker.post { if (s.plan.mode == Mode.WAIT) { usedHints=true; s=s.copy(hints=s.hints%3+1) } }
    fun start(resume: Boolean = false) = worker.post { begin(resume) }
    fun pause() = worker.post { interrupt() }
    fun finishFree() = worker.post { if (s.playing && s.plan.mode.free && !s.plan.timed) finish() }

    fun advance() = worker.post {
        val perf = performance ?: return@post
        if (perf.rest==null) return@post
        perf.advanceRest()
        if (perf.done) finish() else {
            s=s.copy(feedback=perf.feedback(0),rest=perf.rest!=null,beat=perf.cursor,message=if (input().held.isEmpty()) "" else "Отпусти все клавиши.")
            save()
        }
    }

    fun reflect(value:String) = worker.post {
        if (s.result!=null && lessonId in 18..19 && log.length()>0) {
            log.getJSONObject(log.length()-1).put("reflection",value)
            prefs.edit().putString("results",log.toString()).apply()
            s=s.copy(reflection=value,history=history())
        }
    }

    fun interrupt(reason: String = "") {
        if (!s.playing) return
        stop()
        s = s.interrupted(reason)
        save()
    }

    private val finishPreview = Runnable { finish() }

    private fun stop() {
        worker.removeCallbacks(tick)
        worker.removeCallbacks(finishPreview)
        audio.stop()
        performance = null
        listeningClock = null
    }

    private fun begin(resume: Boolean) {
        if (s.playing) return
        val p = if (resume) s.resumePlan else s.plan
        if (p.notes.isEmpty() && p.item.printed != null) {
            s=s.copy(message="Здесь пауза. Добавь соседний такт.")
            return
        }
        if (p.notes.isEmpty()) {
            s=s.copy(message="Здесь у этой руки пауза. Выбери другую руку или добавь соседний такт.")
            return
        }
        if (p.mode != Mode.LISTEN) {
            input().startProblem?.let {
                s = s.copy(message = it)
                return
            }
        }
        silence()
        try {
            audio.prepare(p,device())
            startNs = System.nanoTime()
            listeningClock = if (p.listeningToMelody) ListeningClock(p.bpm,startNs) else null
            usedHints=p.guided
            calibration.clear()
            samples = 0
            unstable = 0
            stampBeat = -1
            lastClosed = -1
            performance = Performance(p,startNs + if (p.timed) p.countIn else 0L)
            val message = if (p.mode == Mode.LISTEN) {
                if (audio.onTablet) "Пример звучит на планшете" else "Пример звучит на фортепиано"
            } else ""
            val wait = performance?.takeIf { p.mode==Mode.WAIT }
            s = s.copy(playing=true,paused=false,beat=wait?.cursor ?: p.start,rest=wait?.rest!=null,reflection="",result=null,advice=null,hints=0,
                awaitingSound=p.mode == Mode.LISTEN, feedback=Feedback(),listened=false,message=message,count=if (p.timed) 1 else 0)
            save()
            if (p.mode == Mode.LISTEN || p.timed) worker.post(tick)
        } catch (_: Exception) {
            stop()
            s=s.copy(playing=false,message="Не удалось воспроизвести звук. Проверь подключение.")
        }
    }

    private var lastClosed = -1
    private val tick = object: Runnable {
        override fun run() {
            val perf = performance ?: return
            val p = perf.plan
            val now = System.nanoTime()
            val t = listeningClock?.elapsed(now) ?: (now - perf.origin)
            var beat = p.start + (t.coerceAtLeast(0) / p.slot).toInt()
            try {
                if (p.mode == Mode.LISTEN) {
                    val audible = audio.previewBeat(p, t, now)
                    // Не оставляем сессию включённой, если аудиодрайвер перестал отдавать позицию.
                    if (t > (p.end - p.start) * p.slot + 2_000_000_000L && (audible ?: -1) < p.end) {
                        interrupt("Не удалось определить позицию звука. Запусти пример снова.")
                        return
                    }
                    if (audible == null) {
                        worker.postDelayed(this, 10)
                        return
                    }
                    beat = maxOf(s.beat, audible)
                }
                if (p.timed) {
                    val estimate = audio.estimatedStart()
                    if (estimate != null && t < -p.pulse && abs(estimate-startNs) < 500_000_000L) {
                        calibration.add(estimate)
                        perf.origin = calibration.sorted()[calibration.size/2] + p.countIn
                    }
                    if (estimate != null && t >= 0 && t / p.pulse > stampBeat) {
                        stampBeat = (t / p.pulse).toInt()
                        samples++
                        if (abs(estimate + p.countIn - perf.origin) > 50_000_000L) unstable++
                    }
                }
            } catch (_: Exception) {
                interrupt("Воспроизведение прервано. Проверь подключение.")
                return
            }
            if (beat >= p.end) {
                // Allow the last local note to decay in real time, even at a changed tempo.
                if (p.mode == Mode.LISTEN && audio.onTablet) {
                    worker.postDelayed(finishPreview, PianoSamples.RELEASE_MS.toLong())
                } else finish()
                return
            }
            val count = if (t < 0) ((t+p.countIn)/p.pulse).toInt().coerceIn(0,p.startMeter-1)+1 else 0
            val oldBar = s.bar
            if (p.timed && !p.blindCheck && t >= 400_000_000L) {
                val closed = ((t - 400_000_000L) / p.slot).toInt()
                if (closed != lastClosed) {
                    lastClosed = closed
                    s = s.copy(feedback=perf.feedback(t))
                }
            }
            if (beat != s.beat || count != s.count || s.awaitingSound) s=s.copy(beat=beat,count=count,awaitingSound=false)
            if (s.bar != oldBar) save()
            worker.postDelayed(this,10)
        }
    }

    fun accept(event: MidiEvent) {
        val perf = performance ?: return
        val p = perf.plan
        if (p.mode == Mode.LISTEN) return
        val index = perf.index
        perf.accept(event)
        if (p.blindCheck) return
        if (p.timed || p.mode==Mode.SIGHT) {
            if (event.action == Action.DOWN || (p.timed && p.lesson == 13 && event.action == Action.UP))
                s=s.copy(feedback=perf.feedback(event.timeNanos-perf.origin))
            return
        }
        if (p.mode == Mode.WAIT && perf.done) {
            finish()
            return
        }
        val oldBar = s.bar
        s=s.copy(feedback=perf.feedback(0),beat=perf.cursor,rest=perf.rest!=null,hints=if(index!=perf.index) 0 else s.hints,
            message=if (p.mode == Mode.WAIT && perf.wrong.isNotEmpty())
                "Отпусти ${perf.wrong.joinToString { noteName(it) }}" else "")
        if (s.bar != oldBar) save()
    }

    private fun finish() {
        val perf = performance ?: return
        val p = perf.plan
        if (p.timed && unstable*20 > samples) {
            interrupt(if (p.melody != null) "Щелчки нестабильны. Выбери «Разбор» без метронома."
                else "Щелчки нестабильны. Перейди в режим «По нотам» без оценки ритма.")
            return
        }
        val assessment = perf.finalAssessment()
        stop()
        if (assessment == null) {
            s=s.copy(playing=false,listened=true,message="Пример завершён",beat=s.plan.start)
            save()
            return
        }
        val result = assessment.outcome
        val activity = when {
            p.probe -> "Проба Г"
            p.melody != null -> p.stageName
            p.variant > 0 -> "${p.mode.label} №${p.variant}"
            else -> p.mode.label
        }
        val label = "$activity · ${p.hand.label} · ${p.range}" + if (p.timed) " · ${p.bpm} уд/мин" else ""
        val previous = (log.length()-1 downTo 0).map { log.getJSONObject(it) }
            .filter { it.getString("label") == label }.take(2)
        val advice = result.advice(previous.flatMap { row ->
            val list = row.getJSONArray("issues")
            (0 until list.length()).map { i ->
                val item = list.getJSONObject(i)
                Issue(item.getInt("bar"),item.getInt("priority"),item.getString("tip"))
            }
        })
        val passed = s.passed || (p.exam && result.ok)
        val row = JSONObject().put("id",UUID.randomUUID().toString()).put("session",session)
            .put("date",System.currentTimeMillis()).put("durationMs",(System.nanoTime()-startNs)/1_000_000)
            .put("probe",p.probe && p.mode==Mode.SIGHT).put("hints",usedHints).put("version",2).put("lesson",p.lesson).put("variant",p.variant).put("label",label).put("summary",result.summary)
            .put("right",result.right).put("total",result.total).put("rhythm",result.rhythm)
            .put("chords",result.chords).put("together",result.together).put("holds",JSONArray(result.holds))
            .put("ok",result.ok).put("advice",advice?.tip)
            .put("issues",JSONArray(result.issues.map {
                JSONObject().put("bar",it.bar).put("priority",it.priority).put("tip",it.tip)
            }))
        log.put(row)
        prefs.edit().putString("results",log.toString()).putBoolean("passed",passed)
            .putBoolean("paused",false).putInt("beat",s.plan.start).apply()
        s=s.copy(plan=p,baselineSummary=baselineSummary(),playing=false,feedback=assessment.feedback,result=result,history=history(),passed=passed,advice=advice,
            beat=if (advice == null) p.start else p.item.startOf(advice.bar),message="",count=0,hints=0,
            success=if(result.ok) s.success+1 else 0,failures=if(result.ok) 0 else s.failures+1)
        save()
        if (s.loop && p.mode == Mode.BEAT && s.failures < 3 && s.success < 2) begin(false)
    }
}
