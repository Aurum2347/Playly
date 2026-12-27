//! Пакет `.playly` для передачи треков (формат общий с Android): обычный ZIP,
//! первым идёт playly-pack.json, затем README.txt, затем tracks/ (без сжатия),
//! lyrics/*.lrc и covers/*. Переименованный в .zip открывается где угодно.

use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::collections::HashSet;
use std::fs::{self, File};
use std::io::{BufReader, BufWriter, Read, Write};
use std::path::{Path, PathBuf};
use tauri::Emitter;
use zip::write::SimpleFileOptions;
use zip::{CompressionMethod, ZipArchive, ZipWriter};

const MANIFEST: &str = "playly-pack.json";
const README: &str = "README.txt";
const FORMAT: &str = "playly-pack";
const VERSION: u32 = 1;
const MAX_NAME: usize = 96;

const README_TEXT: &str = "Playly — набор треков / track pack
==================================

RU: Это обычный ZIP-архив. Откройте его в Playly, чтобы добавить треки в медиатеку.
Чтобы открыть его без Playly, переименуйте файл из .playly в .zip.
Папка tracks/ — сами аудиофайлы (без перекодирования), lyrics/ — тексты (.lrc),
covers/ — обложки, playly-pack.json — список треков.

EN: This is a plain ZIP archive. Open it in Playly to add the tracks to your library.
To open it without Playly, rename the file from .playly to .zip.
tracks/ holds the audio files (not re-encoded), lyrics/ the lyrics (.lrc),
covers/ the cover images, playly-pack.json the track list.
";

#[derive(Serialize, Deserialize, Clone)]
#[serde(rename_all = "camelCase")]
pub struct PackTrack {
    pub path: String,
    pub title: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub artist: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub album: Option<String>,
    #[serde(default)]
    pub duration_ms: u64,
    #[serde(default)]
    pub size: u64,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub sha256: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub file_name: Option<String>,
    #[serde(default, rename = "lyrics", skip_serializing_if = "Option::is_none")]
    pub lyrics_path: Option<String>,
    #[serde(default, rename = "cover", skip_serializing_if = "Option::is_none")]
    pub cover_path: Option<String>,
}

#[derive(Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PackManifest {
    pub format: String,
    pub version: u32,
    #[serde(default)]
    pub created_at: u64,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub app: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub title: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub playlist: Option<String>,
    #[serde(default)]
    pub tracks: Vec<PackTrack>,
}

/// Трек, который отдаёт интерфейс для упаковки.
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ExportItem {
    pub path: String,
    pub title: String,
    pub artist: Option<String>,
    pub album: Option<String>,
    pub duration_ms: u64,
    pub lyrics: Option<String>,
    pub cover: Option<String>,
}

#[derive(Serialize, Clone)]
struct Progress {
    done: u64,
    total: u64,
}

fn sanitize(text: &str) -> String {
    let joined = text.split_whitespace().collect::<Vec<_>>().join(" ");
    let clean: String = joined
        .chars()
        .map(|c| if "\\/:*?\"<>|".contains(c) || c.is_control() { '_' } else { c })
        .collect();
    let clean = clean.trim().trim_matches(|c| c == '.' || c == ' ').to_string();
    let cut: String = clean.chars().take(MAX_NAME).collect();
    let cut = cut.trim_end_matches(['.', ' ']).to_string();
    if cut.is_empty() { "_".into() } else { cut }
}

fn extension(name: &str) -> Option<String> {
    let dot = name.rfind('.')?;
    let ext: String = name[dot + 1..]
        .to_lowercase()
        .chars()
        .filter(|c| c.is_ascii_lowercase() || c.is_ascii_digit())
        .take(8)
        .collect();
    if ext.is_empty() { None } else { Some(ext) }
}

