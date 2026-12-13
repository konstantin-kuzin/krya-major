package ru.piano.check

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// На паузе сохраняем высоту клавиатуры и подсказки, чтобы ноты не смещались.
private val LessonState.inAttempt get() = playing || paused

private fun Modifier.scoreSwipes(layout: StaffLayout, page: Int, go: (Int) -> Unit) =
    pointerInput(layout, page) {
        awaitEachGesture {
            // Сначала проверяем жест, чтобы WebView не принял перелистывание за выбор такта.
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            var dragging = false
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull()
                    ?: return@awaitEachGesture
                if (change.id != down.id || change.isConsumed) return@awaitEachGesture
                val delta = change.position - down.position
                if (delta.getDistance() > viewConfiguration.touchSlop) dragging = true
                if (dragging) change.consume()
                if (!change.pressed) {
                    if (dragging) layout.swipePage(page, delta.x / density, delta.y / density)?.let(go)
                    break
                }
            }
        }
    }

@Composable
internal fun PianoApp(panel: Panel, midi: MidiController) {
    val session = midi.lesson
    val s = session.state.collectAsState().value
    var lesson by rememberSaveable { mutableStateOf(s.paused) }
    var menu by rememberSaveable { mutableStateOf(false) }
    val melodyGrid = rememberLazyGridState()
    var songs by rememberSaveable { mutableStateOf(s.plan.melody != null) }
    var connection by rememberSaveable { mutableStateOf(false) }
    fun openConnection() {
        if (panel.link in listOf(Link.LOST, Link.ERROR, Link.MISSING)) midi.retry()
        connection = true
    }
    fun catalog(showSongs: Boolean) {
        midi.stopSound()
        songs=showSongs
        menu=true
        lesson=false
    }
    var training by rememberSaveable { mutableStateOf(false) }
    fun openTraining() {
        midi.stopSound()
        training=true
    }
    val inLesson = lesson && !menu && !training
    val trainerState = if (training) midi.trainer.state.collectAsState().value else null
    val showKeyboard = panel.screen && !menu && (trainerState == null || trainerState.task != null)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val keyHeight = when {
            !showKeyboard -> 0.dp
            inLesson && s.inAttempt -> (maxHeight * .28f).coerceIn(80.dp, 196.dp)
            training -> (maxHeight * .25f).coerceIn(80.dp, 196.dp)
            inLesson || connection -> (maxHeight * .22f).coerceIn(80.dp, 196.dp)
            else -> (maxHeight * .48f).coerceAtMost(320.dp)
        }
        Box(Modifier.fillMaxSize().padding(bottom = keyHeight)) {
            when {
                trainerState != null -> TrainerScreen(midi.trainer, trainerState, panel, { training = false }) {
                    training = false
                    if (!panel.screen) openConnection()
                }
                menu -> {
                    BackHandler { menu = false }
                    CourseScreen(s, session, songs, melodyGrid, { menu = false }) {
                        session.open(it)
                        lesson = true
                        menu = false
                    }
                }
                inLesson -> LessonScreen(panel, s, session, ::catalog, ::openConnection) { lesson = false }
                connection -> ConnectionScreen(panel, midi) {
                    midi.stopSound()
                    connection = false
                }
                else -> HomeScreen(panel, ::openConnection, { catalog(true) }, ::openTraining, { catalog(false) })
            }
        }
        if (showKeyboard) {
            val printed = if (inLesson) s.plan.item.printed else null
            val hints = when {
                !inLesson -> emptyList()
                s.hints == 3 -> s.plan.notes.filter { it.beat == s.beat }
                s.showingBeat && (s.plan.mode == Mode.LISTEN || s.plan.guided) ->
                    s.plan.notes.filter { s.beat in it.beat until it.beat + it.length }
                else -> emptyList()
            }.map { it.key }.toSet()
            ScreenKeyboard(panel, midi, Modifier.align(Alignment.BottomCenter).height(keyHeight), hints,
                keys = remember(printed) { printed?.let { PianoKeys.forScore(it) } ?: PianoKeys })
        }
    }
}

