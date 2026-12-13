package ru.piano.check

import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Green = Color(0xFF13674E)
private val Amber = Color(0xFF884707)

@Composable
internal fun ConnectionScreen(panel: Panel, midi: MidiController, close: () -> Unit) {
    BackHandler(onBack = close)
    var help by remember { mutableStateOf(false) }
    var journal by remember { mutableStateOf(false) }
    var choose by remember { mutableStateOf(false) }
    val listening = panel.link == Link.LISTENING
    BoxWithConstraints(Modifier.fillMaxSize().duckBackground(DuckPattern.MENU), contentAlignment = Alignment.TopCenter) {
        val compact = maxWidth >= 660.dp && maxHeight < 560.dp
        val wide = maxWidth >= 800.dp || compact
        val contentPadding = if (maxWidth > 1000.dp) 44.dp else 28.dp
        val inset = if (wide && !compact) 40.dp else 18.dp
        val topInset = when {
            compact -> 6.dp
            wide -> 24.dp
            else -> 12.dp
        }
        Column(
            Modifier.widthIn(max = 1232.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight).padding(horizontal = inset, vertical = topInset)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = close) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "На главную", tint = Ink)
                }
                Text("Подключение MIDI", Modifier.weight(1f), fontSize = if (wide) 24.sp else 20.sp,
                    fontWeight = FontWeight.Bold, color = Ink)
                MidiHelpButton { help = true }
            }
            Spacer(Modifier.height(if (compact) 8.dp else 20.dp))
            Spacer(Modifier.weight(1f))
            val shape = RoundedCornerShape(if (wide) 32.dp else 24.dp)
            val card = Modifier.fillMaxWidth().clip(shape).background(Color.White).border(1.dp, LilacStrong, shape)
            if (wide) {
                Row(card.height(IntrinsicSize.Min)) {
                    InstrumentPanel(panel, Modifier.weight(if (compact) .9f else 1.05f).fillMaxHeight()
                        .heightIn(min = if (compact) 250.dp else 400.dp), compact)
                    Instructions(panel, midi, Modifier.weight(1f).align(Alignment.CenterVertically)
                        .padding(horizontal = contentPadding, vertical = if (compact) 14.dp else contentPadding), compact)
                }
            } else {
                Column(card) {
                    InstrumentPanel(panel, Modifier.fillMaxWidth())
                    Instructions(panel, midi, Modifier.fillMaxWidth().padding(24.dp))
                }
            }
            if (!compact) Spacer(Modifier.height(12.dp))
            if (listening || panel.link == Link.ERROR) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val name = panel.selected?.name ?: "USB MIDI"
                    Text(name, Modifier.weight(1f).padding(start = 4.dp), color = Muted, fontSize = 16.sp)
                    if (panel.devices.size > 1) {
                        TextButton(onClick = { choose = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(if (wide) "Другой инструмент" else "Выбрать")
                        }
                    }
                    if (listening) LinkButton("Журнал MIDI", Icons.AutoMirrored.Filled.List) { journal = true }
                }
            }
            Spacer(Modifier.weight(1f))
        }
    }
    if (help) HelpDialog { help = false }
    if (journal && listening) JournalDialog(panel.input) { journal = false }
    if (choose && panel.devices.size > 1) DeviceDialog(panel.devices, { choose = false }) {
        choose = false
        midi.select(it)
    }
    LaunchedEffect(panel.link, panel.devices.size) {
        if (!listening) journal = false
        if (panel.devices.size <= 1) choose = false
    }
}

@Composable
private fun InstrumentPanel(panel: Panel, modifier: Modifier, compact: Boolean = false) {
    val input = panel.input
    Column(
        modifier.background(Lilac).padding(horizontal = 22.dp, vertical = if (compact) 10.dp else 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (panel.link != Link.LISTENING) {
            Column(Modifier.widthIn(max = if (compact) 335.dp else 520.dp)) {
                CableDiagram()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                    PortCaption("Планшет", "USB · OTG")
                    PortCaption("Фортепиано", "USB MIDI")
                }
            }
        } else {
            val notes = input.held.sorted().ifEmpty { listOfNotNull(input.lastNote) }
            val label = when {
                input.held.isNotEmpty() -> "Нажатые клавиши"
                notes.isNotEmpty() -> "Клавиша отпущена"
                else -> "Найди клавишу"
            }
            Text(label, color = Muted, fontSize = 16.sp)
            val displayed = notes.ifEmpty { listOf(MIDDLE_C) }
            Text(displayed.joinToString("  ") { noteName(it) }, color = Ink, textAlign = TextAlign.Center,
                fontSize = if (displayed.size == 1) 40.sp else 26.sp, lineHeight = 44.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 5.dp))
            Text("MIDI " + displayed.joinToString(" · "), fontSize = 17.sp, color = Accent,
                fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(if (compact) 8.dp else 24.dp))
            KeyStrip(input)
            Spacer(Modifier.height(if (compact) 8.dp else 16.dp))
            val detail = when {
                input.channel != null -> "Канал ${input.channel}"
                else -> "Слушаю все каналы"
            }
            val pedal = when (input.pedal) {
                true -> "   •   Педаль нажата"
                false -> "   •   Педаль отпущена"
                null -> ""
            }
            Text(detail + pedal, color = Muted, textAlign = TextAlign.Center, fontSize = 16.sp)
        }
    }
}

