<div align="center">

<img src="app-icon.png" alt="Иконка Playly" width="112">

# Playly для Android

**Офлайн-плеер для музыки, которая лежит на телефоне.**<br>
Без аккаунта, без рекламы и без интернета — у приложения нет даже разрешения на выход в сеть.

[![Android](https://img.shields.io/badge/Android-9%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](#-установка)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](#-сборка-из-исходников)
[![Версия](https://img.shields.io/badge/%D0%B2%D0%B5%D1%80%D1%81%D0%B8%D1%8F-2.1-8b5cf6?style=for-the-badge)](#-возможности)

[🖥 Версия для ПК](https://github.com/Aurum2347/Playly) • [🌐 Сайт проекта](https://aurum2347.github.io/Playly/) • [💬 Telegram-канал](https://t.me/aurums2347)

<br>

<img src=".github/screenshots/android-2.1/home.webp" alt="Главная Playly для Android" width="440">

</div>

---

## ✨ Возможности

- 📁 **Своя медиатека** — выбери одну или несколько папок с музыкой, Playly сам найдёт треки, обложки и теги.
- ▶️ **Плеер с обложками** — визуализатор, жесты по обложке, управление из шторки уведомлений, с экрана блокировки и с виджета.
- 🎤 **Тексты песен** — встроенные и синхронные LRC-тексты, полноэкранный режим и редактор текста.
- 🎚 **Эквалайзер на 15 полос** — готовые пресеты, своя кривая и живой спектр. Кроссфейд между треками.
- ⏱ **Таймер сна и скорость** — музыка плавно стихает в конце, скорость меняется без смены высоты тона.
- 📃 **Плейлисты и избранное** — свой порядок, обложки, поиск с историей, выделение и действия с несколькими треками сразу.
- 🏷 **Порядок в библиотеке** — редактор тегов и поиск дубликатов.
- 📊 **Статистика** — что и сколько ты слушаешь.
- 🎨 **Оформление** — темы, свой цвет или градиент акцента, обои и частицы на фоне.
- 📦 **Перенос треков** — файл `.playly` переносит треки с обложками и текстами между телефоном и ПК.
- 🌍 **44 языка интерфейса** — 38 официальных и 6 шуточных, язык меняется без перезапуска.

## 📱 Интерфейс

<table>
  <tr>
    <td width="50%"><img src=".github/screenshots/android-2.1/player.webp" alt="Плеер с обложкой"></td>
    <td width="50%"><img src=".github/screenshots/android-2.1/lyrics.webp" alt="Синхронный текст песни"></td>
  </tr>
  <tr>
    <td><img src=".github/screenshots/android-2.1/equalizer.webp" alt="Эквалайзер на 15 полос"></td>
    <td><img src=".github/screenshots/android-2.1/tracks.webp" alt="Все треки"></td>
  </tr>
  <tr>
    <td><img src=".github/screenshots/android-2.1/playlists.webp" alt="Плейлисты"></td>
    <td><img src=".github/screenshots/android-2.1/themes.webp" alt="Темы оформления"></td>
  </tr>
  <tr>
    <td colspan="2" align="center"><img src=".github/screenshots/android-2.1/languages.webp" alt="Выбор языка интерфейса" width="50%"></td>
  </tr>
</table>

<sub>Треки на скриншотах — старые записи, тексты песен на них заменены выдуманными строками.</sub>

---

## 🚀 Установка

Нужен Android 9 или новее.

Готовый APK выйдет вместе с релизом 2.1. До этого приложение можно собрать из исходников, см. ниже.

## 🔒 Приватность и данные

Медиатека, плейлисты, избранное, статистика и настройки хранятся **только на телефоне**. Playly читает лишь те папки, которые ты сам выбрал, и ничего никуда не отправляет. Разрешения на интернет у приложения нет.

---

## 🛠 Сборка из исходников

Приложение лежит в папке [`android-app/`](android-app): Kotlin, Jetpack Compose и Media3.

Нужны JDK 17 и Android SDK (compileSdk 37). Путь к SDK укажи в `ANDROID_HOME` или в `android-app/local.properties`.

```bash
cd android-app
./gradlew assembleDebug        # отладочный APK: app/build/outputs/apk/debug/
./gradlew testDebugUnitTest    # unit-тесты
./gradlew lintDebug            # проверка Android Lint
```

<details>
<summary><b>Что ещё лежит в этой ветке</b></summary>

<br>

- `android-app/` — Android-приложение Playly 2.1, о нём этот README.
- `android-app/tools/check_strings.py` — проверка переводов всех 44 языков.
- `android/` и `scripts/android.ps1` — первая версия Android-плеера на WebView. Её больше не развивают.
- `src/`, `src-tauri/` — код версии для ПК. Свежая версия для ПК — в ветке [`main`](https://github.com/Aurum2347/Playly).

</details>

---

<div align="center">

[![Telegram](https://img.shields.io/badge/Telegram-2CA5E0?style=for-the-badge&logo=telegram&logoColor=white)](https://t.me/aurums2347)

</div>
