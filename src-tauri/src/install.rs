//! Установка без установщика (2.0.9). Playly.exe ставит себя сам: копирует себя в
//! %LOCALAPPDATA%\Playly, пишет запись в «Приложения» (HKCU\...\Uninstall\Playly), привязку .playly
//! и ярлыки. Копии от старого NSIS-установщика (2.0.8) переходят на эту схему через последнее
//! обновление: старый плагин обновления запускает новый .exe как «установщик» с /UPDATE.
//!
//! Сборка для Microsoft Store (PLAYLY_STORE=1, npm run msix) ничего из этого не делает — её ставит
//! и обновляет сам Store.
//!
//! Для проверок: PLAYLY_INSTALL_SANDBOX=<папка> уводит все ключи реестра под
//! HKCU\Software\PlaylySandbox\, а папки (установка, ярлыки, данные) — внутрь этой папки.

use serde::Serialize;

/// Сборка для Microsoft Store: без самоустановки и самообновления
pub const STORE: bool = option_env!("PLAYLY_STORE").is_some();

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct InstallStatus {
    /// Можно ли ставить/удалять из самого Playly (Windows, не Store, не сборка разработки)
    supported: bool,
    store: bool,
    /// Есть запись в «Приложениях» и её .exe на месте
    installed: bool,
    /// Запущена именно установленная копия
    running_installed: bool,
    dir: Option<String>,
    installed_version: Option<String>,
}

/// Состояние установки для настроек и первого запуска
#[tauri::command]
pub fn install_status() -> InstallStatus {
    imp::status()
}

/// Поставить эту копию (или эту версию поверх установленной). Возвращает путь к установленному .exe
#[tauri::command]
pub async fn install_app(desktop: bool) -> Result<String, String> {
    tauri::async_runtime::spawn_blocking(move || imp::install(desktop))
        .await
        .map_err(|e| e.to_string())?
}

/// Перейти на установленную копию: запустить её и закрыться
#[tauri::command]
pub fn relaunch_installed(app: tauri::AppHandle) -> Result<(), String> {
    imp::launch_installed()?;
    app.exit(0);
    Ok(())
}

/// Удалить установленную копию. Интерфейс уже спросил подтверждение.
/// Playly закрывается, если удаляет сам себя или если удаляются данные (они заняты им же)
#[tauri::command]
pub fn uninstall_app(app: tauri::AppHandle, remove_data: bool) -> Result<(), String> {
    if imp::uninstall_registered(remove_data)? {
        app.exit(0);
    }
    Ok(())
}

pub use imp::{handle_cli, on_startup};

#[cfg(not(windows))]
mod imp {
    use super::InstallStatus;

    pub fn handle_cli() -> bool {
        false
    }

    pub fn on_startup() {}

    pub fn status() -> InstallStatus {
        InstallStatus {
            supported: false,
            store: super::STORE,
            installed: false,
            running_installed: false,
            dir: None,
            installed_version: None,
        }
    }

    pub fn install(_desktop: bool) -> Result<String, String> {
        Err("Установка доступна только на Windows".into())
    }

    pub fn launch_installed() -> Result<(), String> {
        Err("Установка доступна только на Windows".into())
    }

    pub fn uninstall_registered(_remove_data: bool) -> Result<bool, String> {
        Err("Установка доступна только на Windows".into())
    }
}

#[cfg(windows)]
mod imp {
    use super::{InstallStatus, STORE};
    use std::ffi::c_void;
    use std::fs;
    use std::os::windows::process::CommandExt;
    use std::path::{Path, PathBuf};
    use std::process::{Command, Stdio};
    use std::thread;
    use std::time::Duration;
    use winreg::enums::*;
    use winreg::RegKey;

