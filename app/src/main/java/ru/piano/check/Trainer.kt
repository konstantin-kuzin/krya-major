package ru.piano.check

import kotlin.math.abs
import kotlin.random.Random

internal enum class Drill(val section:String, val title:String, val goal:String) {
    REPEAT("Слух","Повтори за мной","Послушай и подбери мелодию на слух. Начни со среднего до."),
    HIGH("Слух","Выше или ниже","Послушай два звука. Куда движется мелодия?"),
    FIND("Слух","Найди ошибку","Одна нота звучит не так, как записана. Коснись её номера и сыграй верную ноту."),
    ECHO("Слух","Музыкальное эхо","Повтори мелодию и ритм после отсчёта. Начни со среднего до."),
    MAJOR("Слух","Мажор или минор","Определи на слух лад аккорда. Затем сыграй его вместе тремя пальцами."),
    CARDS("Чтение и память","Нотные карточки","Найди ноту на клавиатуре. Обрати внимание на ключ."),
    MEMORY("Чтение и память","Запомни мелодию","Запомни ноты, пока они видны. Затем сыграй по памяти."),
    FADE("Чтение и память","Исчезающие ноты","Начни играть. По мере игры будет исчезать всё больше нот."),
    AHEAD("Чтение и память","Чтение наперёд","Посмотри на первую ноту. Во время игры текущая нота будет скрыта. Читай следующую заранее."),
    MOVE("Чтение и память","Сыграй от другой ноты","Перенеси мелодию на одну белую клавишу вправо. Начни с ре."),
    RHYTHM("Ритм","Ритмическое эхо","Послушай ритм. После отсчёта повтори его на любой одной клавише."),
    SILENT("Ритм","Исчезающий метроном","Играй четверти на одной клавише. Когда щелчки исчезнут, продолжай считать про себя."),
    START("Ритм","Точный старт","Отсчитай четыре щелчка и нажми любую клавишу точно на следующую долю."),
    BUILD("Ритм","Ритмический конструктор","Заполни такт на четыре доли. Сыграй свой ритм на одной клавише после отсчёта."),
    GO("Ритм","Не останавливайся","Играй до конца под метроном. Если ошибёшься, вернись в ритм на следующей доле."),
    EVEN("Техника","Ровные пальцы","Сыграй ноты ровно под метроном и с одинаковой громкостью."),
    LOUD("Техника","Лесенка громкости","Играй всё громче до верхней ноты, затем всё тише. Спешить не нужно."),
    BALANCE("Техника","Тихая левая рука","Бери пары нот вместе. Пусть мелодия справа звучит громче баса."),
    CHORD("Техника","Идеальный аккорд","Нажми все три клавиши одновременно."),
    MIRROR("Техника","Зеркало","Играй обеими руками вместе. Веди руки в разные стороны и обратно."),
    HANDS("Техника","Независимые руки","Одна рука играет четверти, другая держит ноты по две доли. Следи за сменой рук."),
    SMOOTH("Техника","Плавная линия","Играй без педали. Отпускай предыдущую клавишу в момент нажатия следующей."),
    DUET("Совместная игра","Дуэт с преподавателем","После отсчёта сыграй свою партию. Вторую партию исполнит планшет."),
    TALK("Совместная игра","Музыкальный диалог","Послушай вопрос в первых двух тактах и ответь своей мелодией в следующих двух."),
    GAP("Совместная игра","Пропущенный такт","Слушай мелодию и сыграй только выделенный такт, когда планшет замолчит."),
    CREATE("Совместная игра","Маленький композитор","Придумай мелодию от до до соль под аккомпанемент. Играй по одной ноте на долю.");

    val anyKey get() = this in listOf(RHYTHM,SILENT,START,BUILD)
    val timed get() = anyKey || this in listOf(ECHO,GO,EVEN,HANDS,DUET,TALK,GAP,CREATE)
    val variable get() = this !in listOf(SILENT,START,BUILD,EVEN,LOUD,BALANCE,CHORD,MIRROR,HANDS,SMOOTH,CREATE)
    val byEar get() = this in listOf(REPEAT,ECHO,RHYTHM,HIGH,MAJOR,FIND)
}

