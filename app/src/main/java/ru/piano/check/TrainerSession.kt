package ru.piano.check

import android.content.Context
import android.os.Handler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

internal enum class Stage { READY, SAMPLE, CHOOSE, STUDY, COUNT, PLAY, RESULT, REPLAY }

internal data class Training(
    val task:Exercise?=null, val stage:Stage=Stage.READY,
    val view:AttemptView=AttemptView(), val beat:Int=0,
    val notice:String="", val pattern:List<Int> = emptyList(),
    val choice:Int?=null, val seconds:Int=0
) {
    val busy get() = stage in listOf(Stage.PLAY,Stage.COUNT,Stage.STUDY,Stage.REPLAY,Stage.SAMPLE)
    val reviewing get() = stage == Stage.RESULT || stage == Stage.REPLAY

    fun answerLabels(): Map<Int, String> {
        val exercise = task ?: return emptyMap()
        if (!reviewing) return emptyMap()
        when (exercise.kind) {
            Drill.REPEAT, Drill.HIGH, Drill.FIND, Drill.ECHO, Drill.MAJOR,
            Drill.CARDS, Drill.MEMORY, Drill.FADE, Drill.AHEAD, Drill.MOVE -> Unit
            else -> return emptyMap()
        }
        // Use the written answer, even when the example intentionally sounds different.
        return exercise.groups.associate { group ->
            group.first().beat to group.joinToString(" · ") {
                if (it.key == 63) "Ми♭4" else noteName(it.key)
            }
        }
    }
}

internal class TrainerSession(private val context:Context, private val worker:Handler, piano:PianoSamples, private val input:()->Panel) {
    private val prefs=context.getSharedPreferences("trainers-v1",Context.MODE_PRIVATE)
    private val mutable=MutableStateFlow(Training())
    val state=mutable.asStateFlow()
    private var s:Training
        get()=mutable.value
        set(value) { mutable.value=value }
    private val audio=LessonAudio(piano)
    private var origin=0L
    private var attempt:Attempt?=null
    private var demo=false
    private var lastClosed=-1
    fun best(kind:Drill) = prefs.getInt("best-${kind.name}",0)
    fun stats(kind:Drill) = prefs.getInt("wins-${kind.name}",0) to prefs.getInt("tries-${kind.name}",0)
    fun recommend():Drill {
        val counts=mutableMapOf<Drill,Int>()
        for(id in 1..20) {
            val log=runCatching { JSONArray(context.getSharedPreferences("lesson$id-v1",0).getString("results","[]")) }.getOrNull() ?: continue
            for(i in maxOf(0,log.length()-3) until log.length()) {
                val issues=log.optJSONObject(i)?.optJSONArray("issues") ?: continue
                for(j in 0 until issues.length()) {
                    val drill=when(issues.optJSONObject(j)?.optInt("priority")) {
                        1 -> Drill.CHORD
                        2 -> Drill.HANDS
                        3 -> Drill.RHYTHM
                        else -> Drill.CARDS
                    }
                    counts[drill]=(counts[drill] ?: 0)+1
                }
            }
        }
        return counts.maxByOrNull { it.value }?.key ?: Drill.values().minBy { stats(it).second }
    }