@Composable
private fun LessonScreen(
    panel: Panel, s: LessonState, session: LessonSession,
    catalog: (Boolean) -> Unit, openConnection: () -> Unit, close: () -> Unit
) {
    val p=s.plan
    val song=p.melody!=null
    fun leave() {
        session.pause()
        close()
    }
    BackHandler { if (s.playing) session.pause() else if (song) catalog(true) else leave() }
    val item=study(p.lesson)
    val ready=panel.ready
    val available=p.mode==Mode.LISTEN || ready
    var history by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(false) }
    var anchor by remember(p.lesson) { mutableStateOf<Int?>(null) }
    fun select(plan: Plan) {
        anchor=null
        session.select(plan)
    }
    fun play(plan: Plan) {
        select(plan)
        session.start()
    }
    if (confirmReset) AlertDialog(
        onDismissRequest={confirmReset=false},
        title={Text(if(song) "Сбросить прогресс мелодии?" else "Сбросить урок?")},
        text={Text("История попыток и настройки будут удалены с этого устройства. Восстановить их нельзя.")},
        confirmButton={TextButton(onClick={session.reset(); anchor=null; confirmReset=false}) { Text("Сбросить") }},
        dismissButton={TextButton(onClick={confirmReset=false}) { Text("Отмена") }}
    )
    if (history) AlertDialog(onDismissRequest={history=false},title={Text("Прогресс · ${item.title}")},
        text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text(when {
                    s.passed -> "Получилось самостоятельно"
                    s.history.isEmpty() -> "Пока нет попыток. Прослушивание примера не учитывается."
                    else -> "Тренируем"
                },color=Accent,fontWeight=FontWeight.Bold)
                s.history.forEach { Text(it,color=Ink); HorizontalDivider() }
            }
        },dismissButton={TextButton(onClick={history=false; confirmReset=true}) { Text(if(song) "Сбросить прогресс" else "Сбросить урок") }},
        confirmButton={TextButton(onClick={history=false}) { Text("Закрыть") }})
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.White)) {
        val compact = maxHeight < 530.dp
        val narrow=maxWidth<700.dp
        val tiny=maxWidth<500.dp
        val printed = item.printed
        val score = remember(item, p.variant) { p.notation() }
        val screenHeight = LocalConfiguration.current.screenHeightDp
        val layout = remember(score, s.large, maxWidth, screenHeight, p.mode) {
            p.staffLayout(maxWidth.value.toInt(), screenHeight, s.large)
        }
        val pages = layout.pages
        var scoreReady by remember(score, layout) { mutableStateOf(false) }
        var browseBar by remember(score, s.playing, s.paused, s.advice, p.first) {
            mutableStateOf(s.advice?.bar ?: s.bar)
        }
        val visibleBar = if (s.playing) s.bar else browseBar
        val page = pages.indexOfFirst { visibleBar in it }.coerceAtLeast(0)
        val goToPage by rememberUpdatedState<(Int) -> Unit> { browseBar = pages[it].first }
        val gap=if(compact) 4.dp else 12.dp
        val pad=if(compact || narrow) 12.dp else 32.dp
        val tipWidth = (maxWidth - pad * 2 - 32.dp) / LocalDensity.current.fontScale
        val headline=if(compact || narrow) 20.sp else 28.sp
        val defaultText=when {
            pages.size > 1 && !s.playing && (p.first > 1 || p.last < p.bars) -> "${p.range} · ${p.startMeter}/4 · ${p.bpm} уд/мин"
            p.lesson==128 && p.mode==Mode.BEAT && p.guided -> "Играй по подсветке. С 68-го такта считай на четыре."
            p.mode==Mode.BEAT && item.pulseOffsetAt(p.first)>0 -> item.goal
            printed != null && p.mode==Mode.BEAT && p.guided -> "Играй обеими руками по подсветке. Держи связанные ноты без повторного нажатия."
            song && p.mode==Mode.TEST -> "Проверка · ${p.bpm} уд/мин. Сыграй без подсказок. Ошибки увидишь в конце."
            song && p.mode==Mode.BEAT -> if(p.guided) "Играй медленно. Над нотами появятся название, палец и длительность."
                else "Темп вырос с $SLOW_TEMPO до ${p.bpm} уд/мин. Сохрани ровный ритм до конца."

            !s.playing && p.mode in listOf(Mode.WAIT,Mode.FREE) -> item.goal
            p.lesson!=13 && p.mode==Mode.LISTEN -> item.goal
            p.lesson!=13 && p.timed -> item.goal
            p.mode==Mode.BEAT && p.hand==Hand.LEFT -> "Нажми бас на «раз» и держи четыре доли. Педаль не нужна."
            p.mode==Mode.BEAT && p.hand==Hand.BOTH && p.first==1 -> "Держи до левой рукой, пока правая играет четыре ноты. Во втором такте бас меняется на соль."
            p.mode==Mode.TEST -> "Сыграй четыре такта обеими руками без педали. Держи каждый бас до следующего «раз»."
            p.mode==Mode.WAIT -> "Играй подсвеченные ноты. Все звуки созвучия нажми вместе."
            p.mode==Mode.FREE -> "Играй без метронома. После последней ноты нажми «Завершить»."
            p.hand==Hand.LEFT -> "Послушай нижний звук. Сосчитай до четырёх, пока он звучит."
            p.hand==Hand.RIGHT -> "Начни с до первой октавы. Большой палец правой руки — первый."
            else -> "Держи бас четыре доли. В тактах 3 и 4 нажми до левой рукой заново."
        }
        val showStages = !s.inAttempt
        val beside = showStages && maxHeight < 360.dp && maxWidth >= 700.dp
        val bottom = if (panel.screen) 10.dp else gap
        val header = Modifier.fillMaxWidth().padding(horizontal = pad).padding(bottom = gap)
        Column(Modifier.fillMaxSize().padding(top = gap, bottom = bottom)) {
            Row(header, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick={if(s.playing) session.pause() else catalog(song)}) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack,if(s.playing) "Пауза" else if(song) "Мелодии" else "Уроки",tint=Ink)
                }
                Text(item.title,Modifier.weight(1f),fontSize=headline,fontWeight=FontWeight.Bold,color=Ink)
                if (pages.size > 1) {
                    ScoreNavigation(pages, page, s.playing, tiny, goToPage)
                } else if (!narrow) Text(p.range, color=Muted,modifier=Modifier.padding(end=16.dp))
                if (!s.playing) {
                    if (!panel.screen && !tiny) TextButton(onClick={
                        leave()
                        openConnection()
                    }) {
                        Text(when {
                            ready -> "MIDI ✓"
                            narrow -> "MIDI"
                            else -> "Сыграй до"
                        })
                    }
                    IconButton(onClick={session.toggleSize()},modifier=Modifier.semantics { contentDescription=if(s.large) "Уменьшить ноты" else "Увеличить ноты" }) {
                        Text(if(s.large) "A−" else "A+",color=Accent,fontWeight=FontWeight.Bold)
                    }
                    IconButton(onClick={history=true}) { Icon(Icons.AutoMirrored.Filled.List,"Мой прогресс",tint=Accent) }
                } else if (!panel.screen && ready) {
                    Text("MIDI ✓", color = Muted)
                }
            }
            val completed = p.exam && s.result?.ok == true && s.message.isEmpty()
            val tip=when {
                s.count>0 -> "Приготовься    ·    ${s.count} из ${p.startMeter}"
                s.paused && !available -> panel.startProblem.orEmpty()
                s.paused -> s.message.ifBlank { if (p.mode.independent) "Пауза. Проверку начнём сначала." else "Пауза. Продолжим с такта ${s.bar}." }
                s.playing && s.rest && s.message.isEmpty() -> "Пауза. Отпусти клавиши и нажми «Дальше»."
                s.showingBeat && p.guided && (p.mode==Mode.LISTEN || s.message.isEmpty()) -> p.noteGuide(s.beat)
                s.message.isNotEmpty() -> s.message
                s.playing && p.mode==Mode.BEAT -> "Такт ${s.bar}    ·    Доля ${item.pulseAt(s.beat)} из ${item.meterAt(s.bar)}"
                s.playing && p.mode.independent && p.timed -> "${if(p.probe) "Проба Г" else p.mode.label}    ·    ${p.bpm} уд/мин"
                s.playing && p.mode==Mode.SIGHT -> "Сыграй все четыре такта. В конце нажми «Завершить»."
                s.playing && s.hints>0 -> p.notes.filter { it.beat==s.beat }.joinToString("    +    ") {
                    if(s.hints==1) (if(it.bass) "Левая рука · нижний стан" else "Правая рука · верхний стан")
                    else noteName(it.key) + if(s.hints==3) " · палец ${it.finger}" else ""
                }
                s.result!=null && p.probe && p.mode==Mode.SIGHT -> "Проба Г завершена. Первую попытку сохранили для сравнения."
                song && s.advice!=null -> "Такт ${s.advice.bar}. ${s.advice.tip}"
                completed && song -> "Выбери другую мелодию или сыграй ещё раз."
                completed && p.beginner -> "Получилось с листа. Попробуй следующий урок."
                completed && p.lesson==13 -> "Все четыре баса прозвучали полностью."
                completed -> "Теперь попробуй новую мелодию с листа."
                s.result!=null && s.result.ok && p.lesson==20 && p.mode==Mode.SIGHT -> "Получилось! Сравни результат с первой пробой."
                s.result!=null && s.result.ok && p.mode==Mode.SIGHT -> "Получилось самостоятельно! Попробуй следующий урок."
                s.result!=null && s.result.ok && s.next==null -> "Получилось! Повтори этот отрывок ещё раз."
                s.result!=null && s.result.ok -> "Получилось! Можно идти дальше."
                s.advice!=null -> "Такт ${s.advice.bar}. ${s.advice.tip}"
                p.probe && p.mode==Mode.SIGHT -> "Проба Г · Обе руки · 50 уд/мин"
                p.mode==Mode.SIGHT && s.seen>3 -> "Новых примеров пока нет. Повтор №${p.variant}."
                p.mode==Mode.SIGHT && p.timed && ready -> "С листа · Пример ${p.variant} из 3 · ${p.bpm} уд/мин"
                p.mode==Mode.SIGHT && ready -> "С листа · Пример ${p.variant} из 3 · Четыре такта"
                !available -> panel.startProblem.orEmpty()
                anchor!=null -> "Выбран такт $anchor. Коснись другого такта, чтобы выбрать отрывок."
                else -> defaultText
            }
            if (completed) {
                Row(header.background(Color(0xff086348),RoundedCornerShape(14.dp))
                    .semantics(mergeDescendants=true) { liveRegion = LiveRegionMode.Polite }
                    .padding(horizontal=16.dp,vertical=if(compact) 5.dp else 12.dp),
                    verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.CheckCircle,null,tint=Color.White,modifier=Modifier.size(24.dp))
                    Text(if (song) "Мелодия выучена!" else "Урок пройден!",color=Color.White,fontWeight=FontWeight.Bold,
                        fontSize=if(compact) 17.sp else 20.sp)
                    Text(tip,color=Color(0xffdefff0),fontSize=if(compact) 15.sp else 17.sp,
                        modifier=Modifier.weight(1f))
                }
            } else {
                // У ♭ и ♯ другой шрифт. Сохраняем полную высоту строки и для обычных нот,
                // иначе при смене подсказки меняется доступная высота нотного стана.
                val reserveGuide = s.inAttempt && (p.guided || (song && p.mode == Mode.BEAT))
                Text(
                    tip, color = Ink, fontSize = if (compact) 15.sp else 18.sp,
                    lineHeight = if (compact) 22.sp else 26.sp,
                    style = LocalTextStyle.current.copy(
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
                    ),
                    minLines = if (reserveGuide && tipWidth < (if (printed != null) 560.dp else 400.dp)) 2 else 1,
                    modifier = header.background(Lilac, RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = if (compact) 5.dp else 11.dp)
                )
            }
            fun selectBar(b: Int) {
                if (p.mode == Mode.SIGHT) return
                val from = anchor
                val mode = if (p.mode == Mode.TEST) Mode.BEAT else p.mode
                session.select(p.copy(first = minOf(from ?: b, b), last = maxOf(from ?: b, b), mode = mode))
                anchor = if (from == null) b else null
            }
            val staff = Modifier.fillMaxWidth().weight(1f).let {
                if (!s.playing && pages.size > 1) it.scoreSwipes(layout, page) { index -> goToPage(index) }
                else it
            }
            val captions = remember(score, p.guided, s.hints, s.beat.takeIf { s.hints == 3 }) {
                when {
                    printed != null -> emptyMap()
                    p.guided -> p.material.associate {
                        val name = noteName(it.key)
                        it.beat to if (it.key in 60..71) name.dropLast(1) else name
                    }
                    s.hints == 3 -> mapOf(s.beat to p.notes.filter { it.beat == s.beat }
                        .joinToString(" · ") { it.finger.toString() })
                    else -> emptyMap()
                }
            }
            val overlay = ScoreOverlay(
                beat = s.beat.takeIf { s.showingBeat }, hand = p.hand,
                selection = (p.first..p.last).takeUnless { p.first == 1 && p.last == p.bars },
                focus = s.advice?.bar ?: s.bar.takeIf { s.paused },
                feedback = s.feedback, captions = captions,
                reserveCaptions = song && printed == null
            )
            val selectable = !s.inAttempt && p.mode != Mode.SIGHT
            PrintedStaff(score, overlay, pages, page, staff, if (selectable) ::selectBar else null,
                rowSize = layout.rowSize) { scoreReady = it }
            Column(
                Modifier.fillMaxWidth().controlPanelShadow()
                    .padding(horizontal = pad)
                    .padding(top = if (compact) 12.dp else 18.dp, bottom = if (showStages) 4.dp else 0.dp),
                verticalArrangement = Arrangement.spacedBy(gap)
            ) {
                if (s.hints==3 && !compact && !panel.screen) Box(Modifier.fillMaxWidth().height(116.dp),contentAlignment=Alignment.Center) {
                    KeyStrip(panel.input, hints = p.notes.filter { it.beat == s.beat }.map { it.key }.toSet())
                }
                if (s.result!=null) {
                    val bass=s.result.holds.takeIf { it.isNotEmpty() }?.joinToString("  ·  ") {
                        if(it < 0) "?" else String.format(java.util.Locale.forLanguageTag("ru"),"%.1f",it)
                    }
                    Text(s.result.summary + (if (bass!=null) "    " + (if(p.lesson==7) "Доли" else "Бас в долях") + "   $bass" else ""),
                        color=Ink,fontWeight=FontWeight.SemiBold,fontSize=16.sp)
                    if (p.lesson==20 && p.mode==Mode.SIGHT && !p.probe) {
                        Text(if (s.baselineSummary.isEmpty()) "Проба Г ещё не пройдена." else "Проба Г    ·    ${s.baselineSummary}",color=Muted)
                    }
                    if (p.lesson in 18..19) Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically) {
                        Text(if (p.lesson==18) "Вторая фраза короче по звучанию?" else "Вторая фраза громче?", color=Ink)
                        for (answer in listOf("Да","Нет","Пока не слышу")) TextButton(onClick={session.reflect(answer)}) {
                            Text(if(s.reflection==answer) "✓ $answer" else answer)
                        }
                    }
                    if (s.failures>=3 && !compact) Text("Попробуй медленнее или сделай перерыв.",color=Muted)
                }
                LessonControls(s, compact, showStages, beside, ::select) {
                    if (s.playing) {
                        MainButton("Пауза") { session.pause() }
                        if (p.mode.free && !p.timed) MainButton("Завершить") { session.finishFree() }
                        if (p.mode==Mode.WAIT && s.rest) MainButton("Дальше") { session.advance() }
                        else if (p.mode==Mode.WAIT && !song) TextButton(onClick={session.hint()}) { Text("Подсказка") }
                        if (p.listeningToMelody) ListenTempo(p,session)
                        else if (!p.mode.independent) Text("${if(song) p.stageName else p.mode.label}  ·  ${p.hand.label}" +
                            if(p.mode.timed || p.mode==Mode.LISTEN) "  ·  ${p.bpm} уд/мин" else "",color=Muted)
                    } else {
                        val action=when {
                            !available -> "К подключению"
                            s.paused && !p.mode.independent -> "Продолжить"
                            s.result!=null || s.listened -> "Повторить"
                            p.mode==Mode.LISTEN -> "Воспроизвести"
                            else -> "Начать"
                        }
                        MainButton(action, enabled = scoreReady) {
                            anchor=null
                            if (!available) { leave(); openConnection() } else session.start(s.paused)
                        }
                        if (p.listeningToMelody) ListenTempo(p,session)
                        if (s.paused) {
                            if (!p.mode.independent && available) TextButton(enabled=scoreReady,onClick={session.start()}) { Text("С начала") }
                            TextButton(onClick={
                                select(when {
                                    song -> p.copy(mode=Mode.WAIT,bpm=SLOW_TEMPO)
                                    p.mode==Mode.SIGHT -> initialPlan(p.lesson)
                                    else -> p
                                })
                            }) { Text("К разбору") }
                        }
                        val next=s.next
                        if (next!=null) {
                            val label=when {
                                song && next.mode==p.mode && next.bpm==p.bpm -> "Вся мелодия"
                                song && next.mode==Mode.WAIT -> "К разбору"
                                song && next.mode==Mode.BEAT -> "${next.stageName} · ${next.bpm} уд/мин"
                                next.mode==Mode.WAIT -> "Играть по нотам"
                                next.mode==Mode.FREE -> "В своём темпе"
                                next.mode==Mode.SIGHT -> if (s.seen>=3) "Повторить с листа" else "Читать с листа"
                                next.mode==Mode.LISTEN -> if (p.variant!=0) "К основному упражнению" else "Слушать обе руки"
                                next.exam -> "К проверке"
                                next.hand==Hand.LEFT && p.lesson==13 -> "Сыграть бас"
                                next.bpm!=p.bpm -> "${next.bpm} уд/мин"
                                else -> "${next.range} · ${next.hand.label}"
                            }
                            OutlinedButton(onClick={select(next)},modifier=Modifier.heightIn(min=48.dp)) { Text(label) }
                        }
                        val issue=s.advice
                        if (issue!=null && (song || s.result?.ok==false)) OutlinedButton(enabled=scoreReady,onClick={
                            play(p.copy(mode=if(p.beginner || song) Mode.WAIT else Mode.BEAT,
                                bpm=if(song) SLOW_TEMPO else p.bpm, hand=if(issue.priority==2) Hand.LEFT else p.hand,first=issue.bar,last=issue.bar))
                        },modifier=Modifier.heightIn(min=48.dp)) { Text("Повторить такт ${issue.bar}") }
                        if (s.paused) return@LessonControls
                        if (song) {
                            if (completed) OutlinedButton(onClick={catalog(true)}) { Text("К мелодиям") }
                            if (p.first!=1 || p.last!=p.bars) {
                                if (next?.first!=1 || next.last!=p.bars) TextButton(onClick={select(p.copy(first=1,last=p.bars))}) { Text("Вся мелодия") }
                            }
                            if (p.timed) Text("${p.bpm} уд/мин",color=Muted)
                        } else if (p.mode==Mode.SIGHT) {
                            OutlinedButton(onClick={select(p.check(s.seen%3+1))},modifier=Modifier.heightIn(min=48.dp)) {
                                Text(if(s.seen>=3) "Повторить другой" else if(p.probe) "К чтению с листа" else "Другой пример")
                            }
                            if (s.result?.ok==true && p.lesson<20) TextButton(onClick={session.open(p.lesson+1)}) { Text("Следующий урок") }
                            else if (p.lesson==20) TextButton(onClick={catalog(false)}) { Text("К урокам") }
                        } else if (p.mode!=Mode.TEST) {
                            if (!p.single) Box {
                                OutlinedButton(onClick={options=true},modifier=Modifier.heightIn(min=48.dp)) {
                                    Text(p.hand.label)
                                    Icon(Icons.Default.ArrowDropDown,null)
                                }
                                DropdownMenu(expanded=options,onDismissRequest={options=false}) {
                                    Hand.values().forEach { hand ->
                                        DropdownMenuItem(text={Text(hand.label)},onClick={options=false;select(p.copy(hand=hand))})
                                    }
                                }
                            }
                            if (p.mode.timed || p.mode==Mode.LISTEN) {
                                TempoControl(p.bpm, 40..120, step = 5) { delta ->
                                    select(p.copy(bpm = p.bpm + delta))
                                }
                            }
                            if (p.first!=1 || p.last!=p.bars) TextButton(onClick={select(p.copy(first=1,last=p.bars))}) { Text("Вся пьеса") }
                            if (p.mode==Mode.BEAT) TextButton(onClick={session.toggleLoop()}) { Text(if(s.loop) "Повтор ✓" else "По кругу") }
                        } else Text("${p.hand.label}   ·   ${p.bpm} уд/мин",color=Muted)

                    }
                }
            }
        }
    }
}

