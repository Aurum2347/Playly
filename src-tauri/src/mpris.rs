/*
 * «Сейчас играет» и медиаклавиши на Linux — MPRIS (D-Bus org.mpris.MediaPlayer2.playly).
 * Свой MPRIS у WebKitGTK есть (org.mpris.MediaPlayer2.org.webkit.app-…), но он про <audio>, а не про
 * Playly: звук идёт через граф Web Audio (src/lib/audioEngine.ts), трека и позиции там нет. Выключить его
 * нечем (флаг WebKit «MediaSession» убирает только navigator.mediaSession — проверено), поэтому рядом
 * поднимаем свой сервис на zbus (он уже есть в сборке — его тянет tauri-plugin-single-instance).
 *
 * Окно присылает состояние командой mpris_update (src/lib/systemMedia.ts); оно уходит в отдельный
 * поток, который держит соединение с D-Bus: команда не ждёт шину и не тормозит окно.
 * Кнопки апплета и медиаклавиши приходят окну событием "playly://media-control" { action, positionSec? }.
 * Позицию апплет ведёт сам (по Rate); при скачке позиции (перемотка) шлём сигнал Seeked.
 *
 * На остальных системах — пустая команда: generate_handler! одинаков везде.
 */

#[cfg(target_os = "linux")]
pub use linux::init;

/* Команда объявлена здесь, а не в linux: generate_handler! не видит команды, переэкспортированные через use */
#[cfg(target_os = "linux")]
#[tauri::command]
pub fn mpris_update(
    state: tauri::State<'_, linux::MprisState>,
    meta: Option<linux::MprisMeta>,
    playing: bool,
    position_sec: f64,
    rate: Option<f64>,
) {
    linux::update(&state, meta, playing, position_sec, rate);
}

/* Не Linux: ничего не публикуем (на Windows медиаклавиши идут через navigator.mediaSession) */
#[cfg(not(target_os = "linux"))]
pub fn init(_app: &tauri::AppHandle) {}

#[cfg(not(target_os = "linux"))]
#[tauri::command]
pub fn mpris_update(meta: Option<serde_json::Value>, playing: bool, position_sec: f64, rate: Option<f64>) {
    let _ = (meta, playing, position_sec, rate);
}

#[cfg(target_os = "linux")]
mod linux {
    use serde::Deserialize;
    use std::collections::HashMap;
    use std::path::{Path, PathBuf};
    use std::sync::{mpsc, Arc, Mutex};
    use std::thread;
    use std::time::Instant;
    use tauri::{AppHandle, Emitter, Manager};
    use zbus::blocking::connection::Builder;
    use zbus::blocking::Connection;
    use zbus::interface;
    use zbus::object_server::SignalEmitter;
    use zbus::zvariant::{ObjectPath, OwnedValue, Value};

    const BUS_NAME: &str = "org.mpris.MediaPlayer2.playly";
    const OBJECT_PATH: &str = "/org/mpris/MediaPlayer2";
    const NO_TRACK: &str = "/org/mpris/MediaPlayer2/TrackList/NoTrack";
    /* Имя .desktop без расширения: tauri-bundler называет его по productName (Playly.desktop) */
    const DESKTOP_ENTRY: &str = "Playly";
    /* Расхождение с ожидаемой позицией больше этого — перемотка: шлём Seeked */
    const SEEK_JUMP_SEC: f64 = 1.0;

    #[derive(Deserialize, Debug, Clone, Default, PartialEq)]
    #[serde(rename_all = "camelCase")]
    pub struct MprisMeta {
        /* Ид трека в библиотеке: из него mpris:trackid */
        pub id: i64,
        pub title: String,
        pub artist: String,
        pub album: String,
        /* Обложка: data:-URL, file://, asset-URL или путь к файлу. Нет — без обложки */
        pub art_url: Option<String>,
        pub duration_sec: f64,
    }

