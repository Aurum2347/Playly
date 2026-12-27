//! Характеристики устройства (для рекомендации режима экономии), режим стримера
//! (окна Playly не попадают в захват экрана) и тихое уведомление «Playly работает в трее».

use serde::Serialize;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Mutex;
use std::thread;
use std::time::Duration;
use tauri::{Emitter, Manager};

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SystemSpecs {
    /// Объём оперативной памяти, МБ (0 — узнать не удалось)
    pub total_memory_mb: u64,
    /// Логических ядер процессора
    pub cpu_threads: u32,
}

#[cfg(target_os = "windows")]
fn total_memory_mb() -> u64 {
    #[repr(C)]
    #[allow(non_snake_case)]
    struct MemoryStatusEx {
        dwLength: u32,
        dwMemoryLoad: u32,
        ullTotalPhys: u64,
        ullAvailPhys: u64,
        ullTotalPageFile: u64,
        ullAvailPageFile: u64,
        ullTotalVirtual: u64,
        ullAvailVirtual: u64,
        ullAvailExtendedVirtual: u64,
    }
    #[link(name = "kernel32")]
    extern "system" {
        fn GlobalMemoryStatusEx(buf: *mut MemoryStatusEx) -> i32;
    }
    let mut st = MemoryStatusEx {
        dwLength: std::mem::size_of::<MemoryStatusEx>() as u32,
        dwMemoryLoad: 0,
        ullTotalPhys: 0,
        ullAvailPhys: 0,
        ullTotalPageFile: 0,
        ullAvailPageFile: 0,
        ullTotalVirtual: 0,
        ullAvailVirtual: 0,
        ullAvailExtendedVirtual: 0,
    };
    if unsafe { GlobalMemoryStatusEx(&mut st) } != 0 {
        st.ullTotalPhys / (1024 * 1024)
    } else {
        0
    }
}

#[cfg(target_os = "linux")]
fn total_memory_mb() -> u64 {
    std::fs::read_to_string("/proc/meminfo")
        .ok()
        .and_then(|s| {
            s.lines()
                .find(|l| l.starts_with("MemTotal:"))
                .and_then(|l| l.split_whitespace().nth(1))
                .and_then(|kb| kb.parse::<u64>().ok())
        })
        .map(|kb| kb / 1024)
        .unwrap_or(0)
}

#[cfg(not(any(target_os = "windows", target_os = "linux")))]
fn total_memory_mb() -> u64 {
    0
}

/// Грубая оценка железа: только объём памяти и число потоков процессора, не тест производительности
#[tauri::command]
pub fn system_specs() -> SystemSpecs {
    SystemSpecs {
        total_memory_mb: total_memory_mb(),
        cpu_threads: thread::available_parallelism().map(|n| n.get() as u32).unwrap_or(0),
    }
}

/* ===== Режим стримера: скрытие окон от захвата экрана ===== */

static CAPTURE_HIDDEN: AtomicBool = AtomicBool::new(false);

/// Окна, которые показывает Playly: главное, мини-плеер, меню трея и уведомление
const WINDOWS: [&str; 4] = ["main", "mini", "traymenu", NOTICE_LABEL];

/// Применить текущий режим к окну (вызывается и для окон, созданных позже)
pub fn apply_capture_policy(w: &tauri::WebviewWindow) {
    /* На Windows 10 2004+ это WDA_EXCLUDEFROMCAPTURE: окно видно пользователю, но не попадает в OBS, Discord и снимки экрана */
    let _ = w.set_content_protected(CAPTURE_HIDDEN.load(Ordering::SeqCst));
}

#[tauri::command]
pub fn set_capture_hidden(app: tauri::AppHandle, hidden: bool) -> bool {
    CAPTURE_HIDDEN.store(hidden, Ordering::SeqCst);
    let mut ok = true;
    for label in WINDOWS {
        if let Some(w) = app.get_webview_window(label) {
            ok &= w.set_content_protected(hidden).is_ok() && capture_applied(&w, hidden);
        }
    }
    ok
}

/// tao не сообщает, получилось ли: до Windows 10 2004 флаг WDA_EXCLUDEFROMCAPTURE система отвергает.
/// Поэтому читаем, что на самом деле стоит у окна
#[cfg(target_os = "windows")]
fn capture_applied(w: &tauri::WebviewWindow, hidden: bool) -> bool {
    #[link(name = "user32")]
    extern "system" {
        fn GetWindowDisplayAffinity(hwnd: isize, affinity: *mut u32) -> i32;
    }
    const WDA_EXCLUDEFROMCAPTURE: u32 = 0x11;
    let Ok(hwnd) = w.hwnd() else { return false };
    let mut affinity = 0u32;
    if unsafe { GetWindowDisplayAffinity(hwnd.0 as isize, &mut affinity) } == 0 {
        return false;
    }
    (affinity == WDA_EXCLUDEFROMCAPTURE) == hidden
}

