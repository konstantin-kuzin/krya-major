package ru.piano.check

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val forest=Color(0xff086348)
private val shape=RoundedCornerShape(18.dp)

@Composable
internal fun TrainerScreen(session: TrainerSession, s: Training, panel: Panel, close: () -> Unit, connect: () -> Unit) {
    val grid=rememberLazyGridState()
    val t=s.task
    fun back() {
        if(t==null) close() else session.close()
    }
    BackHandler { if(s.busy) session.pause() else back() }
    val background = if (t == null) Modifier.duckBackground(DuckPattern.HOME) else Modifier.background(Color.White)
    Column(Modifier.fillMaxSize().then(background)) {
        Row(Modifier.fillMaxWidth().padding(horizontal=20.dp, vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick=::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack,"Назад",tint=Ink) }
            Text(t?.kind?.title ?: stringResource(R.string.trainers),Modifier.weight(1f),fontSize=24.sp,fontWeight=FontWeight.Bold,color=Ink)
            if (t != null) {
                if(panel.input.verified) Text("MIDI ✓",color=forest)
                else if (!panel.screen && !s.busy) TextButton(onClick={ session.close(); connect() }) {
                    Text("MIDI")
                }
                val (wins,tries)=session.stats(t.kind)
                if(tries>0) Text("Успешно $wins из $tries",Modifier.padding(start=12.dp),color=forest)
            }
        }
        if(t==null) {
            val recommendation=remember { session.recommend() }
            val groups=remember { Drill.values().groupBy { it.section } }
            LazyVerticalGrid(GridCells.Adaptive(263.dp),modifier=Modifier.padding(horizontal=20.dp),state=grid,contentPadding=PaddingValues(bottom=20.dp),
                horizontalArrangement=Arrangement.spacedBy(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                item(span={ GridItemSpan(maxLineSpan) }) {
                    val colors = actionButtonColors()
                    Row(Modifier.fillMaxWidth().background(colors.containerColor,shape).clickable { session.open(recommendation) }
                        .padding(18.dp),verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Рекомендуем сегодня",color=colors.contentColor,fontSize=14.sp)
                            Text(recommendation.title,fontSize=22.sp,fontWeight=FontWeight.Bold,color=colors.contentColor)
                        }
                        Icon(Icons.Default.PlayArrow,"Открыть упражнение",tint=colors.contentColor,modifier=Modifier.size(32.dp))
                    }
                }
                groups.forEach { (section, drills) ->
                    item(span={GridItemSpan(maxLineSpan)}) {
                        Text(section,fontSize=20.sp,fontWeight=FontWeight.Bold,color=Ink,modifier=Modifier.padding(top=10.dp))
                    }
                    items(drills,key={it.name}) { k ->
                        val (wins,tries)=session.stats(k)
                        Column(Modifier.fillMaxWidth().heightIn(min=126.dp).background(Color.White,shape)
                            .clickable { session.open(k) }.padding(15.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                            Text(k.title,color=Accent,fontSize=18.sp,fontWeight=FontWeight.Bold)
                            Text(k.goal,color=Ink,fontSize=14.sp,lineHeight=19.sp)
                            if(tries>0) Text("Успешно $wins из $tries" + if(wins>0) "   ·   Лучший уровень ${session.best(k)}" else "",color=Muted,fontSize=13.sp)
                        }
                    }
                }
            }
        } else Box(Modifier.weight(1f).padding(horizontal=20.dp)) {
            TrainingPanel(t,s,session,panel) { session.close();connect() }
        }
    }
}

