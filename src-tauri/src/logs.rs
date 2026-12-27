/* ===== Журнал приложения (страница «Журнал») =====
 * Файл playly.log в локальной папке данных приложения (logs/), по строке JSON на запись.
 * При ~1 МБ файл переименовывается в playly.log.1 (старый удаляется) — на диске не больше ~2 МБ.
 * Сюда пишут: интерфейс (logs_append), паники Rust и предупреждения/ошибки крейта log.
 */
use std::fs::{self, OpenOptions};
use std::io::Write;
use std::path::PathBuf;
use std::sync::{Mutex, OnceLock};
use std::time::{SystemTime, UNIX_EPOCH};

use tauri::Manager;

const ROTATE_AT: u64 = 1024 * 1024;
const MAX_LINE: usize = 16 * 1024;
const MAX_LINES_PER_CALL: usize = 2000;

static LOG_DIR: OnceLock<PathBuf> = OnceLock::new();
static WRITE_LOCK: Mutex<()> = Mutex::new(());

fn log_file() -> Option<PathBuf> {
    LOG_DIR.get().map(|d| d.join("playly.log"))
}

fn now_ms() -> u128 {
    SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_millis()).unwrap_or(0)
}

/* Дописать строки; блокировка восстанавливается и после паники в другом потоке */
fn append_lines(lines: &[String]) -> Result<(), String> {
    let Some(path) = log_file() else { return Err("журнал не подключён".into()) };
    let _guard = WRITE_LOCK.lock().unwrap_or_else(|e| e.into_inner());
    if let Ok(meta) = fs::metadata(&path) {
        if meta.len() > ROTATE_AT {
            let old = path.with_extension("log.1");
            let _ = fs::remove_file(&old);
            let _ = fs::rename(&path, &old);
        }
    }
    let mut file = OpenOptions::new().create(true).append(true).open(&path).map_err(|e| e.to_string())?;
    let mut text = String::new();
    for line in lines {
        let line = line.replace(['\r', '\n'], " ");
        if line.is_empty() {
            continue;
        }
        if line.len() > MAX_LINE {
            /* Слишком длинную строку не режем посреди JSON — заменяем короткой записью */
            text.push_str(&entry_json("warn", "app", "запись журнала слишком длинная и пропущена", None));
        } else {
            text.push_str(&line);
        }
        text.push('\n');
    }
    file.write_all(text.as_bytes()).map_err(|e| e.to_string())
}

fn entry_json(level: &str, source: &str, message: &str, details: Option<&str>) -> String {
    let mut v = serde_json::json!({ "t": now_ms() as u64, "l": level, "s": source, "m": message, "sid": "rust" });
    if let Some(d) = details.filter(|d| !d.is_empty()) {
        v["d"] = serde_json::Value::String(d.to_string());
    }
    v.to_string()
}

fn write_entry(level: &str, source: &str, message: &str, details: Option<&str>) {
    let _ = append_lines(&[entry_json(level, source, message, details)]);
}

/* Предупреждения и ошибки крейта log (наши и библиотек) — в тот же файл */
struct FileLogger;

impl log::Log for FileLogger {
    fn enabled(&self, meta: &log::Metadata) -> bool {
        meta.level() <= log::Level::Warn
    }
    fn log(&self, record: &log::Record) {
        if !self.enabled(record.metadata()) {
            return;
        }
        let level = if record.level() == log::Level::Error { "error" } else { "warn" };
        let message = record.args().to_string();
        write_entry(level, "rust", &message, Some(record.target()));
    }
    fn flush(&self) {}
}