    const PRODUCT: &str = "Playly";
    const EXE_NAME: &str = "Playly.exe";
    const PROG_ID: &str = "Playly.pack";
    const LEGACY_PROG_ID: &str = "Playly track pack";
    const IDENTIFIER: &str = "com.playly.player";
    const PUBLISHER: &str = "Aurum2347";
    const HOMEPAGE: &str = "https://github.com/Aurum2347/Playly";
    const UNINSTALL_KEY: &str = r"Software\Microsoft\Windows\CurrentVersion\Uninstall\Playly";
    const RUN_KEY: &str = r"Software\Microsoft\Windows\CurrentVersion\Run";
    const APPROVED_RUN_KEY: &str = r"Software\Microsoft\Windows\CurrentVersion\Explorer\StartupApproved\Run";
    const CLASSES: &str = r"Software\Classes";
    const CREATE_NO_WINDOW: u32 = 0x0800_0000;
    const CREATE_NEW_PROCESS_GROUP: u32 = 0x0000_0200;

    #[link(name = "kernel32")]
    extern "system" {
        fn OpenProcess(access: u32, inherit: i32, pid: u32) -> *mut c_void;
        fn WaitForSingleObject(handle: *mut c_void, ms: u32) -> u32;
        fn CloseHandle(handle: *mut c_void) -> i32;
        fn GetUserDefaultUILanguage() -> u16;
    }
    #[link(name = "user32")]
    extern "system" {
        fn MessageBoxW(hwnd: *mut c_void, text: *const u16, caption: *const u16, kind: u32) -> i32;
    }
    #[link(name = "shell32")]
    extern "system" {
        fn SHChangeNotify(event: i32, flags: u32, a: *const c_void, b: *const c_void);
    }

    const MB_YESNO: u32 = 0x4;
    const MB_ICONERROR: u32 = 0x10;
    const MB_ICONQUESTION: u32 = 0x20;
    const MB_ICONINFO: u32 = 0x40;
    const MB_DEFBUTTON2: u32 = 0x100;
    const MB_SETFOREGROUND: u32 = 0x10000;
    const IDYES: i32 = 6;

    fn russian() -> bool {
        unsafe { GetUserDefaultUILanguage() & 0x3ff == 0x19 }
    }