fn base_name(i: usize, count: usize, artist: Option<&str>, title: &str, used: &mut HashSet<String>) -> String {
    let width = 3.max(count.to_string().len());
    let number = format!("{:0width$}", i + 1, width = width);
    let parts: Vec<&str> = [artist.unwrap_or(""), title]
        .into_iter()
        .filter(|s| !s.trim().is_empty())
        .collect();
    let base = sanitize(&if parts.is_empty() { number.clone() } else { format!("{} - {}", number, parts.join(" - ")) });
    let mut name = base.clone();
    let mut n = 2;
    while !used.insert(name.to_lowercase()) {
        let short: String = base.chars().take(MAX_NAME - 6).collect();
        name = format!("{} ({})", short, n);
        n += 1;
    }
    name
}

fn entry(dir: &str, base: &str, ext: Option<&str>) -> String {
    match ext {
        Some(e) => format!("{}{}.{}", dir, base, e),
        None => format!("{}{}", dir, base),
    }
}

fn is_safe_path(path: &str) -> bool {
    if path.is_empty() || path.len() > 512 || path.starts_with('/') || path.contains('\\') || path.contains(':') {
        return false;
    }
    if path.chars().any(|c| c.is_control()) {
        return false;
    }
    path.split('/').all(|s| !s.is_empty() && s != "." && s != "..")
}

fn now_ms() -> u64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_millis() as u64)
        .unwrap_or(0)
}

fn sha_of(path: &str, on_bytes: &mut dyn FnMut(u64)) -> Result<(String, u64), String> {
    let mut f = BufReader::new(File::open(path).map_err(|e| format!("{}: {}", path, e))?);
    let mut sha = Sha256::new();
    let mut buf = vec![0u8; 256 * 1024];
    let mut size = 0u64;
    loop {
        let n = f.read(&mut buf).map_err(|e| e.to_string())?;
        if n == 0 {
            break;
        }
        sha.update(&buf[..n]);
        size += n as u64;
        on_bytes(n as u64);
    }
    Ok((sha.finalize().iter().map(|b| format!("{:02x}", b)).collect(), size))
}

fn write_pack(app: &tauri::AppHandle, dest: &Path, items: &[ExportItem], title: Option<String>, playlist: Option<String>) -> Result<usize, String> {
    let total: u64 = items.iter().map(|i| fs::metadata(&i.path).map(|m| m.len()).unwrap_or(0)).sum::<u64>() * 2;
    let mut done = 0u64;
    let mut last = 0u64;
    let mut tick = |n: u64| {
        done += n;
        if done - last > 4 * 1024 * 1024 || done >= total {
            last = done;
            let _ = app.emit("pack-progress", Progress { done, total: total.max(done) });
        }
    };
    let mut used = HashSet::new();
    let mut tracks = Vec::new();
    let mut texts: Vec<Option<String>> = Vec::new();
    for (i, it) in items.iter().enumerate() {
        let base = base_name(i, items.len(), it.artist.as_deref(), &it.title, &mut used);
        let file_name = Path::new(&it.path).file_name().map(|s| s.to_string_lossy().to_string());
        let (sha, size) = sha_of(&it.path, &mut tick)?;
        let lyrics = it
            .lyrics
            .as_ref()
            .and_then(|p| fs::read_to_string(p).ok())
            .filter(|s| !s.trim().is_empty() && s.len() <= 1024 * 1024);
        let cover = it.cover.as_ref().filter(|c| Path::new(c).is_file()).and_then(|c| extension(c));
        tracks.push(PackTrack {
            path: entry("tracks/", &base, file_name.as_deref().and_then(extension).as_deref()),
            title: it.title.clone(),
            artist: it.artist.clone().filter(|s| !s.is_empty()),
            album: it.album.clone().filter(|s| !s.is_empty()),
            duration_ms: it.duration_ms,
            size,
            sha256: Some(sha),
            file_name,
            lyrics_path: lyrics.as_ref().map(|_| entry("lyrics/", &base, Some("lrc"))),
            cover_path: cover.map(|e| entry("covers/", &base, Some(&e))),
        });
        texts.push(lyrics);
    }
    let manifest = PackManifest {
        format: FORMAT.into(),
        version: VERSION,
        created_at: now_ms(),
        app: Some(format!("Playly desktop {}", app.package_info().version)),
        title,
        playlist,
        tracks,
    };
    let file = File::create(dest).map_err(|e| e.to_string())?;
    let mut zip = ZipWriter::new(BufWriter::new(file));
    let deflate = SimpleFileOptions::default().compression_method(CompressionMethod::Deflated);
    let stored = SimpleFileOptions::default().compression_method(CompressionMethod::Stored).large_file(true);
    let ze = |e: zip::result::ZipError| e.to_string();
    zip.start_file(MANIFEST, deflate).map_err(ze)?;
    zip.write_all(serde_json::to_string_pretty(&manifest).map_err(|e| e.to_string())?.as_bytes()).map_err(|e| e.to_string())?;
    zip.start_file(README, deflate).map_err(ze)?;
    zip.write_all(README_TEXT.as_bytes()).map_err(|e| e.to_string())?;
    let mut buf = vec![0u8; 256 * 1024];
    for ((it, tr), lyr) in items.iter().zip(manifest.tracks.iter()).zip(texts.iter()) {
        zip.start_file(tr.path.as_str(), stored).map_err(ze)?;
        let mut f = BufReader::new(File::open(&it.path).map_err(|e| e.to_string())?);
        loop {
            let n = f.read(&mut buf).map_err(|e| e.to_string())?;
            if n == 0 {
                break;
            }
            zip.write_all(&buf[..n]).map_err(|e| e.to_string())?;
            tick(n as u64);
        }
        if let (Some(p), Some(text)) = (&tr.lyrics_path, lyr) {
            zip.start_file(p.as_str(), deflate).map_err(ze)?;
            zip.write_all(text.as_bytes()).map_err(|e| e.to_string())?;
        }
        if let (Some(p), Some(c)) = (&tr.cover_path, &it.cover) {
            if let Ok(bytes) = fs::read(c) {
                zip.start_file(p.as_str(), stored).map_err(ze)?;
                zip.write_all(&bytes).map_err(|e| e.to_string())?;
            }
        }
    }
    zip.finish().map_err(ze)?.flush().map_err(|e| e.to_string())?;
    Ok(manifest.tracks.len())
}