// На невысоком экране оставляем место для нот и клавиш, размещая действия рядом с режимами.
@Composable
private fun LessonControls(
    state: LessonState, compact: Boolean, showStages: Boolean, beside: Boolean,
    select: (Plan) -> Unit, actions: @Composable RowScope.() -> Unit
) {
    @Composable fun Actions(modifier: Modifier) {
        Row(modifier.horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp), content = actions)
    }
    if (beside) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(.59f)) { StageSelector(state, compact, select) }
            Actions(Modifier.weight(.41f))
        }
    } else {
        if (showStages) StageSelector(state, compact, select)
        Actions(Modifier.fillMaxWidth())
    }
}

@Composable
private fun ListenTempo(plan: Plan, session: LessonSession) {
    TempoControl(plan.bpm, MIN_LISTEN_BPM..plan.maxListenBpm, LISTEN_STEP) { delta ->
        session.changeListenTempo(delta)
    }
    if (plan.bpm != plan.item.target) {
        TextButton(onClick = { session.changeListenTempo(0) }) { Text("Обычный · ${plan.item.target}") }
    }
}

@Composable
private fun TempoControl(bpm: Int, range: IntRange, step: Int, onChange: (Int) -> Unit) {
    val colors = IconButtonDefaults.iconButtonColors(contentColor = Accent)
    Row(
        Modifier.heightIn(min = 50.dp).border(ButtonDefaults.outlinedButtonBorder, ButtonDefaults.shape),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            colors = colors, enabled = bpm > range.first, onClick = { onChange(-step) },
            modifier = Modifier.semantics { contentDescription = "Медленнее" }
        ) {
            Text("−", fontSize = 24.sp)
        }
        Text("$bpm уд/мин", color = Ink, fontWeight = FontWeight.SemiBold)
        IconButton(colors = colors, enabled = bpm < range.last, onClick = { onChange(step) }) {
            Icon(Icons.Default.Add, "Быстрее")
        }
    }
}