    /// Текст на языке системы: русский или английский
    fn tr(ru: &'static str, en: &'static str) -> &'static str {
        if russian() { ru } else { en }
    }

    fn message(text: &str, kind: u32) -> i32 {
        let wide = |s: &str| s.encode_utf16().chain(Some(0)).collect::<Vec<u16>>();
        let (text, caption) = (wide(text), wide(PRODUCT));
        unsafe { MessageBoxW(std::ptr::null_mut(), text.as_ptr(), caption.as_ptr(), kind | MB_SETFOREGROUND) }
    }

    /* ===== Пути: настоящие или песочница для проверок ===== */

    fn sandbox() -> Option<PathBuf> {
        let dir = PathBuf::from(std::env::var_os("PLAYLY_INSTALL_SANDBOX")?);
        dir.is_absolute().then_some(dir)
    }

    /// Путь в HKCU; в песочнице — под Software\PlaylySandbox\
    fn hk(path: &str) -> String {
        if sandbox().is_some() {
            format!(r"Software\PlaylySandbox\{path}")
        } else {
            path.to_string()
        }
    }

    fn hkcu() -> RegKey {
        RegKey::predef(HKEY_CURRENT_USER)
    }

    fn known_dir(var: &str) -> Result<PathBuf, String> {
        std::env::var_os(var).map(PathBuf::from).ok_or_else(|| format!("Нет переменной {var}"))
    }

    fn default_dir() -> Result<PathBuf, String> {
        match sandbox() {
            Some(sb) => Ok(sb.join("Local").join(PRODUCT)),
            None => Ok(known_dir("LOCALAPPDATA")?.join(PRODUCT)),
        }
    }

    /// Папки ярлыков для PowerShell (PLAYLY_PROGRAMS / PLAYLY_DESKTOP_DIR); без песочницы — системные
    fn shortcut_env(cmd: &mut Command) {
        if let Some(sb) = sandbox() {
            for (var, name) in [("PLAYLY_PROGRAMS", "Programs"), ("PLAYLY_DESKTOP_DIR", "Desktop")] {
                let dir = sb.join(name);
                let _ = fs::create_dir_all(&dir);
                cmd.env(var, dir);
            }
        }
    }

    /// Настройки, медиатека, WebView2 — общие для всех копий Playly
    fn data_dirs() -> Vec<PathBuf> {
        match sandbox() {
            Some(sb) => vec![sb.join("Roaming").join(IDENTIFIER), sb.join("LocalData").join(IDENTIFIER)],
            None => ["APPDATA", "LOCALAPPDATA"]
                .iter()
                .filter_map(|v| known_dir(v).ok())
                .map(|d| d.join(IDENTIFIER))
                .collect(),
        }
    }

    /// Правила: Store не ставится сам; сборка разработки — только в песочнице
    fn allowed() -> bool {
        !STORE && (!cfg!(debug_assertions) || sandbox().is_some())
    }

    fn lower(p: &Path) -> String {
        p.to_string_lossy().to_lowercase()
    }

    fn same_file(a: &Path, b: &Path) -> bool {
        match (fs::canonicalize(a), fs::canonicalize(b)) {
            (Ok(a), Ok(b)) => lower(&a) == lower(&b),
            _ => lower(a) == lower(b),
        }
    }

    fn wait_pid(pid: u32, ms: u32) {
        const SYNCHRONIZE: u32 = 0x0010_0000;
        unsafe {
            let h = OpenProcess(SYNCHRONIZE, 0, pid);
            if !h.is_null() {
                WaitForSingleObject(h, ms);
                CloseHandle(h);
            }
        }
    }

    fn powershell(script: &str) -> Command {
        let mut cmd = Command::new("powershell.exe");
        cmd.args(["-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", script])
            .stdin(Stdio::null())
            .stdout(Stdio::null())
            .stderr(Stdio::null())
            .creation_flags(CREATE_NO_WINDOW);
        cmd
    }

    /* ===== Запуск установленной копии ===== */

    /// Запустить установленный Playly. В песочнице окно не открываем — только пишем в <песочница>\launch.log
    fn start_app(exe: &Path, args: &[String]) -> std::io::Result<()> {
        if let Some(sb) = sandbox() {
            use std::io::Write;
            let mut log = fs::OpenOptions::new().create(true).append(true).open(sb.join("launch.log"))?;
            return writeln!(log, "would launch \"{}\" {}", exe.display(), args.join(" "));
        }
        Command::new(exe)
            .args(args)
            .current_dir(exe.parent().unwrap_or(Path::new(".")))
            .stdin(Stdio::null())
            .stdout(Stdio::null())
            .stderr(Stdio::null())
            .spawn()
            .map(|_| ())
    }

    /* ===== Что уже установлено ===== */

    struct Existing {
        dir: PathBuf,
        exe: PathBuf,
        version: Option<String>,
        publisher: Option<String>,
        /// Поставлено старым NSIS-установщиком (рядом лежит uninstall.exe)
        legacy: bool,
    }

    fn existing() -> Option<Existing> {
        let key = hkcu().open_subkey(hk(UNINSTALL_KEY)).ok()?;
        let get = |name: &str| key.get_value::<String, _>(name).ok().filter(|s| !s.trim().is_empty());
        let dir = PathBuf::from(get("InstallLocation")?.trim().trim_matches('"'));
        if !dir.is_absolute() {
            return None;
        }
        let mut binary = get("MainBinaryName").unwrap_or_else(|| EXE_NAME.into());
        if !binary.to_lowercase().ends_with(".exe") {
            binary.push_str(".exe");
        }
        let legacy = get("UninstallString").is_some_and(|s| s.to_lowercase().contains("uninstall.exe"));
        Some(Existing {
            exe: dir.join(binary.trim()),
            dir,
            version: get("DisplayVersion"),
            publisher: get("Publisher"),
            legacy,
        })
    }

    /* ===== Копирование и регистрация ===== */

    /// Положить свой .exe на место target. Работающий старый .exe удалить нельзя, но можно
    /// переименовать в *.old.exe — его потом убирает confirm_portable_update или удаление
    fn copy_self_to(target: &Path) -> Result<(), String> {
        let me = std::env::current_exe().map_err(|e| e.to_string())?;
        if same_file(&me, target) {
            return Ok(());
        }
        if let Some(dir) = target.parent() {
            fs::create_dir_all(dir).map_err(|e| format!("Не удалось создать {}: {e}", dir.display()))?;
        }
        let tmp = target.with_extension("install.tmp");
        let old = target.with_extension("old.exe");
        fs::copy(&me, &tmp).map_err(|e| format!("Не удалось скопировать Playly: {e}"))?;
        let mut last = String::new();
        /* Старая копия может ещё закрываться — ждём её до 15 с */
        for _ in 0..60 {
            if target.exists() && fs::remove_file(target).is_err() {
                let _ = fs::remove_file(&old);
                if let Err(e) = fs::rename(target, &old) {
                    last = e.to_string();
                    thread::sleep(Duration::from_millis(250));
                    continue;
                }
            }
            match fs::rename(&tmp, target) {
                Ok(()) => return Ok(()),
                Err(e) => last = e.to_string(),
            }
            thread::sleep(Duration::from_millis(250));
        }
        let _ = fs::remove_file(&tmp);
        Err(format!("Не удалось заменить {}: {last}", target.display()))
    }

    #[derive(Clone, Copy)]
    enum Desktop {
        Yes,
        No,
        /// Обновить ярлык, только если он уже есть
        Keep,
    }

    fn reg_err(e: std::io::Error) -> String {
        format!("Не удалось записать в реестр: {e}")
    }

    fn size_kb(exe: &Path) -> u32 {
        fs::metadata(exe).map(|m| (m.len() / 1024) as u32).unwrap_or(0)
    }

    /// Ассоциации поменялись — пусть Проводник перечитает иконки .playly
    fn notify_assoc() {
        if sandbox().is_none() {
            unsafe { SHChangeNotify(0x0800_0000, 0, std::ptr::null(), std::ptr::null()) }
        }
    }

    /// Запись в «Приложениях», привязка .playly и ярлыки для exe
    fn register(exe: &Path, desktop: Desktop) -> Result<(), String> {
        let root = hkcu();
        let exe_s = exe.to_string_lossy().to_string();
        let dir_s = exe.parent().map(|d| d.to_string_lossy().to_string()).unwrap_or_default();
        let binary = exe.file_name().map(|n| n.to_string_lossy().to_string()).unwrap_or_else(|| EXE_NAME.into());

        let path = hk(UNINSTALL_KEY);
        let _ = root.delete_subkey_all(&path);
        let (key, _) = root.create_subkey(&path).map_err(reg_err)?;
        let strings = [
            ("DisplayName", PRODUCT.to_string()),
            ("DisplayVersion", env!("CARGO_PKG_VERSION").to_string()),
            ("DisplayIcon", format!("{exe_s},0")),
            ("Publisher", PUBLISHER.to_string()),
            ("InstallLocation", dir_s),
            ("MainBinaryName", binary),
            ("UninstallString", format!("\"{exe_s}\" --uninstall")),
            ("QuietUninstallString", format!("\"{exe_s}\" --uninstall --quiet")),
            ("URLInfoAbout", HOMEPAGE.to_string()),
            ("HelpLink", HOMEPAGE.to_string()),
        ];
        for (name, value) in strings {
            key.set_value(name, &value).map_err(reg_err)?;
        }
        key.set_value("NoModify", &1u32).map_err(reg_err)?;
        key.set_value("NoRepair", &1u32).map_err(reg_err)?;
        key.set_value("EstimatedSize", &size_kb(exe)).map_err(reg_err)?;

        /* .playly → Playly.pack; старый класс установщика 2.0.8 убираем */
        let classes = hk(CLASSES);
        let (ext, _) = root.create_subkey(format!(r"{classes}\.playly")).map_err(reg_err)?;
        ext.set_value("", &PROG_ID).map_err(reg_err)?;
        let (with, _) = ext.create_subkey("OpenWithProgids").map_err(reg_err)?;
        let _ = with.delete_value(LEGACY_PROG_ID);
        with.set_value(PROG_ID, &"").map_err(reg_err)?;
        let (class, _) = root.create_subkey(format!(r"{classes}\{PROG_ID}")).map_err(reg_err)?;
        class.set_value("", &"Playly track pack").map_err(reg_err)?;
        let (icon, _) = class.create_subkey("DefaultIcon").map_err(reg_err)?;
        icon.set_value("", &format!("{exe_s},0")).map_err(reg_err)?;
        let (open, _) = class.create_subkey(r"shell\open\command").map_err(reg_err)?;
        open.set_value("", &format!("\"{exe_s}\" \"%1\"")).map_err(reg_err)?;
        let _ = root.delete_subkey_all(format!(r"{classes}\{LEGACY_PROG_ID}"));
        notify_assoc();

        shortcuts(exe, desktop)
    }

    /// Ярлык в «Пуске» всегда, на рабочем столе — по выбору
    fn shortcuts(exe: &Path, desktop: Desktop) -> Result<(), String> {
        const SCRIPT: &str = "$ErrorActionPreference='Stop'; $w=New-Object -ComObject WScript.Shell; $exe=$env:PLAYLY_EXE; \
            function L($p){ $s=$w.CreateShortcut($p); $s.TargetPath=$exe; $s.WorkingDirectory=(Split-Path $exe); $s.IconLocation=$exe+',0'; $s.Save() }; \
            $pr=if($env:PLAYLY_PROGRAMS){$env:PLAYLY_PROGRAMS}else{[Environment]::GetFolderPath('Programs')}; \
            $dt=if($env:PLAYLY_DESKTOP_DIR){$env:PLAYLY_DESKTOP_DIR}else{[Environment]::GetFolderPath('Desktop')}; \
            L (Join-Path $pr 'Playly.lnk'); $d=Join-Path $dt 'Playly.lnk'; \
            if($env:PLAYLY_DESKTOP -eq '1' -or ($env:PLAYLY_DESKTOP -eq 'keep' -and (Test-Path -LiteralPath $d))){ L $d }";
        let mode = match desktop {
            Desktop::Yes => "1",
            Desktop::No => "0",
            Desktop::Keep => "keep",
        };
        let mut cmd = powershell(SCRIPT);
        cmd.env("PLAYLY_EXE", exe).env("PLAYLY_DESKTOP", mode);
        shortcut_env(&mut cmd);
        let status = cmd.status().map_err(|e| format!("Не удалось запустить PowerShell: {e}"))?;
        if !status.success() {
            return Err("PowerShell не смог создать ярлыки".into());
        }
        Ok(())
    }

    /* ===== Автозапуск ===== */

    /// Значения Run, которые запускают exe: (имя, кавычка в начале, хвост после пути)
    fn run_entries(run: &RegKey, exe: &Path) -> Vec<(String, bool, String)> {
        use winreg::types::FromRegValue;
        let exe_l = lower(exe);
        let n = exe_l.chars().count();
        run.enum_values()
            .filter_map(|r| r.ok())
            .filter_map(|(name, value)| {
                let data = String::from_reg_value(&value).ok()?;
                let quoted = data.starts_with('"');
                let body = data.trim_start_matches('"');
                let head: String = body.chars().take(n).collect();
                let rest: String = body.chars().skip(n).collect();
                let ends = rest.is_empty() || rest.starts_with('"') || rest.starts_with(' ');
                (head.to_lowercase() == exe_l && ends).then_some((name, quoted, rest))
            })
            .collect()
    }

    /// Автозапуск, включённый у одной копии, переводим на другую
    fn repoint_autostart(from: &Path, to: &Path) {
        if lower(from) == lower(to) {
            return;
        }
        let Ok(run) = hkcu().open_subkey_with_flags(hk(RUN_KEY), KEY_READ | KEY_WRITE) else { return };
        for (name, quoted, rest) in run_entries(&run, from) {
            let q = if quoted { "\"" } else { "" };
            let _ = run.set_value(&name, &format!("{q}{}{rest}", to.display()));
        }
    }

    fn remove_autostart(exe: &Path) {
        let Ok(run) = hkcu().open_subkey_with_flags(hk(RUN_KEY), KEY_READ | KEY_WRITE) else { return };
        let approved = hkcu().open_subkey_with_flags(hk(APPROVED_RUN_KEY), KEY_READ | KEY_WRITE).ok();
        for (name, _, _) in run_entries(&run, exe) {
            let _ = run.delete_value(&name);
            if let Some(a) = &approved {
                let _ = a.delete_value(&name);
            }
        }
    }

    /* ===== Переход со старого установщика ===== */

    /// Убрать следы NSIS-установщика 2.0.8: деинсталлятор, старый .exe с другим именем, его ключи
    fn remove_legacy(info: &Existing, new_exe: &Path) {
        let _ = fs::remove_file(info.dir.join("uninstall.exe"));
        if !same_file(&info.exe, new_exe) && lower(&info.exe) != lower(new_exe) {
            let _ = fs::remove_file(&info.exe);
        }
        let root = hkcu();
        if let Some(publisher) = info.publisher.as_deref().filter(|p| !p.contains('\\')) {
            let company = hk(&format!(r"Software\{publisher}"));
            let _ = root.delete_subkey_all(format!(r"{company}\{PRODUCT}"));
            let empty = root
                .open_subkey(&company)
                .and_then(|k| k.query_info())
                .is_ok_and(|i| i.sub_keys == 0 && i.values == 0);
            if empty {
                let _ = root.delete_subkey(&company);
            }
        }
        let _ = root.delete_subkey_all(format!(r"{}\{LEGACY_PROG_ID}", hk(CLASSES)));
    }

    /// Новый Playly.exe запущен старым плагином обновления как «установщик»:
    /// `<temp>\Playly-<ver>-installer.exe /P /UPDATE /R /ARGS ...`
    fn migrate_from_installer() {
        let args: Vec<String> = std::env::args().collect();
        let restart = args.iter().any(|a| a.eq_ignore_ascii_case("/R"));
        let passthrough: Vec<String> = args
            .iter()
            .position(|a| a.eq_ignore_ascii_case("/ARGS"))
            .map(|i| args[i + 1..].to_vec())
            .unwrap_or_default();
        match migrate() {
            Ok(exe) => {
                if restart {
                    let _ = start_app(&exe, &passthrough);
                }
            }
            Err(e) => {
                let text = format!(
                    "{}\n\n{e}\n\n{HOMEPAGE}/releases",
                    tr(
                        "Не удалось обновить Playly. Скачайте Playly.exe со страницы релизов на GitHub и запустите его.",
                        "Playly could not be updated. Download Playly.exe from the GitHub releases page and run it."
                    )
                );
                message(&text, MB_ICONERROR);
            }
        }
    }

    fn migrate() -> Result<PathBuf, String> {
        install_core(Desktop::Keep)
    }

    /// Скопировать себя в папку установки (существующую или %LOCALAPPDATA%\Playly) и зарегистрироваться.
    /// Установку от NSIS-установщика заодно чистим, автозапуск переводим на новую копию
    fn install_core(desktop: Desktop) -> Result<PathBuf, String> {
        let me = std::env::current_exe().map_err(|e| e.to_string())?;
        let info = existing();
        let dir = match &info {
            Some(i) => i.dir.clone(),
            None => default_dir()?,
        };
        let exe = dir.join(EXE_NAME);
        copy_self_to(&exe)?;
        if let Some(i) = info.as_ref().filter(|i| i.legacy) {
            remove_legacy(i, &exe);
        }
        register(&exe, desktop)?;
        repoint_autostart(&me, &exe);
        if let Some(i) = &info {
            repoint_autostart(&i.exe, &exe);
        }
        Ok(exe)
    }

    /* ===== Удаление ===== */

    /// Убрать записи из реестра и запустить помощника, который удалит файлы, когда wait закроется
    fn do_uninstall(info: &Existing, remove_data: bool, wait: Option<u32>) -> Result<(), String> {
        let root = hkcu();
        let exe = &info.exe;
        root.delete_subkey_all(hk(UNINSTALL_KEY)).map_err(|e| format!("Не удалось удалить запись Playly: {e}"))?;
        if info.legacy {
            remove_legacy(info, exe);
        }

        /* Привязку .playly — только если она наша */
        let classes = hk(CLASSES);
        let ours = root
            .open_subkey(format!(r"{classes}\{PROG_ID}\shell\open\command"))
            .and_then(|k| k.get_value::<String, _>(""))
            .is_ok_and(|c| c.to_lowercase().contains(&lower(exe)));
        if ours {
            let _ = root.delete_subkey_all(format!(r"{classes}\{PROG_ID}"));
        }
        let _ = root.delete_subkey_all(format!(r"{classes}\{LEGACY_PROG_ID}"));
        if let Ok(ext) = root.open_subkey_with_flags(format!(r"{classes}\.playly"), KEY_READ | KEY_WRITE) {
            if let Ok(with) = ext.open_subkey_with_flags("OpenWithProgids", KEY_READ | KEY_WRITE) {
                let _ = with.delete_value(LEGACY_PROG_ID);
                if ours {
                    let _ = with.delete_value(PROG_ID);
                }
            }
            let class = ext.get_value::<String, _>("").unwrap_or_default();
            let orphan = class == LEGACY_PROG_ID || (class == PROG_ID && root.open_subkey(format!(r"{classes}\{PROG_ID}")).is_err());
            drop(ext);
            if orphan {
                let _ = root.delete_subkey_all(format!(r"{classes}\.playly"));
            }
        }
        notify_assoc();
        remove_autostart(exe);

        let data = if remove_data {
            data_dirs().iter().map(|d| d.to_string_lossy().to_string()).collect::<Vec<_>>().join("|")
        } else {
            String::new()
        };
        let mut cmd = powershell(include_str!("install-cleanup.ps1"));
        cmd.env("PLAYLY_EXE", exe)
            .env("PLAYLY_PID", wait.map(|p| p.to_string()).unwrap_or_default())
            .env("PLAYLY_DATA", data)
            .creation_flags(CREATE_NO_WINDOW | CREATE_NEW_PROCESS_GROUP);
        shortcut_env(&mut cmd);
        cmd.spawn().map_err(|e| format!("Не удалось запустить удаление файлов: {e}"))?;
        Ok(())
    }

    /// Закрыть остальные копии, запущенные из того же .exe (кроме себя)
    fn stop_others(exe: &Path) {
        let mut cmd = powershell(
            "Get-Process | Where-Object { $_.Path -ieq $env:PLAYLY_EXE -and $_.Id -ne [int]$env:PLAYLY_SELF } | Stop-Process -Force -ErrorAction SilentlyContinue",
        );
        cmd.env("PLAYLY_EXE", exe).env("PLAYLY_SELF", std::process::id().to_string());
        let _ = cmd.status();
        thread::sleep(Duration::from_millis(300));
    }

    /// `Playly.exe --uninstall [--quiet]` — из «Приложений» Windows
    fn cli_uninstall(quiet: bool) {
        let Some(info) = existing() else {
            if !quiet {
                message(tr("Playly не установлен.", "Playly is not installed."), MB_ICONINFO);
            }
            return;
        };
        if !quiet {
            let ask = tr("Удалить Playly с этого компьютера?", "Uninstall Playly from this computer?");
            if message(ask, MB_YESNO | MB_ICONQUESTION) != IDYES {
                return;
            }
        }
        let remove_data = !quiet
            && message(
                tr(
                    "Удалить также настройки и медиатеку Playly?\n\nСами музыкальные файлы не удаляются.",
                    "Also delete Playly settings and library?\n\nYour music files are not deleted.",
                ),
                MB_YESNO | MB_ICONQUESTION | MB_DEFBUTTON2,
            ) == IDYES;
        stop_others(&info.exe);
        match do_uninstall(&info, remove_data, Some(std::process::id())) {
            Ok(()) if !quiet => {
                message(tr("Playly удалён.", "Playly has been uninstalled."), MB_ICONINFO);
            }
            Ok(()) => {}
            Err(e) if quiet => eprintln!("{e}"),
            Err(e) => {
                message(&e, MB_ICONERROR);
            }
        }
    }

    /// Ключи командной строки. true — сделано, Playly не запускается
    pub fn handle_cli() -> bool {
        let args: Vec<String> = std::env::args().skip(1).collect();
        let has = |flag: &str| args.iter().any(|a| a.eq_ignore_ascii_case(flag));
        /* Перезапуск в установленную копию: ждём, пока прежняя закроется, иначе single-instance
           отдаст запуск ей */
        if let Some(i) = args.iter().position(|a| a == "--wait-pid") {
            if let Some(pid) = args.get(i + 1).and_then(|p| p.parse::<u32>().ok()) {
                wait_pid(pid, 30_000);
            }
            return false;
        }
        if STORE || !(has("/UPDATE") || has("--uninstall") || has("--install")) {
            return false;
        }
        if !allowed() {
            eprintln!("Playly: сборка разработки ставится только с PLAYLY_INSTALL_SANDBOX");
            return true;
        }
        if has("/UPDATE") {
            migrate_from_installer();
        } else if has("--uninstall") {
            cli_uninstall(has("--quiet"));
        } else {
            let desktop = if has("--desktop") { Desktop::Yes } else { Desktop::No };
            match install_core(desktop) {
                Ok(exe) => println!("{}", exe.display()),
                Err(e) => {
                    eprintln!("{e}");
                    std::process::exit(1);
                }
            }
        }
        true
    }

    /* ===== Для интерфейса (команды в начале файла) ===== */

    pub fn status() -> InstallStatus {
        let info = if STORE { None } else { existing().filter(|i| i.exe.is_file()) };
        let running = info
            .as_ref()
            .is_some_and(|i| std::env::current_exe().is_ok_and(|me| same_file(&me, &i.exe)));
        InstallStatus {
            supported: allowed(),
            store: STORE,
            installed: info.is_some(),
            running_installed: running,
            dir: info.as_ref().map(|i| i.dir.to_string_lossy().to_string()),
            installed_version: info.and_then(|i| i.version),
        }
    }

    pub fn install(desktop: bool) -> Result<String, String> {
        if !allowed() {
            return Err("Эту сборку Playly нельзя установить".into());
        }
        let exe = install_core(if desktop { Desktop::Yes } else { Desktop::No })?;
        Ok(exe.to_string_lossy().to_string())
    }

    pub fn launch_installed() -> Result<(), String> {
        let info = existing()
            .filter(|i| i.exe.is_file())
            .ok_or_else(|| "Playly не установлен".to_string())?;
        start_app(&info.exe, &["--wait-pid".to_string(), std::process::id().to_string()])
            .map_err(|e| format!("Не удалось запустить установленный Playly: {e}"))
    }

    /// true — Playly должен закрыться (удаляет сам себя или свои же данные)
    pub fn uninstall_registered(remove_data: bool) -> Result<bool, String> {
        if !allowed() {
            return Err("Эту сборку Playly нельзя удалить отсюда".into());
        }
        let info = existing().ok_or_else(|| "Playly не установлен".to_string())?;
        let me = std::env::current_exe().map_err(|e| e.to_string())?;
        let exit = remove_data || same_file(&me, &info.exe);
        do_uninstall(&info, remove_data, exit.then(std::process::id))?;
        Ok(exit)
    }

    /// При запуске: обновить версию в «Приложениях» (после обновления подменой .exe)
    /// и убрать папки, которые плагин обновления оставляет в %TEMP%
    pub fn on_startup() {
        if STORE {
            return;
        }
        thread::spawn(|| {
            let Ok(me) = std::env::current_exe() else { return };
            if let Some(info) = existing().filter(|i| same_file(&me, &i.exe)) {
                if let Ok(key) = hkcu().open_subkey_with_flags(hk(UNINSTALL_KEY), KEY_READ | KEY_WRITE) {
                    let _ = key.set_value("DisplayVersion", &env!("CARGO_PKG_VERSION"));
                    let _ = key.set_value("EstimatedSize", &size_kb(&info.exe));
                }
            }
            let Ok(entries) = fs::read_dir(std::env::temp_dir()) else { return };
            for entry in entries.flatten() {
                let name = entry.file_name().to_string_lossy().to_string();
                let path = entry.path();
                let mine = me.parent().is_some_and(|d| same_file(d, &path));
                if name.starts_with("Playly-") && name.contains("-updater-") && path.is_dir() && !mine {
                    let _ = fs::remove_dir_all(&path);
                }
            }
        });
    }
}