#[tauri::command]
pub async fn pack_export(
    app: tauri::AppHandle,
    dest: String,
    items: Vec<ExportItem>,
    title: Option<String>,
    playlist: Option<String>,
) -> Result<usize, String> {
    tauri::async_runtime::spawn_blocking(move || {
        let path = PathBuf::from(&dest);
        let r = write_pack(&app, &path, &items, title, playlist);
        if r.is_err() {
            let _ = fs::remove_file(&path);
        }
        r
    })
    .await
    .map_err(|e| e.to_string())?
}

fn read_manifest(path: &str) -> Result<(ZipArchive<BufReader<File>>, PackManifest), String> {
    let file = File::open(path).map_err(|e| e.to_string())?;
    let mut zip = ZipArchive::new(BufReader::new(file)).map_err(|_| "notPack".to_string())?;
    let mut text = String::new();
    zip.by_name(MANIFEST)
        .map_err(|_| "notPack".to_string())?
        .take(8 * 1024 * 1024)
        .read_to_string(&mut text)
        .map_err(|_| "notPack".to_string())?;
    let m: PackManifest = serde_json::from_str(&text).map_err(|_| "notPack".to_string())?;
    if m.format != FORMAT {
        return Err("notPack".into());
    }
    if m.version > VERSION {
        return Err("newerPack".into());
    }
    Ok((zip, m))
}

#[tauri::command]
pub async fn pack_peek(path: String) -> Result<PackManifest, String> {
    tauri::async_runtime::spawn_blocking(move || {
        let (zip, mut m) = read_manifest(&path)?;
        let names: HashSet<String> = zip.file_names().map(|s| s.to_string()).collect();
        m.tracks.retain(|t| is_safe_path(&t.path) && names.contains(&t.path));
        Ok(m)
    })
    .await
    .map_err(|e| e.to_string())?
}

