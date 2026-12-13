package ru.piano.check

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
private fun InfoDialog(title: String, close: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    AlertDialog(
        onDismissRequest = close,
        containerColor = Color.White,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp), content = body)
        },
        confirmButton = {
            TextButton(onClick = close, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Закрыть", fontSize = 17.sp)
            }
        },
    )
}

@Composable
internal fun HelpDialog(close: () -> Unit) {
    InfoDialog("Как подключить фортепиано", close) {
        Text("1. Включи инструмент. Выбери один тембр фортепиано и отключи транспонирование.", fontSize = 16.sp)
        Text("2. Соедини планшет и инструмент USB-кабелем для передачи данных. На инструменте выбери разъём для MIDI. Он может называться USB TO HOST.", fontSize = 16.sp)
        Text("3. Если в настройках планшета есть переключатель OTG, включи его. Если Android запросит доступ к инструменту, разреши приложению получать ноты.", fontSize = 16.sp)
        Text("4. Выбери инструмент, если их несколько. Нажми и отпусти среднее до. Это до первой октавы, MIDI 60.", fontSize = 16.sp)
        Text("Нет сигнала? Проверь кабель и канал MIDI, закрой другие музыкальные приложения и повтори поиск.", fontSize = 16.sp)
        HorizontalDivider()
        Text("Звук рояля · Salamander Grand Piano v3, Alexander Holm. Записи обрезаны, выровнены по громкости и преобразованы в стерео 24 кГц.\nhttps://archive.org/details/SalamanderGrandPianoV3\nhttps://creativecommons.org/licenses/by/3.0/", color = Muted, fontSize = 13.sp)
    }
}

@Composable
internal fun DeviceDialog(devices: List<Instrument>, close: () -> Unit, select: (Int) -> Unit) {
    InfoDialog("Выбери инструмент", close) { DeviceList(devices, select) }
}

@Composable
internal fun DeviceList(devices: List<Instrument>, select: (Int) -> Unit) {
    devices.forEach { device ->
        OutlinedButton(onClick = { select(device.id) }, modifier = Modifier.fillMaxWidth()
            .padding(bottom = 6.dp).heightIn(min = 52.dp)) {
            Text("${device.name}  ·  № ${device.id}", fontSize = 16.sp)
        }
    }
}

@Composable
internal fun JournalDialog(input: InputCheck, close: () -> Unit) {
    InfoDialog("Журнал MIDI", close) {
        Text("Показаны последние 32 события текущей проверки, новые сверху. Задержка измеряется от метки MIDI до приёма в приложении.", color = Muted)
        if (input.history.isEmpty()) Text("Жду ноты или педаль.")
        input.history.forEach { entry ->
            val event = entry.event
            val note = "${noteName(event.number)} · ${event.number}"
            val title = when (event.action) {
                Action.DOWN -> "↓  ${note} · сила ${event.value}" + if (entry.interrupted) " · повтор без отпускания" else ""
                Action.UP -> "↑  ${note} · отпущена"
                Action.PEDAL -> "CC64 · ${event.value} · педаль " + if (event.value >= 64) "нажата" else "отпущена"
            }
            val timing = when {
                !event.hasTimestamp -> "время приёма, нет метки MIDI"
                event.arrivalNanos < event.timeNanos -> "метка MIDI позже приёма"
                else -> String.format(Locale("ru"), "задержка %.2f мс", (event.arrivalNanos - event.timeNanos) / 1e6)
            }
            Column {
                Text(title, fontWeight = FontWeight.Medium, color = Ink, fontSize = 16.sp)
                Text("Канал ${event.channel} · ${timing}", color = Muted)
            }
        }
    }
}
