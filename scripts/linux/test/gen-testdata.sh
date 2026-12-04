#!/bin/sh
# Тестовые звуки для smoke-теста Playly: синус 30 с в каждом формате, который проверяет тест.
# Запускается при сборке образа инструментов (отдельная стадия с ffmpeg — в сам тестовый образ ffmpeg не попадает).
set -eu
out=${1:-/testdata}
mkdir -p "$out"
tone() { # частота, файл, кодек и параметры
  f=$1; file=$2; shift 2
  ffmpeg -hide_banner -loglevel error -f lavfi -i "sine=frequency=$f:sample_rate=44100:duration=30" \
    -af "volume=-10dB,aformat=channel_layouts=stereo" \
    -metadata title="Tone $(echo "$file" | sed 's/.*\.//')" -metadata artist="Playly Test" "$@" "$out/$file"
}
tone 440 tone.mp3 -c:a libmp3lame -b:a 128k
tone 523 tone.flac -c:a flac
tone 587 tone.m4a -c:a aac -b:a 128k
tone 659 tone.ogg -c:a libvorbis -q:a 4
tone 698 tone.opus -c:a libopus -b:a 96k -ar 48000
tone 784 tone.wav -c:a pcm_s16le
ls -la "$out"
