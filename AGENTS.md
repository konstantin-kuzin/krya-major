# FortePony · ориентиры для LLM

Автономное приложение для обучения игре на фортепиано. Один Android-модуль `:app`, Kotlin, Jetpack Compose, Material 3. Минимальный API 30. Интерфейс и документация на русском языке.

[Руководство разработчика](ARCHITECTURE.md) · [Сценарии пользователя и сборка](README.md) · [Код](app/src/main/java/ru/piano/check/) · [Тесты](app/src/test/java/ru/piano/check/)

## Как устроен код

- `MainActivity` создаёт `MidiController`. Навигация в `PianoApp` внутри `LessonScreen.kt`. Compose читает `Panel`, `LessonState` и `Training` через `StateFlow`.
- USB MIDI проходит через `MidiStream` и `InputCheck`, экранные касания — через `PianoKeys.changes`. Оба источника дают `MidiEvent`. Команды и события сессий обрабатывает `worker` контроллера.
- `Course.kt` и `Melodies.kt` задают `Study`. `Plan` выбирает ноты, такты, руку и темп. `LessonSession` ведёт попытку, `Performance` собирает нажатия, `assess` в `Lesson.kt` оценивает игру. Для зачёта нужны `plan.exam && result.ok`.
- Тренажёры используют `Drill`, `Exercise` и `Attempt` из `Trainer.kt`. За этапы и статистику отвечает `TrainerSession`.
- `LessonAudio` управляет примерами и метрономом. Потоковый звук клавиш идёт через `KeyboardAudio`. Банк записей читает `PianoSamples`.

## Что учитывать при изменениях

- Для событий используйте монотонные часы (`System.nanoTime()`) и наносекунды. `Tone.beat` — шаг сетки от нуля, такты считаются с единицы. Используйте `Plan.slot`, `startOf` и `barAt`. Учитывайте переменный размер и лиги в `PrintedScore.passage`.
- Сохраняйте совместимость `SharedPreferences`. История привязана к ID урока или мелодии, настройки и статистика — к именам `Mode`, `Hand` и `Drill`. При их изменении предусмотрите миграцию.
- Уроки правьте в `Course.kt`. Экспортёр `tools/export_scores.py` перезаписывает `scores/`. Для печатных мелодий сверяйте Kotlin-разметку с PNG в `app/src/main/assets/`.
- После правок кода запустите из корня `./gradlew :app:assembleDebug :app:testDebugUnitTest`. Для изменений ввода, звука или интерфейса укажите отдельно, что проверено на эмуляторе и на физическом устройстве.