    /// Состояние, которое видят клиенты MPRIS (апплет, медиаклавиши, playerctl)
    #[derive(Default)]
    struct Shared {
        meta: Option<MprisMeta>,
        /* Обложка уже как file:// — то, что уходит в mpris:artUrl */
        art_file_url: Option<String>,
        playing: bool,
        rate: f64,
        /* Позиция в момент последнего обновления и когда оно было: дальше считаем сами */
        position_sec: f64,
        at: Option<Instant>,
    }

    impl Shared {
        fn position_now(&self) -> f64 {
            let mut p = self.position_sec;
            if self.playing {
                if let Some(at) = self.at {
                    p += at.elapsed().as_secs_f64() * self.rate;
                }
            }
            match &self.meta {
                Some(m) if m.duration_sec > 0.0 => p.clamp(0.0, m.duration_sec),
                _ => p.max(0.0),
            }
        }

        fn track_path(&self) -> String {
            match &self.meta {
                Some(m) => format!("/com/playly/track/{}", m.id.max(0)),
                None => NO_TRACK.to_string(),
            }
        }
    }

    struct Update {
        meta: Option<MprisMeta>,
        playing: bool,
        position_sec: f64,
        rate: f64,
    }

    /// Очередь к потоку D-Bus. Шины нет (сессия без D-Bus) — поток завершился, отправка молча не удаётся
    pub struct MprisState {
        tx: Mutex<mpsc::Sender<Update>>,
    }

    /// Поднять сервис MPRIS (из setup). Сам кладёт своё состояние в app.manage
    pub fn init(app: &AppHandle) {
        let (tx, rx) = mpsc::channel();
        app.manage(MprisState { tx: Mutex::new(tx) });
        let handle = app.clone();
        thread::spawn(move || {
            if let Err(e) = run(handle, rx) {
                log::warn!("MPRIS недоступен: {e}");
            }
        });
    }

    /// Новое состояние — потоку D-Bus (из команды mpris_update)
    pub fn update(
        state: &MprisState,
        meta: Option<MprisMeta>,
        playing: bool,
        position_sec: f64,
        rate: Option<f64>,
    ) {
        let rate = rate.filter(|r| r.is_finite() && *r > 0.0).unwrap_or(1.0);
        let position_sec = if position_sec.is_finite() { position_sec.max(0.0) } else { 0.0 };
        if let Ok(tx) = state.tx.lock() {
            let _ = tx.send(Update { meta, playing, position_sec, rate });
        }
    }

    /// Действие апплета или медиаклавиши — окну
    fn send_action(app: &AppHandle, action: &str, position_sec: Option<f64>) {
        let payload = serde_json::json!({ "action": action, "positionSec": position_sec });
        let _ = app.emit_to("main", "playly://media-control", payload);
    }

    /// Окно Playly — по Raise из апплета
    fn raise_main(app: &AppHandle) {
        if let Some(w) = app.get_webview_window("main") {
            let _ = w.unminimize();
            let _ = w.show();
            let _ = w.set_focus();
        }
    }

    fn micros(sec: f64) -> i64 {
        (sec.max(0.0) * 1_000_000.0) as i64
    }