@Composable
private fun TrainingPanel(t:Exercise,s:Training,session:TrainerSession,panel:Panel,connect:()->Unit) {
    val k=t.kind
    val ready=panel.ready
    val stage=s.stage
    val result=stage==Stage.RESULT
    val v=s.view
    val choosing=stage==Stage.CHOOSE
    val success=result && v.correct
    val building=k==Drill.BUILD && stage==Stage.READY
    var scoreReady by remember(t) { mutableStateOf(false) }
    val valid = scoreReady && (!building || s.pattern.sum() == 4)
    val text=when {
        s.notice.isNotEmpty() -> s.notice
        result -> (if(success) "Получилось!  " else "Попробуй ещё раз.  ")+v.message
        stage==Stage.SAMPLE -> "Слушай пример"
        stage==Stage.REPLAY -> "Слушай запись"
        choosing -> when(k) {
            Drill.HIGH -> "Второй звук выше или ниже первого?"
            Drill.MAJOR -> "Какой аккорд прозвучал?"
            else -> "Какая нота прозвучала неверно? Выбери её номер."
        }
        stage==Stage.STUDY -> "Запомни ноты   ·   ${s.seconds} с"
        stage==Stage.COUNT -> "Приготовься   ·   ${5+s.beat} из 4"
        stage==Stage.PLAY && k==Drill.FIND -> "Верно! Сыграй ноту №${t.answer+1} по записи."
        stage==Stage.PLAY && k==Drill.MAJOR -> if(t.answer==0) "Сыграй вместе до, ми и соль." else "Сыграй вместе до, ми-бемоль и соль."
        stage==Stage.PLAY && v.message.isNotBlank() -> v.message
        stage==Stage.PLAY && k==Drill.SILENT && s.beat in t.silent -> "Продолжай считать про себя"
        stage==Stage.PLAY && k in listOf(Drill.GAP,Drill.TALK) ->
            if(t.notes.any { it.beat==s.beat }) "Твой ход!" else "Слушай партию планшета"
        stage==Stage.PLAY && k==Drill.START -> "Сыграй сейчас!"
        stage==Stage.PLAY && k==Drill.MOVE -> t.instruction
        stage==Stage.PLAY && k==Drill.CREATE -> "Придумай мелодию   ·   От до до соль"
        stage==Stage.PLAY && !t.kind.timed -> "Играй   ·   ${minOf(v.step+1,t.groups.size)} из ${t.groups.size}"
        stage==Stage.PLAY -> "Такт ${s.beat/4+1}   ·   Доля ${s.beat%4+1} из 4"
        panel.screen && k in listOf(Drill.LOUD, Drill.EVEN, Drill.BALANCE) ->
            t.instruction + " Нажимай выше для тихого звука, ниже — для громкого."
        else -> t.instruction
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 320.dp
        val gap = if (compact) 5.dp else 10.dp
        Column(Modifier.fillMaxSize().padding(bottom=gap),verticalArrangement=Arrangement.spacedBy(gap)) {
            BoxWithConstraints(Modifier.weight(1f)) {
                val h = maxHeight
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement=Arrangement.spacedBy(gap)) {
                    if(!s.busy && !choosing) Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        for(level in 0..2) FilterChip(selected=t.level==level,onClick={if(t.level!=level) session.open(k,level)},
                            label={Text("Уровень ${level+1}")})
                        if(k.timed || k.byEar) Text("${t.bpm} уд/мин",color=Muted)
                    }
                    Row(Modifier.fillMaxWidth().background(when { success -> forest;result -> Apricot;else -> Lilac },shape)
                        .padding(horizontal=14.dp, vertical=if (compact) 7.dp else 14.dp),verticalAlignment=Alignment.CenterVertically) {
                        if(success) Icon(Icons.Default.CheckCircle,null,tint=Color.White,modifier=Modifier.padding(end=8.dp))
                        Text(text,color=if(success) Color.White else Ink,fontWeight=FontWeight.SemiBold,fontSize=18.sp)
                    }
                    val reserved = if (s.busy || choosing) 82.dp else 145.dp
                    TrainingScore(t,s,scoreReady,Modifier.fillMaxWidth().height((h-reserved).coerceIn(80.dp,385.dp))) { scoreReady = it }
                    if(building) Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Text("${s.pattern.sum()} из 4 долей",color=Ink)
                        listOf(1,2,4).forEach { len ->
                            OutlinedButton(onClick={session.build(len)},enabled=s.pattern.sum()+len<=4) {
                                Text(when(len) {1->"Четверть";2->"Половинная";else->"Целая"})
                            }
                        }
                        TextButton(onClick={session.build(0)},enabled=s.pattern.isNotEmpty()) { Text("Отменить") }
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(10.dp),
                verticalAlignment=Alignment.CenterVertically) {
                when {
                    choosing -> {
                        t.choices.forEachIndexed { i,name -> Button(onClick={session.choose(i)},colors=actionButtonColors()) { Text(name) } }
                        OutlinedButton(onClick={session.start()}) { Text("Ещё раз") }
                    }
                    s.busy -> OutlinedButton(onClick={session.pause()}) { Text("Остановить") }
                    else -> {
                        val needs=!ready && k!=Drill.HIGH
                        Button(onClick={ if(needs) connect() else session.start() },enabled=valid,colors=actionButtonColors()) {
                            Text(when { needs -> "Проверить MIDI"; result -> "Повторить"; else -> "Начать" })
                        }
                        if(result && v.recording.isNotEmpty()) OutlinedButton(onClick={session.start(replay=true)},enabled=scoreReady) { Text("Моя мелодия") }
                        if(k!=Drill.CREATE && k!=Drill.START && k!=Drill.SILENT)
                            OutlinedButton(onClick={session.start(exampleOnly=true)},enabled=valid) { Text("Послушать") }
                        if(k==Drill.BUILD && result) TextButton(onClick={session.open(k,t.level)}) { Text("Собрать заново") }
                        else if(k.variable) TextButton(onClick={session.open(k,t.level)}) { Text("Новое задание") }
                        if(success && t.level<2) TextButton(onClick={session.open(k,t.level+1)}) { Text("Следующий уровень") }
                    }
                }
            }
            if(!ready && k!=Drill.HIGH && !s.busy) Text(panel.startProblem.orEmpty(),color=Muted)
        }
    }
}