internal data class Exercise(
    val kind:Drill, val level:Int, val notes:List<Tone>,
    val example:List<Tone> = notes, val backing:List<Tone> = emptyList(),
    val choices:List<String> = emptyList(), val answer:Int = -1,
    val beats:Int = 4, val bpm:Int = listOf(60,75,90)[level]
) {
    val pulse get() = 60_000_000_000L/bpm
    val groups = notes.groupBy { it.beat }.values.toList()
    val hand = when {
        notes.all { it.bass } -> Hand.LEFT
        notes.none { it.bass } -> Hand.RIGHT
        else -> Hand.BOTH
    }
    val silent get() = if (kind==Drill.SILENT) 8 until beats-4 else IntRange.EMPTY
    val instruction get() = when (kind) {
        Drill.GAP -> "Сыграй такт №${notes.first().bar}. Остальные такты сыграет планшет."
        Drill.DUET -> listOf("Играй мелодию правой рукой. Планшет сыграет бас.",
            "Играй бас левой рукой. Планшет сыграет мелодию.","Сыграй обе партии вместе под метроном.")[level]
        else -> kind.goal
    }
}

internal val whiteKeys = listOf(60,62,64,65,67)

internal fun exercise(kind:Drill, level:Int, random:Random=Random.Default, pattern:List<Int> = emptyList()):Exercise {
    val count = 4*(level+1)
    fun melody(n:Int=count, range:Int=3+level) = List(n) { i ->
        Tone(i,if (i==0) 60 else whiteKeys[random.nextInt(range)])
    }
    fun rhythm(n:Int):List<Tone> = buildList {
        var q = 0
        while(q<n) {
            val length = if (q%4<3 && (q==1 || random.nextBoolean())) 2 else 1
            add(Tone(q,60,length))
            q += length
        }
    }
    fun line(keys:List<Int>) = keys.mapIndexed { i,k -> Tone(i,k) }
    fun bass(n:Int) = (0 until n step 2).map { Tone(it, listOf(48,55,53,55)[it/2%4],2) }
    fun make(notes:List<Tone>, beats:Int=notes.maxOf { it.beat+it.length }, backing:List<Tone> = emptyList()) =
        Exercise(kind,level,notes,backing=backing,beats=beats)
    val arch = whiteKeys.take(3+level).let { it + it.dropLast(1).reversed() }
    return when(kind) {
        Drill.CARDS -> {
            val base=if(level==1 || level==2 && random.nextBoolean()) 12 else 0
            make(listOf(Tone(0,whiteKeys.random(random)-base)))
        }
        Drill.HIGH -> {
            val up=random.nextBoolean()
            val interval=listOf(7,4,2)[level]
            val pair=listOf(60,60+interval)
            Exercise(kind,level,line(if(up) pair else pair.reversed()),choices=listOf("Выше","Ниже"),answer=if(up) 0 else 1,beats=2)
        }
        Drill.MAJOR, Drill.CHORD -> {
            val min=kind==Drill.MAJOR && random.nextBoolean()
            val keys=if(kind==Drill.MAJOR) listOf(60,if(min) 63 else 64,67)
                else listOf(listOf(60,64,67),listOf(48,52,55),listOf(48,64,67))[level]
            val chord=keys.map { Tone(0,it) }
            if(kind==Drill.CHORD) make(chord) else Exercise(kind,level,chord,
                choices=listOf("Мажор","Минор"),answer=if(min) 1 else 0,beats=1,bpm=60+level*15)
        }
        Drill.FIND -> {
            val written=melody(4+level*2)
            val index=written.indices.random(random)
            val heard=written.toMutableList()
            heard[index]=Tone(index,(whiteKeys-written[index].key).random(random))
            Exercise(kind,level,written,heard,choices=written.indices.map { "${it+1}" },answer=index,beats=written.size)
        }
        Drill.REPEAT,Drill.MEMORY -> make(melody(3+level*2))
        Drill.MOVE -> {
            val source=melody(4+level*2, minOf(4,level+2))
            make(source.map { it.copy(key=whiteKeys[whiteKeys.indexOf(it.key)+1]) }).copy(example=source)
        }
        Drill.ECHO -> make(rhythm(count).map { it.copy(key=if(it.beat==0) 60 else whiteKeys.take(3+level).random(random)) })
        Drill.RHYTHM -> make(rhythm(count))
        Drill.BUILD -> {
            var beat=0
            val notes=pattern.map { len -> Tone(beat,60,len).also { beat+=len } }
            Exercise(kind,level,notes)
        }
        Drill.SILENT -> make(List(16+4*level) { Tone(it,60) })
        Drill.START -> make(listOf(Tone(0,60)))
        Drill.LOUD,Drill.SMOOTH,Drill.EVEN -> make(line(arch))
        Drill.MIRROR,Drill.BALANCE -> make(line(arch).flatMap {
            val ix=whiteKeys.indexOf(it.key)
            listOf(it,it.copy(key=if(kind==Drill.MIRROR) whiteKeys[4-ix]-12 else 48))
        })
        Drill.HANDS -> make((0 until 8).flatMap { q ->
            val swap=q>=4
            listOfNotNull(Tone(q,whiteKeys[q%4]-if(swap) 12 else 0),
                if(q%2==0) Tone(q,60-if(swap) 0 else 12,2) else null)
        })
        Drill.DUET -> {
            val right=melody(8)
            val left=bass(8)
            when(level) {
                0 -> make(right,8,left)
                1 -> make(left,8,right)
                else -> make((left+right).sortedBy { it.beat })
            }
        }
        Drill.TALK,Drill.GAP -> {
            val all=melody(16)
            val bar=random.nextInt(2,5)
            val (part,other)=all.partition { if(kind==Drill.TALK) it.bar>=3 else it.bar==bar }
            make(part,16,other).copy(example=all)
        }
        Drill.CREATE -> make(List(count){ Tone(it,60) },count,bass(count))
        else -> make(melody())
    }
}