    fun open(k:Drill,level:Int=0) = worker.post {
        stop()
        s=Training(exercise(k,level))
    }
    fun close() = worker.post { stop();s=Training() }
    fun pause()=worker.post { interrupt() }
    fun interrupt() {
        if(s.busy) {
            stop()
            s=s.copy(stage=if(s.stage==Stage.REPLAY) Stage.RESULT else Stage.READY,notice="Остановлено. Можно начать снова.")
        }
    }
    private fun stop() {
        worker.removeCallbacks(tick)
        worker.removeCallbacks(finishSample)
        attempt=null
        audio.stop()
    }
    fun build(length:Int)=worker.post {
        val t=s.task ?: return@post
        if(t.kind!=Drill.BUILD || s.busy) return@post
        val pattern=if(length==0) s.pattern.dropLast(if(s.pattern.isEmpty()) 0 else 1) else s.pattern+length
        if(pattern.sum()<=4) s=Training(exercise(t.kind,t.level,pattern=pattern),pattern=pattern)
    }
    private fun ready():Boolean {
        val problem = input().startProblem ?: return true
        s=s.copy(notice=problem)
        return false
    }
    fun start(exampleOnly:Boolean=false,replay:Boolean=false)=worker.post {
        val t=s.task ?: return@post
        if(s.busy || t.notes.isEmpty() || t.kind==Drill.BUILD && s.pattern.sum()!=4) return@post
        if(!exampleOnly && !replay && t.kind!=Drill.HIGH && !ready()) return@post
        stop()
        demo=exampleOnly
        val sample=replay || exampleOnly || t.kind.byEar
        if(replay || exampleOnly && s.stage==Stage.RESULT) {
            s=s.copy(stage=Stage.REPLAY,notice="",beat=-1)
        } else s=s.copy(stage=Stage.READY,view=AttemptView(),notice="",choice=null,beat=0)
        when {
            sample -> {
                if(s.stage!=Stage.REPLAY) s=s.copy(stage=Stage.SAMPLE,beat=-1)
                val notes=if(replay) s.view.recording+t.backing else t.example+t.backing.filterNot { it in t.example }
                play(t,notes,false)
            }
            t.kind in listOf(Drill.MEMORY,Drill.AHEAD) -> {
                val seconds=if(t.kind==Drill.AHEAD) 3 else 6-t.level
                s=s.copy(stage=Stage.STUDY,seconds=seconds)
                origin=System.nanoTime()+seconds*1_000_000_000L
                worker.post(tick)
            }
            else -> begin(t)
        }
    }
    fun choose(index:Int)=worker.post {
        val t=s.task ?: return@post
        if(s.stage!=Stage.CHOOSE || index !in t.choices.indices) return@post
        if(index!=t.answer || t.kind==Drill.HIGH) {
            s=s.copy(choice=index)
            finish(AttemptView(complete=true,correct=index==t.answer,
                message=if(index==t.answer) "Верно!" else "Верный ответ — ${t.choices[t.answer]}."))
        } else if(ready()) {
            s=s.copy(choice=index)
            begin(t)
        }
    }
    private fun play(t:Exercise,notes:List<Tone>,timed:Boolean) {
        val count=if(timed) 4 else 0
        try {
            audio.train(t,notes,timed,count)
            origin=System.nanoTime()+count*t.pulse
            lastClosed=-1
            if(timed) s=s.copy(stage=Stage.COUNT,beat=-4)
            worker.post(tick)
        } catch (_:Exception) {
            interrupt()
            s=s.copy(notice="Не получилось включить звук. Попробуй ещё раз.")
        }
    }
    private fun begin(t:Exercise) {
        if(!ready()) { s=s.copy(stage=Stage.READY);return }
        if(t.kind.timed) play(t,t.backing,true)
        else {
            s=s.copy(stage=Stage.PLAY,beat=0,notice="")
            val target=if(t.kind==Drill.FIND) t.copy(notes=listOf(t.notes[t.answer])) else t
            attempt=Attempt(target,System.nanoTime())
        }
    }
    private val finishSample = Runnable {
        val t = s.task ?: return@Runnable
        audio.stop()
        when {
            s.stage == Stage.REPLAY -> s = s.copy(stage = Stage.RESULT)
            demo -> s = s.copy(stage = Stage.READY)
            t.choices.isNotEmpty() -> s = s.copy(stage = Stage.CHOOSE)
            else -> begin(t)
        }
    }

    private val tick=object:Runnable {
        override fun run() {
            val t=s.task ?: return
            val now=System.nanoTime()
            if(s.stage==Stage.COUNT && attempt==null) {
                val estimate=runCatching { audio.estimatedStart() }.getOrNull()
                if(estimate!=null && kotlin.math.abs(estimate+4*t.pulse-origin)<500_000_000)
                    origin=estimate+4*t.pulse
                if(now>=origin-t.pulse) attempt=Attempt(t,origin)
            }
            val preview = s.stage == Stage.SAMPLE || s.stage == Stage.REPLAY
            val elapsed = if (preview) runCatching { audio.playedNanos() }.getOrDefault(0L) else now - origin
            if (preview && now - origin > t.beats * t.pulse + 2_000_000_000L && elapsed < t.beats * t.pulse) {
                interrupt()
                return
            }
            val q = if (preview && elapsed <= 0L) -1 else Math.floorDiv(elapsed,t.pulse).toInt().coerceAtLeast(-4)
            when(s.stage) {
                Stage.STUDY -> {
                    if(elapsed>=0) { begin(t);return }
                    val left=((-elapsed+999999999L)/1000000000L).toInt()
                    if(left!=s.seconds) s=s.copy(seconds=left)
                }
                Stage.REPLAY,Stage.SAMPLE -> {
                    if (q >= t.beats) {
                        val tail = t.beats * t.pulse + PianoSamples.RELEASE_MS * 1_000_000L - elapsed
                        worker.postDelayed(finishSample, (tail.coerceAtLeast(0) + 999_999L) / 1_000_000L)
                        return
                    }
                    if(q > s.beat) s=s.copy(beat=q)
                }
                Stage.COUNT,Stage.PLAY -> {
                    if(q>=t.beats) { finish(attempt!!.timed());return }
                    if(q!=s.beat) s=s.copy(stage=if(q<0) Stage.COUNT else Stage.PLAY,beat=q,
                        view=if(q<0) s.view else attempt!!.timed(elapsed))
                    if(q>=0 && elapsed%t.pulse>=400000000L && lastClosed!=q) {
                        lastClosed=q
                        s=s.copy(view=attempt!!.timed(elapsed))
                    }
                }
                else -> return
            }
            worker.postDelayed(this,18)
        }
    }
    fun accept(event:MidiEvent) {
        val view=attempt?.accept(event) ?: return
        if(view.complete) finish(view) else s=s.copy(view=view)
    }
    private fun finish(view:AttemptView) {
        val t=s.task ?: return
        stop()
        val (wins,tries)=stats(t.kind)
        val edit=prefs.edit().putInt("tries-${t.kind.name}",tries+1)
        if(view.correct) edit.putInt("wins-${t.kind.name}",wins+1).putInt("best-${t.kind.name}",maxOf(best(t.kind),t.level+1))
        edit.apply()
        s=s.copy(stage=Stage.RESULT,view=view,notice="")
    }
}