fn unique_path(dir: &Path, name: &str) -> PathBuf {
    let p = dir.join(name);
    if !p.exists() {
        return p;
    }
    let stem = Path::new(name).file_stem().map(|s| s.to_string_lossy().to_string()).unwrap_or_default();
    let ext = Path::new(name).extension().map(|s| format!(".{}", s.to_string_lossy())).unwrap_or_default();
    (2..).map(|n| dir.join(format!("{} ({}){}", stem, n, ext))).find(|p| !p.exists()).unwrap()
}

/// Распаковывает выбранные треки (индексы из pack_peek) в dir; рядом кладёт .lrc.
/// Возвращает пути аудиофайлов в том же порядке.
#[tauri::command]
pub async fn pack_import(app: tauri::AppHandle, path: String, dir: String, paths: Vec<String>) -> Result<Vec<String>, String> {
    tauri::async_runtime::spawn_blocking(move || {
        let (mut zip, m) = read_manifest(&path)?;
        let dir = PathBuf::from(dir);
        fs::create_dir_all(&dir).map_err(|e| e.to_string())?;
        let wanted: HashSet<String> = paths.into_iter().collect();
        let chosen: Vec<&PackTrack> = m.tracks.iter().filter(|t| wanted.contains(&t.path) && is_safe_path(&t.path)).collect();
        let total: u64 = chosen.iter().map(|t| t.size).sum();
        let mut done = 0u64;
        let mut out = Vec::new();
        let mut buf = vec![0u8; 256 * 1024];
        for t in chosen {
            let name = t
                .file_name
                .as_deref()
                .map(sanitize)
                .filter(|n| extension(n).is_some())
                .unwrap_or_else(|| sanitize(t.path.rsplit('/').next().unwrap_or("track")));
            let target = unique_path(&dir, &name);
            {
                let mut src = zip.by_name(&t.path).map_err(|e| e.to_string())?;
                let mut dst = BufWriter::new(File::create(&target).map_err(|e| e.to_string())?);
                loop {
                    let n = src.read(&mut buf).map_err(|e| e.to_string())?;
                    if n == 0 {
                        break;
                    }
                    dst.write_all(&buf[..n]).map_err(|e| e.to_string())?;
                    done += n as u64;
                }
                dst.flush().map_err(|e| e.to_string())?;
            }
            let _ = app.emit("pack-progress", Progress { done, total: total.max(done) });
            if let Some(lp) = t.lyrics_path.as_deref().filter(|p| is_safe_path(p)) {
                if let Ok(mut f) = zip.by_name(lp) {
                    let mut text = String::new();
                    if f.by_ref().take(1024 * 1024).read_to_string(&mut text).is_ok() && !text.trim().is_empty() {
                        /* Регистр не важен: оставшийся от удалённого трека Song.LRC перезаписываем, а не дублируем */
                        let lrc = crate::storage::find_sidecar(&target, "lrc").unwrap_or_else(|| target.with_extension("lrc"));
                        let _ = fs::write(lrc, text);
                    }
                }
            }
            out.push(target.to_string_lossy().to_string());
        }
        Ok(out)
    })
    .await
    .map_err(|e| e.to_string())?
}

/// Отмена импорта: удаляет распакованные файлы и их .lrc.
#[tauri::command]
pub async fn pack_remove_files(paths: Vec<String>) -> usize {
    let mut n = 0;
    for p in paths {
        let path = PathBuf::from(&p);
        let lrc = crate::storage::find_sidecar(&path, "lrc");
        if fs::remove_file(&path).is_ok() {
            n += 1;
        }
        if let Some(lrc) = lrc {
            let _ = fs::remove_file(lrc);
        }
    }
    n
}

/// Путь к .playly среди аргументов запуска (двойной клик по файлу); относительный — от текущей папки процесса
pub fn pack_arg(args: &[String]) -> Option<String> {
    pack_arg_in(args, None)
}