@Composable
private fun TrainingScore(t:Exercise,s:Training,scoreReady:Boolean,modifier:Modifier,ready:(Boolean)->Unit) {
    val k=t.kind
    val playing=s.stage==Stage.PLAY
    val finished=s.reviewing
    val cover=when {
        finished -> null
        k==Drill.CREATE && s.view.recording.isEmpty() -> "До   Ре   Ми   Фа   Соль"
        k==Drill.BUILD && t.notes.isEmpty() -> "Добавь первую длительность"
        k==Drill.MEMORY && s.stage!=Stage.STUDY -> if(playing) "Сыграй по памяти" else "Ноты появятся после старта"
        k==Drill.START -> "Любая клавиша"
        k==Drill.SILENT && playing && s.beat in t.silent -> "Сохраняй темп"
        k.byEar && k!=Drill.FIND && !(playing && k==Drill.MAJOR) ->
            if(playing) "Повтори на слух" else "Слушай внимательно"
        else -> null
    }
    val notes=when {
        k==Drill.CREATE -> s.view.recording
        k==Drill.MOVE && !finished -> t.example
        else -> t.notes
    }
    val score = remember(t, notes) { practiceScore(notes, t.hand, t.beats) }
    val beat=when {
        k==Drill.FIND && playing -> t.answer
        playing && !k.timed -> t.groups.getOrNull(s.view.step)?.firstOrNull()?.beat ?: 0
        else -> s.beat
    }
    val hidden=when {
        playing && k==Drill.AHEAD -> setOf(beat)
        playing && k==Drill.FADE -> (0 until beat+beat/2).toSet()
        else -> emptySet()
    }
    val feedback=when {
        k==Drill.MOVE && !finished -> Feedback(s.view.marks.marks.mapKeys { (n,_) -> t.example[n.beat] })
        k==Drill.FIND && finished && s.choice!=t.answer -> Feedback(mapOf(t.notes[t.answer] to NoteMark.WRONG))
        else -> s.view.marks
    }
    val cursor = playing || s.stage == Stage.REPLAY || s.stage == Stage.SAMPLE && k != Drill.FIND
    val overlay = ScoreOverlay(beat = beat.takeIf { cursor && it >= 0 }, feedback = feedback,
        hidden = hidden, captions = s.answerLabels())
    BoxWithConstraints(modifier.clip(shape)) {
        // Загружаем ноты до отсчёта, но не показываем ответ в заданиях на слух и память.
        val perRow = when {
            maxWidth < 480.dp -> 2
            maxWidth < 800.dp && score.bars.size > 4 -> 3
            else -> score.bars.size
        }
        PrintedStaff(score, overlay, listOf(1..score.bars.size), 0, Modifier.fillMaxSize(),
            rowSize = perRow, covered = cover != null, ready = ready)
        if(cover!=null && scoreReady) {
            Column(Modifier.fillMaxSize().background(Color.White,shape),horizontalAlignment=Alignment.CenterHorizontally,
                verticalArrangement=Arrangement.Center) {
                Text(cover,color=Ink,fontSize=22.sp,fontWeight=FontWeight.Bold)
                if(playing && k !in listOf(Drill.SILENT,Drill.START,Drill.CREATE)) {
                    Row(Modifier.padding(top=20.dp),horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                        t.notes.forEach { n ->
                            val color=when(s.view.marks.marks[n]) {
                                NoteMark.CORRECT -> forest
                                NoteMark.TIMING -> Color(0xffb65300)
                                NoteMark.WRONG -> Color(0xffc51f42)
                                null -> LilacStrong
                            }
                            Box(Modifier.size(16.dp).background(color,shape))
                        }
                    }
                }
            }
        }
    }
}