#[cfg(not(target_os = "windows"))]
fn capture_applied(_w: &tauri::WebviewWindow, _hidden: bool) -> bool {
    /* macOS применяет sharingType сразу; на Linux скрытие не поддерживается и кнопка выключена */
    cfg!(target_os = "macos")
}

/// Поддерживает ли система скрытие окна от захвата
#[tauri::command]
pub fn capture_hide_supported() -> bool {
    cfg!(any(target_os = "windows", target_os = "macos"))
}

/* ===== Уведомление «Playly продолжает работать в трее» ===== */
/*
 * Своё маленькое окно в углу экрана, а не системный тост: оно беззвучное, выглядит как Playly
 * и не требует регистрации приложения в системе уведомлений (портативная версия тоже работает).
 */

pub const NOTICE_LABEL: &str = "notice";
/*
 * Окно больше карточки: вокруг неё прозрачные поля (padding в Notice.css), в которые целиком
 * помещаются тень и анимация появления. Окно прижато к краю рабочей области, поэтому карточка
 * стоит в 20 px от края экрана — поле и есть отступ. Ширина карточки = NOTICE_WIDTH − поля.
 * Высоту окна задаёт само уведомление по высоте карточки (fit_tray_notice): длинный перевод
 * переносится на лишние строки и раньше обрезался сверху.
 */
const NOTICE_WIDTH: f64 = 364.0;
/* Пока уведомление не измерило себя: с запасом под самый длинный перевод */
const NOTICE_DEFAULT_HEIGHT: f64 = 196.0;
const NOTICE_MIN_HEIGHT: f64 = 96.0;
const NOTICE_MAX_HEIGHT: f64 = 420.0;

#[derive(Default)]
pub struct NoticeState {
    text: Mutex<Option<(String, String)>>,
    /* Последняя высота окна от fit_tray_notice (логические px), 0 — ещё не измерено */
    height: Mutex<f64>,
}

fn notice_height(app: &tauri::AppHandle) -> f64 {
    let h = *app.state::<NoticeState>().height.lock().unwrap();
    if h > 0.0 { h } else { NOTICE_DEFAULT_HEIGHT }
}

fn notice_window(app: &tauri::AppHandle) -> Option<tauri::WebviewWindow> {
    if let Some(w) = app.get_webview_window(NOTICE_LABEL) {
        return Some(w);
    }
    let w = tauri::WebviewWindowBuilder::new(app, NOTICE_LABEL, tauri::WebviewUrl::App("index.html".into()))
        .title("Playly")
        .inner_size(NOTICE_WIDTH, notice_height(app))
        .resizable(false)
        .maximizable(false)
        .minimizable(false)
        .decorations(false)
        .transparent(true)
        .shadow(false)
        .always_on_top(true)
        .skip_taskbar(true)
        .focused(false)
        .visible(false)
        .build()
        .map_err(|e| eprintln!("[notice] Не удалось создать окно: {}", e))
        .ok()?;
    apply_capture_policy(&w);
    Some(w)
}

fn place_notice(app: &tauri::AppHandle, w: &tauri::WebviewWindow) {
    /* В X11 основной монитор часто не задан (primary_monitor = None): берём монитор главного окна или первый */
    let monitor = app
        .primary_monitor()
        .ok()
        .flatten()
        .or_else(|| app.get_webview_window("main").and_then(|m| m.current_monitor().ok().flatten()))
        .or_else(|| app.available_monitors().ok().and_then(|list| list.into_iter().next()));
    let Some(monitor) = monitor else { return };
    let scale = monitor.scale_factor();
    let area = monitor.work_area();
    let (ax, ay) = (area.position.x as f64, area.position.y as f64);
    let (aw, ah) = (area.size.width as f64, area.size.height as f64);
    /* Физические пиксели монитора, а не LogicalSize: окно и позиция считаются в одном масштабе,
       и при 125/150 % правый и нижний край окна точно совпадают с краем рабочей области */
    let ww = (NOTICE_WIDTH * scale).round();
    let wh = (notice_height(app) * scale).round();
    let _ = w.set_size(tauri::PhysicalSize::new(ww as u32, wh as u32));
    let _ = w.set_position(tauri::PhysicalPosition::new((ax + aw - ww) as i32, (ay + ah - wh) as i32));
}

fn show_notice_window(app: &tauri::AppHandle, w: &tauri::WebviewWindow) {
    place_notice(app, w);
    let _ = w.emit_to(NOTICE_LABEL, "notice:shown", ());
    /* Без set_focus: уведомление не должно отбирать фокус у программы, в которой работает пользователь */
    let _ = w.show();
}