/// То же для второго экземпляра: относительный путь считается от cwd, в котором его запустили.
/// Файловые менеджеры Linux могут передать file:// URI, из терминала приходит относительный путь
pub fn pack_arg_in(args: &[String], cwd: Option<&Path>) -> Option<String> {
    args.iter().skip(1).find_map(|a| {
        let path = arg_path(a, cwd)?;
        let is_pack = path.extension().and_then(|e| e.to_str()).is_some_and(|e| e.eq_ignore_ascii_case("playly"));
        (is_pack && path.is_file()).then(|| path.to_string_lossy().into_owned())
    })
}

/// Аргумент запуска как абсолютный путь: file:// URI раскодируется, относительный путь — от cwd
fn arg_path(arg: &str, cwd: Option<&Path>) -> Option<PathBuf> {
    let path = match arg.get(..7).filter(|s| s.eq_ignore_ascii_case("file://")) {
        Some(_) => {
            let rest = &arg[7..];
            /* file:///home/… или file://localhost/home/…; чужой хост не поддерживаем */
            let rest = match rest.find('/') {
                Some(0) => rest,
                Some(i) if rest[..i].eq_ignore_ascii_case("localhost") => &rest[i..],
                _ => return None,
            };
            let rest = rest.split(['?', '#']).next().unwrap_or(rest);
            let decoded = urlencoding::decode(rest).ok()?.into_owned();
            /* file:///C:/Music/x.playly → C:/Music/x.playly */
            #[cfg(windows)]
            let decoded = match decoded.as_bytes() {
                [b'/', d, b':', ..] if d.is_ascii_alphabetic() => decoded[1..].to_string(),
                _ => decoded,
            };
            PathBuf::from(decoded)
        }
        None => PathBuf::from(arg),
    };
    if path.as_os_str().is_empty() {
        return None;
    }
    if path.is_absolute() {
        return Some(path);
    }
    let base = match cwd.filter(|c| !c.as_os_str().is_empty()) {
        Some(c) => c.to_path_buf(),
        None => std::env::current_dir().ok()?,
    };
    Some(base.join(path))
}

static LAUNCH_TAKEN: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);

/// Файл, с которым запустили приложение; отдаётся один раз.
#[tauri::command]
pub fn pack_launch_file() -> Option<String> {
    if LAUNCH_TAKEN.swap(true, std::sync::atomic::Ordering::SeqCst) {
        return None;
    }
    pack_arg(&std::env::args().collect::<Vec<_>>())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn launch_argument_accepts_uri_and_relative_path() {
        let dir = std::env::temp_dir().join(format!("playly-packarg-{}", std::process::id()));
        fs::create_dir_all(&dir).unwrap();
        let file = dir.join("Мой пак #1.PLAYLY");
        fs::write(&file, b"PK").unwrap();
        let args = |a: &str| vec!["playly".to_string(), a.to_string()];
        let expected = Some(file.to_string_lossy().into_owned());
        /* Относительный путь — от папки второго экземпляра */
        assert_eq!(pack_arg_in(&args("Мой пак #1.PLAYLY"), Some(&dir)), expected);
        assert_eq!(pack_arg_in(&args(&file.to_string_lossy()), Some(Path::new("/nowhere"))), expected);
        let encoded: String = file
            .to_string_lossy()
            .replace('\\', "/")
            .split('/')
            .map(|part| urlencoding::encode(part).into_owned())
            .collect::<Vec<_>>()
            .join("/")
            /* Буква диска в URI остаётся как есть: C: */
            .replace("%3A", ":");
        let uri = if encoded.starts_with('/') { format!("file://{encoded}") } else { format!("file:///{encoded}") };
        let found = pack_arg_in(&args(&uri), None).map(PathBuf::from);
        assert_eq!(found.map(|p| p.canonicalize().unwrap()), Some(file.canonicalize().unwrap()));
        let localhost = uri.replacen("file://", "file://localhost", 1);
        assert!(pack_arg_in(&args(&localhost), None).is_some());
        assert_eq!(pack_arg_in(&args("file://server/share/x.playly"), None), None);
        assert_eq!(pack_arg_in(&args("missing.playly"), Some(&dir)), None);
        assert_eq!(pack_arg_in(&args("notes.txt"), Some(&dir)), None);
        fs::remove_dir_all(dir).unwrap();
    }
}