/** Подключить журнал: папка, перехват паник, логгер. Вызывается в setup */
pub fn init(app: &tauri::AppHandle) {
    let Ok(dir) = app.path().app_local_data_dir() else { return };
    let dir = dir.join("logs");
    if fs::create_dir_all(&dir).is_err() {
        return;
    }
    let _ = LOG_DIR.set(dir);

    /* Паника пишется в файл до падения; прежний обработчик (вывод в консоль) остаётся */
    let previous = std::panic::take_hook();
    std::panic::set_hook(Box::new(move |info| {
        let message = if let Some(s) = info.payload().downcast_ref::<&str>() {
            (*s).to_string()
        } else if let Some(s) = info.payload().downcast_ref::<String>() {
            s.clone()
        } else {
            "panic".to_string()
        };
        let place = info.location().map(|l| format!("{}:{}:{}", l.file(), l.line(), l.column()));
        let thread = std::thread::current().name().unwrap_or("?").to_string();
        let details = format!("thread: {thread}\n{}", place.unwrap_or_default());
        write_entry("error", "rust", &format!("panic: {message}"), Some(&details));
        previous(info);
    }));

    if log::set_boxed_logger(Box::new(FileLogger)).is_ok() {
        log::set_max_level(log::LevelFilter::Warn);
    }
}

#[tauri::command]
pub fn logs_append(lines: Vec<String>) -> Result<(), String> {
    let start = lines.len().saturating_sub(MAX_LINES_PER_CALL);
    append_lines(&lines[start..])
}

/** Весь журнал: сначала старый файл, потом текущий */
#[tauri::command]
pub fn logs_read() -> String {
    let Some(path) = log_file() else { return String::new() };
    let _guard = WRITE_LOCK.lock().unwrap_or_else(|e| e.into_inner());
    let mut text = fs::read_to_string(path.with_extension("log.1")).unwrap_or_default();
    if !text.is_empty() && !text.ends_with('\n') {
        text.push('\n');
    }
    text.push_str(&fs::read_to_string(&path).unwrap_or_default());
    text
}

#[tauri::command]
pub fn logs_clear() -> Result<(), String> {
    let Some(path) = log_file() else { return Ok(()) };
    let _guard = WRITE_LOCK.lock().unwrap_or_else(|e| e.into_inner());
    let _ = fs::remove_file(path.with_extension("log.1"));
    match fs::remove_file(&path) {
        Err(e) if e.kind() != std::io::ErrorKind::NotFound => Err(e.to_string()),
        _ => Ok(()),
    }
}

#[derive(serde::Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SystemInfo {
    os: String,
    webview: Option<String>,
    username: Option<String>,
    log_path: Option<String>,
}

#[cfg(windows)]
fn os_name() -> String {
    use winreg::enums::HKEY_LOCAL_MACHINE;
    use winreg::RegKey;
    let arch = std::env::consts::ARCH;
    let Ok(key) = RegKey::predef(HKEY_LOCAL_MACHINE).open_subkey(r"SOFTWARE\Microsoft\Windows NT\CurrentVersion") else {
        return format!("Windows ({arch})");
    };
    let build: String = key.get_value("CurrentBuild").unwrap_or_default();
    let ubr: u32 = key.get_value("UBR").unwrap_or(0);
    let display: String = key.get_value("DisplayVersion").unwrap_or_default();
    let mut product: String = key.get_value("ProductName").unwrap_or_else(|_| "Windows".into());
    /* В реестре Windows 11 по-прежнему называется «Windows 10»: отличаем по номеру сборки */
    if build.parse::<u32>().map(|b| b >= 22000).unwrap_or(false) {
        product = product.replace("Windows 10", "Windows 11");
    }
    let version = if display.is_empty() { String::new() } else { format!(" {display}") };
    format!("{product}{version} (build {build}.{ubr}, {arch})")
}

#[cfg(not(windows))]
fn os_name() -> String {
    let arch = std::env::consts::ARCH;
    let pretty = fs::read_to_string("/etc/os-release").ok().and_then(|text| {
        text.lines()
            .find_map(|l| l.strip_prefix("PRETTY_NAME="))
            .map(|v| v.trim_matches('"').to_string())
    });
    format!("{} ({arch})", pretty.unwrap_or_else(|| std::env::consts::OS.to_string()))
}

#[tauri::command]
pub fn logs_system_info() -> SystemInfo {
    let username = std::env::var("USERNAME").or_else(|_| std::env::var("USER")).ok().filter(|u| !u.is_empty());
    SystemInfo {
        os: os_name(),
        webview: tauri::webview_version().ok(),
        username,
        log_path: log_file().map(|p| p.to_string_lossy().into_owned()),
    }
}