/// Показать уведомление (текст приходит из главного окна уже на языке интерфейса)
#[tauri::command]
pub fn show_tray_notice(app: tauri::AppHandle, state: tauri::State<'_, NoticeState>, title: String, body: String) {
    *state.text.lock().unwrap() = Some((title, body));
    match app.get_webview_window(NOTICE_LABEL) {
        Some(w) => show_notice_window(&app, &w),
        None => {
            /* Окно WebView нельзя создавать в обработчике главного потока — только в отдельном */
            thread::spawn(move || {
                if let Some(w) = notice_window(&app) {
                    thread::sleep(Duration::from_millis(350));
                    show_notice_window(&app, &w);
                }
            });
        }
    }
}

/// Текст для окна уведомления
#[tauri::command]
pub fn take_tray_notice(state: tauri::State<'_, NoticeState>) -> Option<(String, String)> {
    state.text.lock().unwrap().clone()
}

/// Уведомление сообщает высоту окна под свою карточку (вместе с полями под тень)
#[tauri::command]
pub fn fit_tray_notice(app: tauri::AppHandle, state: tauri::State<'_, NoticeState>, height: f64) {
    if !height.is_finite() {
        return;
    }
    let h = height.ceil().clamp(NOTICE_MIN_HEIGHT, NOTICE_MAX_HEIGHT);
    {
        let mut cur = state.height.lock().unwrap();
        if (*cur - h).abs() < 0.5 {
            return;
        }
        *cur = h;
    }
    if let Some(w) = app.get_webview_window(NOTICE_LABEL) {
        place_notice(&app, &w);
    }
}

#[tauri::command]
pub fn hide_tray_notice(app: tauri::AppHandle) {
    if let Some(w) = app.get_webview_window(NOTICE_LABEL) {
        let _ = w.hide();
    }
}

/// Запуск внешней программы (файловый менеджер, ffmpeg, dbus-send) с окружением системы, а не Playly.
/// Внутри AppImage окружение переписано под вшитые библиотеки (GTK_PATH, GIO_EXTRA_MODULES, GST_*, XDG_DATA_DIRS…),
/// а GDK_BACKEND и WEBKIT_DISABLE_DMABUF_RENDERER ставит сам Playly (linux_env_defaults в main.rs) —
/// чужой программе это всё не нужно и может ей помешать. На Windows — обычный Command::new
pub fn host_command<S: AsRef<std::ffi::OsStr>>(program: S) -> std::process::Command {
    #[allow(unused_mut)]
    let mut cmd = std::process::Command::new(program);
    #[cfg(target_os = "linux")]
    {
        /* Что выставили мы сами — убираем, если пользователь не задал это заранее (тогда остаётся *_ORIG) */
        for key in ["GDK_BACKEND", "WEBKIT_DISABLE_DMABUF_RENDERER"] {
            if std::env::var_os(format!("PLAYLY_SET_{key}")).is_some() {
                cmd.env_remove(key);
            }
        }
        if std::env::var_os("APPIMAGE").is_some() {
            const APPIMAGE_VARS: [&str; 14] = [
                "GTK_PATH", "GTK_EXE_PREFIX", "GTK_DATA_PREFIX", "GTK_IM_MODULE_FILE", "GIO_EXTRA_MODULES",
                "GDK_PIXBUF_MODULE_FILE", "GDK_PIXBUF_MODULEDIR", "GSETTINGS_SCHEMA_DIR", "GST_PLUGIN_PATH",
                "GST_PLUGIN_SYSTEM_PATH", "GST_PLUGIN_SYSTEM_PATH_1_0", "GST_PLUGIN_SCANNER", "GST_REGISTRY",
                "PYTHONHOME",
            ];
            for key in APPIMAGE_VARS {
                cmd.env_remove(key);
            }
            /* Списки путей: исходное значение (*_ORIG), если его сохранили, иначе — без папок самого AppImage */
            let appdir = std::env::var_os("APPDIR").map(std::path::PathBuf::from);
            for key in ["LD_LIBRARY_PATH", "XDG_DATA_DIRS", "PATH", "PYTHONPATH", "PERLLIB", "QT_PLUGIN_PATH"] {
                if let Some(orig) = std::env::var_os(format!("{key}_ORIG")) {
                    cmd.env(key, orig);
                    continue;
                }
                let (Some(dir), Some(value)) = (appdir.as_ref(), std::env::var_os(key)) else { continue };
                let kept: Vec<_> = std::env::split_paths(&value).filter(|p| !p.starts_with(dir)).collect();
                match std::env::join_paths(&kept) {
                    Ok(v) if !kept.is_empty() => {
                        cmd.env(key, v);
                    }
                    _ => {
                        cmd.env_remove(key);
                    }
                }
            }
        }
    }
    cmd
}
