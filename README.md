<div align="center">

<img src="app-icon.png" alt="Иконка Playly" width="112">

# Playly

**Аудиоплеер для локальной музыкальной библиотеки под Windows и Linux.**<br>
Твоя музыка, твои плейлисты и твоя статистика — всё хранится на твоём компьютере.

[![Последний релиз](https://img.shields.io/github/v/release/Aurum2347/Playly?style=for-the-badge&label=%D1%80%D0%B5%D0%BB%D0%B8%D0%B7&color=8b5cf6)](https://github.com/Aurum2347/Playly/releases/latest)
[![Windows](https://img.shields.io/badge/Windows-10%20%7C%2011-0078D6?style=for-the-badge&logo=windows&logoColor=white)](https://github.com/Aurum2347/Playly/releases/latest)
[![Linux](https://img.shields.io/badge/Linux-AppImage%20%7C%20deb%20%7C%20rpm-FCC624?style=for-the-badge&logo=linux&logoColor=black)](https://github.com/Aurum2347/Playly/releases/latest)

[⬇️ Скачать](https://github.com/Aurum2347/Playly/releases/latest) • [🌐 Сайт проекта](https://aurum2347.github.io/Playly/) • [💬 Telegram-канал](https://t.me/aurums2347)

<br>

<img src=".github/screenshots/2.1/nowplaying.webp" alt="Экран «Сейчас играет»: обложка, фон в цветах обложки и визуализатор" width="100%">

</div>

---

## ✨ Возможности

- 🎵 **Локальная библиотека** — MP3, FLAC, M4A, AAC, OGG, Opus, WAV, AIFF. Редкие форматы и звук из видео проигрываются через FFmpeg, исходный файл не меняется.
- 📃 **Плейлисты** — свои обложки и баннеры, сортировка, поиск и действия сразу с несколькими треками.
- 🎤 **Тексты песен** — синхронные LRC-тексты, текущая строка подсвечивается в такт музыке.
- 🎚 **Эквалайзер на 15 полос** — готовые пресеты и свои настройки. Кроссфейд и плавные переходы между треками.
- 🪟 **Мини-плеер** — компактное окно, чтобы управлять музыкой, не открывая Playly.
- 🎨 **Оформление** — светлая и тёмная тема, цвет акцента, фоны с картинкой, GIF или видео.
- 👤 **Профиль и статистика** — время прослушивания, история, серия дней подряд, Discord Rich Presence и режим стримера.
- 📦 **Перенос треков** — файл `.playly` переносит треки с обложками и текстами на другой компьютер.
- 🌍 **44 языка интерфейса** — 38 официальных и 6 шуточных, с поддержкой письма справа налево.
- 🔄 **Без установщика** — `Playly.exe` сам устанавливается и сам обновляется.

## 🖥 Интерфейс

<table>
  <tr>
    <td width="50%"><img src=".github/screenshots/2.1/home.webp" alt="Главная: недавно прослушанное и любимые подборки"></td>
    <td width="50%"><img src=".github/screenshots/2.1/tracks.webp" alt="Все треки: поиск, сортировка и выделение нескольких треков"></td>
  </tr>
  <tr>
    <td><img src=".github/screenshots/2.1/playlist.webp" alt="Плейлист с обложкой и баннером"></td>
    <td><img src=".github/screenshots/2.1/lyrics.webp" alt="Синхронный текст песни"></td>
  </tr>
  <tr>
    <td><img src=".github/screenshots/2.1/equalizer.webp" alt="Эквалайзер и пресеты"></td>
    <td><img src=".github/screenshots/2.1/mini.webp" alt="Мини-плеер"></td>
  </tr>
  <tr>
    <td><img src=".github/screenshots/2.1/themes.webp" alt="Светлая тема и выбор оформления"></td>
    <td><img src=".github/screenshots/2.1/languages.webp" alt="Английский интерфейс и выбор языка"></td>
  </tr>
</table>

<sub>Треки на скриншотах — старые записи, тексты песен на них заменены выдуманными строками.</sub>

---

## 🚀 Установка

**Windows 10 и 11**

1. Скачай `Playly.exe` со страницы [последнего релиза](https://github.com/Aurum2347/Playly/releases/latest).
2. Запусти его. Playly установится сам, отдельный установщик не нужен.
3. Дальше Playly обновляется сам.

*WebView2 обычно уже есть в системе.*

**Linux (x86_64)**

Скачай со страницы релиза пакет под свой дистрибутив:

| Пакет | Для каких систем | Обновления |
|---|---|---|
| `.AppImage` | любой дистрибутив с GTK3 | обновляется сам |
| `.deb` | Ubuntu 22.04+, Debian 12+ | вручную со страницы релиза |
| `.rpm` | Fedora, openSUSE Tumbleweed | вручную со страницы релиза |

Особенности Linux-версии и сборка пакетов — в разделе [Linux](#linux) ниже.

## 🔒 Приватность и данные

Playly не собирает данные и не требует аккаунта. Библиотека, плейлисты, настройки и профиль хранятся **только на твоём компьютере**. Интернет нужен лишь для проверки обновлений и Discord Rich Presence.

> **Где лежат данные:**
> - Windows: `%AppData%\com.playly.player\playly`
> - Linux: `~/.local/share/com.playly.player/playly`
>
> Хочешь начать с чистого листа или удалить все следы — просто удали эту папку.

---

## 🛠 Сборка из исходников

Нужны [Node.js](https://nodejs.org) 20+ и [Rust](https://rustup.rs) (stable).

```bash
npm install
npm run tauri dev     # запуск в режиме разработки
npm run tauri build   # релизная сборка
```

### Linux

Пакеты `.AppImage`, `.deb` и `.rpm` (x86_64) собираются в Docker с любой ОС — ставить зависимости WebKitGTK на свою машину не нужно:

```bash
npm run build:linux              # пакеты в release-linux/ (сборка в Ubuntu 22.04)
npm run build:linux -- --check   # только cargo clippy и cargo test под Linux
npm run test:linux -- --distro ubuntu-24.04 --pkg deb --runs 2
```

`test:linux` ставит пакет в чистый контейнер дистрибутива и проверяет запуск под Xvfb, окно, трей, повторный запуск, интерфейс и IPC через WebDriver, звук всех форматов (MP3, FLAC, M4A, OGG, Opus, WAV), MPRIS, арабский и CJK, удаление пакета. Проверены: Ubuntu 22.04 и 24.04, Debian 12 (`.deb`), Fedora и openSUSE Tumbleweed (`.rpm`), AppImage на них же и на Arch. Список: `npm run test:linux -- --list`.

Сборка на самой Linux-машине (Debian / Ubuntu 22.04+):

```bash
sudo apt install libwebkit2gtk-4.1-dev libayatana-appindicator3-dev librsvg2-dev \
  libssl-dev libxdo-dev build-essential curl wget file \
  gstreamer1.0-plugins-base gstreamer1.0-plugins-good gstreamer1.0-libav
npm run tauri build
```

Fedora: `webkit2gtk4.1-devel libayatana-appindicator-gtk3-devel librsvg2-devel openssl-devel libxdo-devel gstreamer1-plugins-base gstreamer1-plugins-good`.

Звук в WebKitGTK идёт через GStreamer: `.deb` и `.rpm` ставят нужные плагины зависимостями (без `gstreamer*-plugins-*` и libav часть форматов — MP3, AAC/M4A — не заиграет), AppImage везёт плагины с собой. AppImage рассчитан на рабочий стол с GTK3 и Mesa (libEGL, libgbm): на голой системе без них он не запустится.

Особенности Linux-версии:
- у иконки в трее меню («Открыть Playly», «Мини-плеер», «Выйти») — щелчков по иконке Linux не передаёт; в GNOME для трея нужно расширение AppIndicator, без него закрытие окна сворачивает Playly;
- обновляется сама только AppImage, `.deb` и `.rpm` — вручную со страницы релиза (Playly покажет ссылку);
- выбор устройства вывода звука WebKitGTK не поддерживает — звук идёт в системное устройство по умолчанию;
- «Сейчас играет» и медиаклавиши — через MPRIS (плеер Playly). WebKitGTK публикует и свой плеер для `<audio>` — в апплете он может стоять вторым, выключить его нельзя;
- для китайского, японского и корейского нужны системные шрифты CJK: `.deb` и `.rpm` их рекомендуют (fonts-noto-cjk), с AppImage — поставить самому.

<details>
<summary><b>Проверки и технические детали</b></summary>

<br>

- `npm test` — регрессии миграции EQ, LRC, масштаба и версии; `npm run lint` и `npm run build` проверяют frontend.
- `cargo test --manifest-path src-tauri/Cargo.toml --bin app` — атомарная замена JSON, сохранность файла при ошибке тегов, Unicode-теги.
- `powershell -NoProfile -ExecutionPolicy Bypass -File scripts/test-update.ps1` — восстановление после неудачного обновления на Windows. Тест запускает изолированные фиктивные приложения: исправный запуск подтверждает обновление, неисправный exe заменяется резервной копией. Реальные файлы приложения тест не трогает.
- История хранит последние 10 000 запусков треков. Ctrl+0 возвращает масштаб к 100%.
- Для форматов, которые WebView не воспроизводит, FFmpeg создаёт временный WAV только для воспроизведения и удаляет его после чтения. Декодирование ограничено двумя минутами.

</details>

---

<div align="center">

[![Telegram](https://img.shields.io/badge/Telegram-2CA5E0?style=for-the-badge&logo=telegram&logoColor=white)](https://t.me/aurums2347)

</div>
