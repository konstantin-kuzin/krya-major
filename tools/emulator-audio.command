#!/bin/zsh
set -eu

# При запуске из Finder пути к Homebrew и Android SDK могут отсутствовать.
export PATH="$PATH:/opt/homebrew/bin:/usr/local/bin:${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools"
if ! command -v adb >/dev/null || ! command -v scrcpy >/dev/null; then
    echo "Для вывода звука нужны adb из Android SDK и scrcpy из Homebrew." >&2
    exit 1
fi

devices=$(adb devices)
emulators=$(echo "$devices" | awk '$1 ~ /^emulator-[0-9]+$/ && $2 == "device" {print $1}')
if [[ -z "$emulators" ]]; then
    echo "Запустите эмулятор в Android Studio и дождитесь загрузки Android." >&2
    exit 1
fi

serial=${1:-}
if [[ -z "$serial" && "$emulators" == *$'\n'* ]]; then
    echo "Запущено несколько эмуляторов. Укажите нужный при запуске в Терминале." >&2
    for device in ${(f)emulators}; do
        echo "  ${(q)0} $device" >&2
    done
    exit 1
fi
serial=${serial:-$emulators}
if ! echo "$emulators" | grep -Fxq -- "$serial"; then
    echo "Эмулятор $serial недоступен." >&2
    exit 1
fi

echo "Весь звук $serial пойдёт через Mac. Для возврата к обычному выводу нажмите Control+C."
exec scrcpy -s "$serial" --no-window --no-video --no-control \
    --audio-source=output --audio-codec=raw --audio-buffer=30
