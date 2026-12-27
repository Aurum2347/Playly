//! Эффекты трека: файл effects.json (свои пресеты, эффекты треков) и запись результата
//! «Сохранить как…» кусками: интерфейс рендерит звук сам (OfflineAudioContext) и шлёт
//! готовый WAV частями по несколько мегабайт, а не одним огромным сообщением.
//! Пишем во временный файл рядом с целевым и переименовываем только после успешного конца,
//! поэтому отмена или сбой не оставляют обрезанный файл и не трогают уже существующий.

use lofty::{
    config::WriteOptions,
    file::{AudioFile, TaggedFileExt},
    tag::{Accessor, Tag, TagType},
};
use std::{
    collections::HashMap,
    fs,
    io::{BufWriter, Write},
    path::{Path, PathBuf},
    sync::Mutex,
};
use tauri::Manager;

static STORE_LOCK: Mutex<()> = Mutex::new(());

struct Job {
    file: BufWriter<fs::File>,
    tmp: PathBuf,
    target: PathBuf,
    written: u64,
}

static JOBS: Mutex<Option<HashMap<u32, Job>>> = Mutex::new(None);
static NEXT_JOB: Mutex<u32> = Mutex::new(1);

fn store_path(app: &tauri::AppHandle) -> Result<PathBuf, String> {
    Ok(app
        .path()
        .app_data_dir()
        .map_err(|e| e.to_string())?
        .join("playly")
        .join("effects.json"))
}

fn valid_json(bytes: Vec<u8>) -> Option<String> {
    let text = String::from_utf8(bytes).ok()?;
    let text = text.trim_start_matches('\u{feff}').to_string();
    serde_json::from_str::<serde_json::Value>(&text).ok()?;
    Some(text)
}

/// Ok(None) — файла нет (первый запуск) или он и копия повреждены.
/// Err — файл есть, но не читается: тогда интерфейс не перезапишет его пустым.
#[tauri::command]
pub async fn effects_read_store(app: tauri::AppHandle) -> Result<Option<String>, String> {
    let path = store_path(&app)?;
    tauri::async_runtime::spawn_blocking(move || {
        let _lock = STORE_LOCK.lock().unwrap_or_else(|e| e.into_inner());
        if !path.exists() {
            return Ok(None);
        }
        let main = fs::read(&path).map_err(|e| e.to_string())?;
        if let Some(text) = valid_json(main) {
            return Ok(Some(text));
        }
        Ok(fs::read(path.with_extension("json.bak")).ok().and_then(valid_json))
    })
    .await
    .map_err(|e| e.to_string())?
}

/// Атомарная запись: прежняя рабочая версия остаётся в effects.json.bak
#[tauri::command]
pub async fn effects_write_store(app: tauri::AppHandle, contents: String) -> Result<(), String> {
    serde_json::from_str::<serde_json::Value>(&contents).map_err(|e| e.to_string())?;
    if contents.len() > 16 * 1024 * 1024 {
        return Err("Файл эффектов слишком большой".into());
    }
    let path = store_path(&app)?;
    tauri::async_runtime::spawn_blocking(move || {
        let _lock = STORE_LOCK.lock().unwrap_or_else(|e| e.into_inner());
        if let Some(dir) = path.parent() {
            fs::create_dir_all(dir).map_err(|e| e.to_string())?;
        }
        if let Some(old) = fs::read(&path).ok().and_then(valid_json) {
            write_atomic(&path.with_extension("json.bak"), old.as_bytes())?;
        }
        write_atomic(&path, contents.as_bytes())
    })
    .await
    .map_err(|e| e.to_string())?
}

fn write_atomic(path: &Path, bytes: &[u8]) -> Result<(), String> {
    let tmp = path.with_extension("playly-tmp");
    let result = (|| {
        let mut file = fs::File::create(&tmp)?;
        file.write_all(bytes)?;
        file.sync_all()?;
        fs::rename(&tmp, path)
    })();
    if result.is_err() {
        let _ = fs::remove_file(&tmp);
    }
    result.map_err(|e| e.to_string())
}