@Composable
private fun MainButton(label:String, enabled:Boolean=true, action:()->Unit) {
    Button(onClick=action,enabled=enabled,colors=actionButtonColors(),modifier=Modifier.heightIn(min=50.dp)) {
        Text(label,fontSize=17.sp,fontWeight=FontWeight.SemiBold)
    }
}

private fun Modifier.controlPanelShadow() = drawBehind {
    val height = minOf(5.dp.toPx(), size.height * .11f)
    if (height > 0f) {
        drawRect(
            Brush.verticalGradient(
                0f to Ink.copy(alpha = .06f),
                .35f to Ink.copy(alpha = .02f),
                1f to Ink.copy(alpha = 0f),
                endY = height
            ),
            size = Size(size.width, height)
        )
    }
}

@Composable
private fun StageSelector(state: LessonState, compact: Boolean, select: (Plan) -> Unit) {
    val p = state.plan
    val song = p.melody != null
    val stages = if (song) p.melodyStages(state.listenBpm) else {
        val modes = if (p.beginner) listOf(Mode.LISTEN, Mode.WAIT, Mode.FREE, Mode.SIGHT)
            else Mode.values().toList()
        modes.map { mode ->
            when (mode) {
                Mode.TEST -> p.check()
                Mode.SIGHT -> p.check(if (p.mode == mode && !p.probe) p.variant else state.seen % 3 + 1)
                else -> p.copy(
                    mode = mode, variant = 0,
                    first = if (p.variant != 0) 1 else p.first,
                    last = if (p.variant != 0) p.item.bars else p.last
                )
            }
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            for (stage in stages) {
                val chosen = if (song) p == stage else p.mode == stage.mode && !p.probe
                StageTab(if (song) stage.stageName else stage.mode.label, chosen) { select(stage) }
            }
            if (p.lesson == 20) StageTab("Проба Г", p.probe) { select(p.check(4)) }
        }
        Text(
            text = p.modeDescription(),
            color = Muted,
            fontSize = if (compact) 13.sp else 14.sp,
            lineHeight = if (compact) 17.sp else 19.sp,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(bottom = 2.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
}

@Composable
private fun StageTab(label: String, chosen: Boolean, onClick: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val hovered by interactions.collectIsHoveredAsState()
    val focused by interactions.collectIsFocusedAsState()
    val background = when {
        pressed -> Plum
        hovered || focused -> Accent
        chosen -> Beret.copy(alpha = .16f)
        else -> Color.Transparent
    }
    val foreground = when {
        pressed || hovered || focused -> Color.White
        chosen -> Ink
        else -> Accent
    }
    Box(
        Modifier.selectable(
            selected = chosen, role = Role.Tab, onClick = onClick,
            interactionSource = interactions, indication = null
        )
            .heightIn(min = 48.dp)
            .padding(top = 6.dp, bottom = 2.dp)
            .background(background, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label, color = foreground, fontSize = 15.sp,
            fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}