internal data class AttemptView(
    val marks:Feedback=Feedback(), val step:Int=0, val message:String="",
    val complete:Boolean=false, val correct:Boolean=false, val recording:List<Tone> = emptyList()
)

internal class Attempt(val task:Exercise, private val origin:Long) {
    private val hits=mutableListOf<Hit>()
    private val strength=mutableListOf<Int>()
    private val recording=mutableMapOf<Int,Tone>()
    private val marks=mutableMapOf<Tone,NoteMark>()
    private var step=0
    private var pending=mutableListOf<Hit>()
    private var fault=""
    private var pedal=false
    private val k=task.kind
    private val pulse=task.pulse
    private var lastKey:Int?=null
    private val handErrors=mutableSetOf<Tone>()

    fun accept(e:MidiEvent):AttemptView? {
        val time=e.timeNanos-origin
        if (time<0 && (!k.timed || time < -400_000_000L)) return null
        if (k.timed && time>=task.beats*pulse) return null
        if(e.action==Action.PEDAL) {
            if(e.value>=64) pedal=true
            return null
        }
        val prev=hits.lastOrNull { it.key==e.number && it.up==null }
        prev?.up=time
        if(e.action==Action.UP) {
            if(k==Drill.SMOOTH && prev!=null && hits.lastOrNull()!==prev && time-hits.last().at>130_000_000L)
                fault="Не удерживай две клавиши слишком долго."
            return null
        }
        if(k.anyKey) {
            if(lastKey!=null && lastKey!=e.number) fault="Повтори весь ритм на одной клавише."
            lastKey=e.number
        }
        val hit=Hit(if(k.anyKey) 60 else e.number,time)
        hits+=hit
        strength+=e.value
        if(k==Drill.CREATE) {
            val q=((time+pulse/2)/pulse).toInt().coerceIn(0,task.beats-1)
            if(e.number !in whiteKeys) fault="Выбирай белые клавиши от до до соль."
            else if(q in recording) fault="Играй по одной ноте на долю."
            else recording[q]=Tone(q,e.number)
        }
        if(k.timed) return timed(time)
        val group=task.groups.getOrNull(step) ?: return null
        pending+=hit
        val tone=group.find { it.key==hit.key && it !in marks }
        if(tone!=null) marks[tone]=NoteMark.CORRECT
        if(pending.size < group.size) return AttemptView(Feedback(marks.toMap()),step,
            if(tone==null) "Проверь клавиши аккорда." else "Сыграй остальные ноты вместе.")
        for(n in group) if(n !in marks) {
            marks[n]=NoteMark.WRONG
            if(fault.isBlank()) fault="Нужна нота ${noteName(n.key)}. Попробуй ещё раз."
        }
        fun flag(problem:String) {
            for(n in group) if(marks[n]==NoteMark.CORRECT) marks[n]=NoteMark.TIMING
            if(fault.isBlank()) fault=problem
        }
        val spread=(pending.last().at-pending.first().at)/1_000_000
        val limit=listOf(150,100,70)[task.level]
        if(spread>limit || pending.dropLast(1).any { it.up!=null })
            flag("Нажми клавиши вместе. Разница — $spread мс, цель — до $limit мс.")
        if(k==Drill.BALANCE) {
            val bass=pending.indexOfFirst { it.key<60 }
            if(bass>=0 && strength.takeLast(2).let { it[1-bass]-it[bass] } < 6+task.level*3)
                flag("Попробуй сыграть бас тише мелодии.")
        }
        if(k==Drill.LOUD && step>0) {
            val delta=strength.last()-strength[strength.lastIndex-1]
            val up=group.first().key>task.groups[step-1].first().key
            if((if(up) delta else -delta)<2) flag(if(up) "Сыграй следующую ноту громче." else "На спуске играй тише.")
        }
        if(k==Drill.SMOOTH && step>0) {
            val release=hits[hits.lastIndex-1].up
            if(release!=null && time-release>120_000_000L) flag("Между нотами слышна пауза. Соедини звуки.")
            if(hits.dropLast(2).any { it.up==null }) flag("Отпускай предыдущую клавишу, когда нажимаешь следующую.")
            if(pedal) flag("Сыграй без педали.")
        }
        pending.clear()
        step++
        val done=step==task.groups.size
        val info=when(k) {
            Drill.CHORD,Drill.MAJOR -> "Разница между нажатиями — $spread мс."
            Drill.BALANCE -> "Сила нажатия — ${strength.takeLast(2).joinToString(" и ")}."
            Drill.LOUD -> "Сила нажатия — ${strength.last()}."
            else -> ""
        }
        return AttemptView(Feedback(marks.toMap()),step,fault.ifBlank { info },done,done && fault.isBlank())
    }