fn is_wav(path: &Path) -> bool {
    path.extension()
        .and_then(|x| x.to_str())
        .map(|x| x.eq_ignore_ascii_case("wav"))
        .unwrap_or(false)
}

/// Свободное имя `<dir>/<name>.wav`, `<name> (2).wav`, …; папка создаётся.
/// Для «Сохранить как отдельный трек»: существующие файлы никогда не перезаписываются.
#[tauri::command]
pub fn effects_free_path(dir: String, name: String) -> Result<String, String> {
    let dir = PathBuf::from(dir);
    if name.contains(['/', '\\']) || name.trim().is_empty() {
        return Err("Недопустимое имя файла".into());
    }
    fs::create_dir_all(&dir).map_err(|e| e.to_string())?;
    for n in 1..10_000 {
        let file = if n == 1 { format!("{name}.wav") } else { format!("{name} ({n}).wav") };
        let path = dir.join(file);
        if !path.exists() {
            return Ok(path.to_string_lossy().into_owned());
        }
    }
    Err("Не нашлось свободного имени файла".into())
}

/* ===== Запись результата «Сохранить как…» ===== */

fn part_path(target: &Path) -> PathBuf {
    let name = target.file_name().map(|n| n.to_string_lossy().into_owned()).unwrap_or_default();
    target.with_file_name(format!(".{name}.playly-part"))
}

/// Начать запись: временный файл рядом с целевым. Возвращает номер задания
#[tauri::command]
pub fn effects_render_begin(target: String) -> Result<u32, String> {
    let target = PathBuf::from(target);
    if !is_wav(&target) || !target.is_absolute() {
        return Err("Сохранить можно только в файл .wav".into());
    }
    if target.is_dir() {
        return Err("По этому пути папка".into());
    }
    let tmp = part_path(&target);
    let file = fs::File::create(&tmp).map_err(|e| e.to_string())?;
    let mut id_guard = NEXT_JOB.lock().unwrap_or_else(|e| e.into_inner());
    let id = *id_guard;
    *id_guard = id.wrapping_add(1).max(1);
    let mut jobs = JOBS.lock().unwrap_or_else(|e| e.into_inner());
    jobs.get_or_insert_with(HashMap::new).insert(
        id,
        Job { file: BufWriter::with_capacity(1 << 20, file), tmp, target, written: 0 },
    );
    Ok(id)
}

fn header_u64(request: &tauri::ipc::Request<'_>, name: &str) -> Result<u64, String> {
    request
        .headers()
        .get(name)
        .and_then(|v| v.to_str().ok())
        .and_then(|v| v.parse().ok())
        .ok_or_else(|| format!("Нет заголовка {name}"))
}

/// Кусок байтов (тело запроса без JSON). Заголовки: playly-job и playly-offset —
/// смещение должно совпасть с уже записанным, так кусок не встанет не на своё место
#[tauri::command]
pub async fn effects_render_chunk(request: tauri::ipc::Request<'_>) -> Result<u64, String> {
    let job = header_u64(&request, "playly-job")? as u32;
    let offset = header_u64(&request, "playly-offset")?;
    let tauri::ipc::InvokeBody::Raw(bytes) = request.body() else {
        return Err("Ожидались байты".into());
    };
    let bytes = bytes.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let mut jobs = JOBS.lock().unwrap_or_else(|e| e.into_inner());
        let entry = jobs
            .as_mut()
            .and_then(|m| m.get_mut(&job))
            .ok_or("Запись уже закончена или отменена")?;
        if entry.written != offset {
            return Err(format!("Кусок не по порядку: {} вместо {}", offset, entry.written));
        }
        entry.file.write_all(&bytes).map_err(|e| e.to_string())?;
        entry.written += bytes.len() as u64;
        Ok(entry.written)
    })
    .await
    .map_err(|e| e.to_string())?
}