@Composable
private fun PortCaption(device: String, port: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(device, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = Ink)
        Text(port, fontSize = 15.sp, color = Muted)
    }
}

@Composable
private fun LinkButton(text: String, icon: ImageVector, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
        Icon(icon, null, Modifier.size(21.dp))
        Spacer(Modifier.width(7.dp))
        Text(text, fontSize = 16.sp)
    }
}

@Composable
private fun Instructions(panel: Panel, midi: MidiController, modifier: Modifier, compact: Boolean = false) {
    val input = panel.input
    val link = panel.link
    val ready = input.verified
    val busy = link == Link.OPENING || link == Link.SEARCHING
    val waiting = link == Link.LISTENING && !ready
    val badge = when {
        ready -> if (input.chord.isEmpty()) "Есть сигнал" else "Готово"
        busy -> "Поиск MIDI"
        waiting -> if (MIDDLE_C in input.held) "Жду отпускания" else "Жду нажатия"
        link == Link.CHOOSE -> "Найдено несколько устройств"
        link == Link.LOST -> "Связь потеряна"
        link == Link.ERROR || link == Link.UNSUPPORTED -> "MIDI недоступен"
        else -> "Нет подключения"
    }
    val (heading, hint) = instruction(panel)
    Column(modifier, verticalArrangement = Arrangement.Center) {
        val color = when {
            ready -> Green
            waiting || busy || link == Link.CHOOSE -> Accent
            else -> Amber
        }
        Row(Modifier.background(color.copy(alpha = .09f), RoundedCornerShape(32.dp))
            .padding(horizontal = 13.dp, vertical = 7.dp).semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically) {
            Icon(if (ready) Icons.Default.Check else Icons.Default.Info, null, Modifier.size(18.dp), tint = color)
            Spacer(Modifier.width(7.dp))
            Text(badge, color = color, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(if (compact) 8.dp else 18.dp))
        Text(heading, Modifier.semantics { heading() }, fontWeight = FontWeight.Bold,
            fontSize = if (compact) 24.sp else 31.sp, lineHeight = if (compact) 28.sp else 37.sp, color = Ink)
        Spacer(Modifier.height(if (compact) 6.dp else 12.dp))
        Text(hint, fontSize = if (compact) 16.sp else 18.sp, lineHeight = if (compact) 22.sp else 26.sp, color = Muted)
        Spacer(Modifier.height(if (compact) 12.dp else 22.dp))
        when {
            busy -> LinearProgressIndicator(Modifier.fillMaxWidth())
            link == Link.CHOOSE -> DeviceList(panel.devices) { midi.select(it) }
            ready -> {
                SoundControls(panel.sound, midi)
                TextButton(onClick = { midi.retry() }, modifier = Modifier.heightIn(min = 48.dp),
                    enabled = !panel.sound.playing) {
                    Text("Проверить заново", fontSize = 16.sp)
                }
            }
            else -> LinkButton(
                when {
                    link == Link.MISSING -> "Проверить"
                    waiting -> "Переподключить"
                    else -> "Повторить поиск"
                }, Icons.Default.Refresh
            ) { midi.retry() }
        }
    }
}

@Composable
private fun PrimaryAction(text: String, icon: ImageVector, action: () -> Unit) {
    Button(onClick = action, colors = actionButtonColors(), shape = RoundedCornerShape(16.dp), modifier = Modifier.heightIn(min = 56.dp),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp)) {
        Icon(icon, null, Modifier.size(23.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, fontSize = 18.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SoundControls(sound: Sound, midi: MidiController) {
    val message = when (sound) {
        Sound.QUESTION -> "Было слышно фортепиано?"
        Sound.INSTRUMENT -> "Слушай четыре ноты на фортепиано."
        Sound.TABLET -> "Выход MIDI недоступен. Пример звучит на планшете."
        Sound.LOCAL_END -> "Пример прозвучал на планшете. Звук фортепиано не проверен."
        Sound.HEARD -> "Звук фортепиано подтверждён."
        Sound.SILENT -> "Проверь громкость на инструменте и подключение наушников."
        Sound.FAILED -> "Не удалось проиграть пример. Проверь соединение и громкость."
        Sound.IDLE -> null
    }
    if (message != null) {
        Text(message, Modifier.padding(bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
            fontSize = 17.sp, color = if (sound == Sound.HEARD) Green else Ink)
    }
    when {
        sound.playing -> PrimaryAction("Остановить", Icons.Default.Close) { midi.stopSound() }
        sound == Sound.QUESTION -> Row(verticalAlignment = Alignment.CenterVertically) {
            PrimaryAction("Да", Icons.Default.Check) { midi.heard(true) }
            TextButton(onClick = { midi.heard(false) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Нет", fontSize = 18.sp)
            }
        }
        else -> PrimaryAction("Проверить звук", Icons.Default.PlayArrow) { midi.testSound() }
    }
}