    fn owned<'a>(v: impl Into<Value<'a>>) -> Option<OwnedValue> {
        OwnedValue::try_from(v.into()).ok()
    }

    /* ===== org.mpris.MediaPlayer2 ===== */
    struct Root {
        app: AppHandle,
    }

    #[interface(name = "org.mpris.MediaPlayer2")]
    impl Root {
        fn raise(&self) {
            raise_main(&self.app);
        }
        /* Закрывать Playly из апплета не даём (CanQuit = false) */
        fn quit(&self) {}

        #[zbus(property)]
        fn can_quit(&self) -> bool {
            false
        }
        #[zbus(property)]
        fn can_raise(&self) -> bool {
            true
        }
        #[zbus(property)]
        fn has_track_list(&self) -> bool {
            false
        }
        #[zbus(property)]
        fn identity(&self) -> &str {
            "Playly"
        }
        #[zbus(property)]
        fn desktop_entry(&self) -> &str {
            DESKTOP_ENTRY
        }
        #[zbus(property)]
        fn supported_uri_schemes(&self) -> Vec<String> {
            Vec::new()
        }
        #[zbus(property)]
        fn supported_mime_types(&self) -> Vec<String> {
            Vec::new()
        }
    }

    /* ===== org.mpris.MediaPlayer2.Player ===== */
    struct Player {
        app: AppHandle,
        shared: Arc<Mutex<Shared>>,
    }

    impl Player {
        fn with<T>(&self, f: impl FnOnce(&Shared) -> T) -> T {
            match self.shared.lock() {
                Ok(s) => f(&s),
                Err(p) => f(&p.into_inner()),
            }
        }
        fn action(&self, action: &str) {
            send_action(&self.app, action, None);
        }
    }

    #[interface(name = "org.mpris.MediaPlayer2.Player")]
    impl Player {
        fn next(&self) {
            self.action("next");
        }
        fn previous(&self) {
            self.action("previous");
        }
        fn pause(&self) {
            self.action("pause");
        }
        fn play_pause(&self) {
            self.action("toggle");
        }
        fn stop(&self) {
            self.action("stop");
        }
        fn play(&self) {
            self.action("play");
        }
        /// Сдвиг на offset мкс. За конец трека — следующий трек (так велит спецификация)
        fn seek(&self, offset: i64) {
            let (target, duration) = self.with(|s| {
                let d = s.meta.as_ref().map_or(0.0, |m| m.duration_sec);
                (s.position_now() + offset as f64 / 1_000_000.0, d)
            });
            if duration <= 0.0 {
                return;
            }
            if target > duration {
                self.action("next");
            } else {
                send_action(&self.app, "seek", Some(target.max(0.0)));
            }
        }
        /// Перейти к позиции — только если трек тот же и позиция внутри него
        fn set_position(&self, track_id: ObjectPath<'_>, position: i64) {
            let (current, duration) = self.with(|s| (s.track_path(), s.meta.as_ref().map_or(0.0, |m| m.duration_sec)));
            let sec = position as f64 / 1_000_000.0;
            if track_id.as_str() != current || position < 0 || sec > duration {
                return;
            }
            send_action(&self.app, "seek", Some(sec));
        }
        fn open_uri(&self, _uri: String) {}

        #[zbus(signal)]
        async fn seeked(emitter: &SignalEmitter<'_>, position: i64) -> zbus::Result<()>;

        #[zbus(property)]
        fn playback_status(&self) -> &str {
            self.with(|s| match (&s.meta, s.playing) {
                (None, _) => "Stopped",
                (Some(_), true) => "Playing",
                (Some(_), false) => "Paused",
            })
        }
        #[zbus(property)]
        fn rate(&self) -> f64 {
            self.with(|s| s.rate)
        }
        #[zbus(property)]
        fn minimum_rate(&self) -> f64 {
            0.25
        }
        #[zbus(property)]
        fn maximum_rate(&self) -> f64 {
            4.0
        }
        #[zbus(property)]
        fn metadata(&self) -> HashMap<String, OwnedValue> {
            self.with(|s| {
                let mut map = HashMap::new();
                let mut put = |k: &str, v: Option<OwnedValue>| {
                    if let Some(v) = v {
                        map.insert(k.to_string(), v);
                    }
                };
                put("mpris:trackid", ObjectPath::try_from(s.track_path()).ok().and_then(owned));
                if let Some(m) = &s.meta {
                    if m.duration_sec > 0.0 {
                        put("mpris:length", owned(micros(m.duration_sec)));
                    }
                    if let Some(art) = &s.art_file_url {
                        put("mpris:artUrl", owned(art.clone()));
                    }
                    put("xesam:title", owned(m.title.clone()));
                    if !m.artist.is_empty() {
                        put("xesam:artist", owned(vec![m.artist.clone()]));
                    }
                    if !m.album.is_empty() {
                        put("xesam:album", owned(m.album.clone()));
                    }
                }
                map
            })
        }
        #[zbus(property)]
        fn volume(&self) -> f64 {
            1.0
        }
        /* Position меняется сам собой — PropertiesChanged по нему не шлют, для скачков есть Seeked */
        #[zbus(property(emits_changed_signal = "false"))]
        fn position(&self) -> i64 {
            self.with(|s| micros(s.position_now()))
        }
        #[zbus(property)]
        fn can_go_next(&self) -> bool {
            true
        }
        #[zbus(property)]
        fn can_go_previous(&self) -> bool {
            true
        }
        #[zbus(property)]
        fn can_play(&self) -> bool {
            true
        }
        #[zbus(property)]
        fn can_pause(&self) -> bool {
            true
        }
        #[zbus(property)]
        fn can_seek(&self) -> bool {
            self.with(|s| s.meta.as_ref().is_some_and(|m| m.duration_sec > 0.0))
        }
        #[zbus(property(emits_changed_signal = "const"))]
        fn can_control(&self) -> bool {
            true
        }
    }

    /* ===== Обложка ===== */
    /*
     * MPRIS берёт обложку только по file:// (или http). Файл из папки covers отдаём как есть,
     * data:-URL пишем в кеш приложения. Файл в кеше всегда один, но имя у него от содержимого:
     * апплеты кешируют картинку по адресу и с тем же именем показали бы старую обложку
     */
    #[derive(Default)]
    struct CoverCache {
        /* Обложка, для которой посчитан file:// (сравниваем строку, а не пересобираем каждый раз) */
        source: Option<String>,
        url: Option<String>,
        /* Записанный нами файл в кеше — удаляем, когда обложка сменилась */
        written: Option<PathBuf>,
    }

    fn file_url(path: &Path) -> Option<String> {
        if !path.is_file() {
            return None;
        }
        tauri::Url::from_file_path(path).ok().map(|u| u.to_string())
    }

    /// asset://localhost/%2Fhome%2F...?v=1 (или http://asset.localhost/...) -> путь к файлу
    fn asset_path(url: &str) -> Option<PathBuf> {
        let rest = ["asset://localhost/", "http://asset.localhost/", "https://asset.localhost/"]
            .iter()
            .find_map(|p| url.strip_prefix(p))?;
        let rest = rest.split(['?', '#']).next().unwrap_or("");
        let decoded = urlencoding::decode(rest).ok()?.into_owned();
        Some(if decoded.starts_with('/') { PathBuf::from(decoded) } else { PathBuf::from(format!("/{decoded}")) })
    }

    fn write_data_url(app: &AppHandle, cache: &mut CoverCache, data_url: &str) -> Option<String> {
        use base64::Engine;
        use std::hash::{Hash, Hasher};
        let (head, body) = data_url.strip_prefix("data:")?.split_once(',')?;
        if !head.ends_with(";base64") {
            return None;
        }
        let bytes = base64::engine::general_purpose::STANDARD.decode(body.trim()).ok()?;
        let ext = match head.split(';').next().unwrap_or("") {
            "image/png" => "png",
            "image/webp" => "webp",
            "image/gif" => "gif",
            "image/bmp" => "bmp",
            _ => "jpg",
        };
        let mut h = std::collections::hash_map::DefaultHasher::new();
        bytes.hash(&mut h);
        let dir = app.path().app_cache_dir().ok()?.join("mpris");
        std::fs::create_dir_all(&dir).ok()?;
        let path = dir.join(format!("cover-{:016x}.{ext}", h.finish()));
        if !path.is_file() {
            std::fs::write(&path, &bytes).ok()?;
        }
        if let Some(old) = cache.written.replace(path.clone()) {
            if old != path {
                let _ = std::fs::remove_file(old);
            }
        }
        file_url(&path)
    }

    fn resolve_cover(app: &AppHandle, cache: &mut CoverCache, art: Option<&str>) -> Option<String> {
        let art = art.map(str::trim).filter(|a| !a.is_empty());
        if art.map(str::to_string) == cache.source {
            return cache.url.clone();
        }
        let url = art.and_then(|a| {
            if a.starts_with("file://") {
                Some(a.to_string())
            } else if a.starts_with("data:") {
                write_data_url(app, cache, a)
            } else if let Some(p) = asset_path(a) {
                file_url(&p)
            } else if a.starts_with('/') {
                file_url(Path::new(a))
            } else {
                /* blob: и прочее с диска не прочитать — без обложки */
                None
            }
        });
        cache.source = art.map(str::to_string);
        cache.url = url.clone();
        url
    }

    /* ===== Поток D-Bus ===== */
    fn run(app: AppHandle, rx: mpsc::Receiver<Update>) -> zbus::Result<()> {
        let shared = Arc::new(Mutex::new(Shared { rate: 1.0, ..Default::default() }));
        let conn = Builder::session()?
            .serve_at(OBJECT_PATH, Root { app: app.clone() })?
            .serve_at(OBJECT_PATH, Player { app: app.clone(), shared: shared.clone() })?
            .build()?;
        /* Имя занято (вторая копия, запущенная в обход single-instance) — имя с номером процесса, как велит MPRIS */
        if conn.request_name(BUS_NAME).is_err() {
            conn.request_name(format!("{BUS_NAME}.instance{}", std::process::id()))?;
        }
        let mut cover = CoverCache::default();
        while let Ok(mut update) = rx.recv() {
            /* Накопилось несколько — нужно только последнее состояние */
            while let Ok(next) = rx.try_recv() {
                update = next;
            }
            if let Err(e) = apply(&app, &conn, &shared, &mut cover, update) {
                log::warn!("MPRIS: {e}");
            }
        }
        Ok(())
    }

    fn apply(
        app: &AppHandle,
        conn: &Connection,
        shared: &Arc<Mutex<Shared>>,
        cover: &mut CoverCache,
        u: Update,
    ) -> zbus::Result<()> {
        let art = resolve_cover(app, cover, u.meta.as_ref().and_then(|m| m.art_url.as_deref()));
        let (meta_changed, status_changed, rate_changed, seeked) = {
            let mut s = shared.lock().unwrap_or_else(|p| p.into_inner());
            let same_track = s.meta.as_ref().map(|m| m.id) == u.meta.as_ref().map(|m| m.id);
            /* Где клиенты думают, что мы сейчас; сильно не там — была перемотка */
            let expected = if same_track { s.position_now() } else { 0.0 };
            let seeked = u.meta.is_some() && (u.position_sec - expected).abs() > SEEK_JUMP_SEC;
            let meta_changed = s.meta != u.meta || s.art_file_url != art;
            let status_changed = s.playing != u.playing || s.meta.is_some() != u.meta.is_some();
            let rate_changed = (s.rate - u.rate).abs() > f64::EPSILON;
            s.meta = u.meta;
            s.art_file_url = art;
            s.playing = u.playing;
            s.rate = u.rate;
            s.position_sec = u.position_sec;
            s.at = Some(Instant::now());
            (meta_changed, status_changed, rate_changed, seeked)
        };
        let iface = conn.object_server().interface::<_, Player>(OBJECT_PATH)?;
        let emitter = iface.signal_emitter();
        let player = iface.get();
        if meta_changed {
            zbus::block_on(player.metadata_changed(emitter))?;
            zbus::block_on(player.can_seek_changed(emitter))?;
        }
        if status_changed {
            zbus::block_on(player.playback_status_changed(emitter))?;
        }
        if rate_changed {
            zbus::block_on(player.rate_changed(emitter))?;
        }
        drop(player);
        if seeked {
            let pos = micros(shared.lock().unwrap_or_else(|p| p.into_inner()).position_sec);
            zbus::block_on(Player::seeked(emitter, pos))?;
        }
        Ok(())
    }
}