/// Отменить: временный файл удаляется, целевой (если был) не тронут
#[tauri::command]
pub fn effects_render_cancel(job: u32) -> Result<(), String> {
    let taken = JOBS
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .as_mut()
        .and_then(|m| m.remove(&job));
    if let Some(Job { file, tmp, .. }) = taken {
        drop(file);
        let _ = fs::remove_file(&tmp);
    }
    Ok(())
}

#[derive(serde::Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RenderMeta {
    title: String,
    artist: String,
    album: String,
    /// Исходный аудиофайл: из него берётся обложка
    source: Option<String>,
    /// Файл обложки из библиотеки, если в исходном файле её нет
    cover: Option<String>,
}

#[derive(serde::Serialize)]
#[serde(rename_all = "camelCase")]
pub struct RenderDone {
    path: String,
    tagged: bool,
}

fn source_pictures(source: &str) -> Vec<lofty::picture::Picture> {
    let Ok(file) = lofty::read_from_path(source) else { return Vec::new() };
    let tag = file.primary_tag().or_else(|| file.first_tag());
    tag.map(|t| t.pictures().to_vec()).unwrap_or_default()
}

fn cover_picture(cover: &str) -> Option<lofty::picture::Picture> {
    let meta = fs::metadata(cover).ok()?;
    if !meta.is_file() || meta.len() > 20 * 1024 * 1024 {
        return None;
    }
    let mut reader = fs::File::open(cover).ok()?;
    let mut pic = lofty::picture::Picture::from_reader(&mut reader).ok()?;
    pic.set_pic_type(lofty::picture::PictureType::CoverFront);
    Some(pic)
}

/// Теги ID3v2 внутри WAV: название, исполнитель, альбом, обложка. Ошибка тегов не ломает файл
fn write_tags(path: &Path, meta: &RenderMeta) -> Result<(), String> {
    let mut audio = lofty::read_from_path(path).map_err(|e| e.to_string())?;
    let mut tag = Tag::new(TagType::Id3v2);
    if !meta.title.trim().is_empty() { tag.set_title(meta.title.clone()) }
    if !meta.artist.trim().is_empty() { tag.set_artist(meta.artist.clone()) }
    if !meta.album.trim().is_empty() { tag.set_album(meta.album.clone()) }
    let mut pictures = meta.source.as_deref().map(source_pictures).unwrap_or_default();
    if pictures.is_empty() {
        pictures.extend(meta.cover.as_deref().and_then(cover_picture));
    }
    for pic in pictures.into_iter().take(1) {
        tag.push_picture(pic);
    }
    audio.insert_tag(tag);
    audio.save_to_path(path, WriteOptions::default()).map_err(|e| e.to_string())
}

/// Закончить: сверить размер, дописать теги, переименовать во целевой файл
#[tauri::command]
pub async fn effects_render_finish(job: u32, expected_bytes: u64, meta: RenderMeta) -> Result<RenderDone, String> {
    let taken = JOBS
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .as_mut()
        .and_then(|m| m.remove(&job))
        .ok_or("Запись уже закончена или отменена")?;
    tauri::async_runtime::spawn_blocking(move || {
        let Job { file, tmp, target, written } = taken;
        let result = (|| {
            if written != expected_bytes {
                return Err(format!("Записано {written} байт вместо {expected_bytes}"));
            }
            let file = file.into_inner().map_err(|e| e.to_string())?;
            file.sync_all().map_err(|e| e.to_string())?;
            drop(file);
            let tagged = write_tags(&tmp, &meta).is_ok();
            fs::rename(&tmp, &target).map_err(|e| e.to_string())?;
            Ok(RenderDone { path: target.to_string_lossy().into_owned(), tagged })
        })();
        if result.is_err() {
            let _ = fs::remove_file(&tmp);
        }
        result
    })
    .await
    .map_err(|e| e.to_string())?
}