    fun timed(elapsed:Long?=null):AttemptView {
        val final=elapsed==null
        if(k==Drill.CREATE) {
            val piece=recording.values.sortedBy { it.beat }
            val full=piece.size==task.beats
            return AttemptView(Feedback(piece.associateWith { NoteMark.CORRECT }),piece.size,
                fault.ifBlank { if(final && !full) "Записано ${piece.size} из ${task.beats} нот. Заполни все доли." else "Записано нот — ${piece.size}" },
                final,final && full && fault.isBlank(),piece)
        }
        val check=assess(task.notes,hits,0,task.beats,pulse,null,false,6,elapsed)
        val result=check.outcome
        if(k==Drill.HANDS) for(n in task.notes.filter { it.length==2 }) {
            val h=hits.firstOrNull { it.key==n.key && abs(it.at-n.beat*pulse)<pulse/3 } ?: continue
            if(h.up?.let { it-h.at < pulse*1.65 }==true) handErrors+=n
        }
        if(k==Drill.EVEN && strength.isNotEmpty() && strength.max()-strength.min()>24-task.level*5)
            fault="Сыграй ровнее. Сила нажатий от ${strength.min()} до ${strength.max()}."
        if(handErrors.isNotEmpty()) fault="Удерживай длинные ноты две доли."
        val feedback=check.feedback.copy(marks=check.feedback.marks + handErrors.associateWith { NoteMark.TIMING })
        val ok=result.issues.isEmpty() && fault.isBlank()
        val message=when {
            fault.isNotBlank() -> fault
            !final -> ""
            k==Drill.START && hits.size==1 -> {
                val ms=hits.first().at/1_000_000
                when { ms==0L -> "Точно в долю!" ; ms<0 -> "Раньше на ${-ms} мс." ; else -> "Позже на $ms мс." }
            }
            else -> result.issues.firstOrNull()?.tip ?: result.summary
        }
        return AttemptView(feedback,feedback.marks.size,message,final,final && ok)
    }
}
