/*
 * Linux: файлы для <audio> отдаются по http://127.0.0.1 (src/lib/audioEngine.ts, STREAM_MEDIA).
 *
 * Зачем: WebKitGTK у blob:-адресов отключает буферизацию на диск (updateDownloadBufferingFlag
 * в MediaPlayerPrivateGStreamer), и GStreamer читает файл больше ~2 МБ (размер очереди queue2)
 * со сдвигом: после перемотки (и порой с самого старта) звучит кусок на 2 МБ дальше нужного —
 * у короткого трека это его конец, позиция в плеере врёт. Проверено на Ubuntu 22.04 / 24.04.
 * asset:// WebKitGTK для медиа не открывает вовсе (MEDIA_ERR_SRC_NOT_SUPPORTED). С http-адреса
 * WebKit буферизует файл на диск сам, и чтение/перемотка точны.
 *
 * Безопасность: слушаем только 127.0.0.1 на случайном порту; отдаём только файлы, которые
 * зарегистрировало само окно (media_stream_url), по случайному 128-битному токену; последние 16.
 * На остальных системах команда возвращает ошибку (там играют blob:-адреса): generate_handler! одинаков везде.
 */

#[cfg(target_os = "linux")]
#[tauri::command]
pub fn media_stream_url(path: String) -> Result<String, String> {
    linux::register(path)
}

#[cfg(not(target_os = "linux"))]
#[tauri::command]
pub fn media_stream_url(path: String) -> Result<String, String> {
    let _ = path;
    Err("media_stream_url есть только на Linux".into())
}

#[cfg(target_os = "linux")]
mod linux {
    use std::fs::File;
    use std::io::{BufRead, BufReader, Read, Seek, SeekFrom, Write};
    use std::net::{TcpListener, TcpStream};
    use std::path::PathBuf;
    use std::sync::{Mutex, OnceLock};
    use std::time::Duration;

    /* Сколько зарегистрированных файлов помнить: две деки плеера, предзагрузка и запас */
    const KEEP: usize = 16;
    static FILES: Mutex<Vec<(String, PathBuf)>> = Mutex::new(Vec::new());
    static PORT: OnceLock<u16> = OnceLock::new();
    static START: Mutex<()> = Mutex::new(());

    pub fn register(path: String) -> Result<String, String> {
        let path = PathBuf::from(path);
        if !path.is_file() {
            return Err("Аудиофайл недоступен".into());
        }
        let port = port()?;
        let token = token()?;
        let mut files = FILES.lock().map_err(|e| e.to_string())?;
        files.push((token.clone(), path));
        if files.len() > KEEP {
            let extra = files.len() - KEEP;
            files.drain(..extra);
        }
        Ok(format!("http://127.0.0.1:{port}/{token}"))
    }

    fn port() -> Result<u16, String> {
        if let Some(p) = PORT.get() {
            return Ok(*p);
        }
        let _guard = START.lock().map_err(|e| e.to_string())?;
        if let Some(p) = PORT.get() {
            return Ok(*p);
        }
        let listener = TcpListener::bind(("127.0.0.1", 0)).map_err(|e| e.to_string())?;
        let port = listener.local_addr().map_err(|e| e.to_string())?.port();
        std::thread::Builder::new()
            .name("playly-media".into())
            .spawn(move || {
                for stream in listener.incoming().flatten() {
                    let _ = std::thread::Builder::new()
                        .name("playly-media-conn".into())
                        .spawn(move || {
                            let _ = serve(stream, port);
                        });
                }
            })
            .map_err(|e| e.to_string())?;
        let _ = PORT.set(port);
        Ok(port)
    }

    fn token() -> Result<String, String> {
        let mut bytes = [0u8; 16];
        File::open("/dev/urandom")
            .and_then(|mut f| f.read_exact(&mut bytes))
            .map_err(|e| e.to_string())?;
        Ok(bytes.iter().map(|b| format!("{b:02x}")).collect())
    }

    fn mime(path: &std::path::Path) -> &'static str {
        let ext = path.extension().and_then(|e| e.to_str()).unwrap_or("").to_ascii_lowercase();
        match ext.as_str() {
            "mp3" => "audio/mpeg",
            "wav" => "audio/wav",
            "flac" => "audio/flac",
            "ogg" | "opus" | "oga" => "audio/ogg",
            "m4a" | "aac" => "audio/mp4",
            "wma" => "audio/x-ms-wma",
            "aif" | "aiff" => "audio/aiff",
            "weba" => "audio/webm",
            "mp4" | "m4v" => "video/mp4",
            "mov" => "video/quicktime",
            "webm" => "video/webm",
            "mkv" => "video/x-matroska",
            _ => "application/octet-stream",
        }
    }

    /** Диапазон из заголовка Range (bytes=a-b, a-, -n) для файла размера size; None — диапазон не годится */
    pub(super) fn parse_range(value: &str, size: u64) -> Option<(u64, u64)> {
        let spec = value.trim().strip_prefix("bytes=")?;
        /* Несколько диапазонов WebKit не просит; берём первый */
        let (a, b) = spec.split(',').next()?.trim().split_once('-')?;
        let (a, b) = (a.trim(), b.trim());
        let (start, end) = if a.is_empty() {
            let n: u64 = b.parse().ok()?;
            if n == 0 {
                return None;
            }
            (size.saturating_sub(n), size.checked_sub(1)?)
        } else {
            let start: u64 = a.parse().ok()?;
            let end = if b.is_empty() { size.checked_sub(1)? } else { b.parse::<u64>().ok()?.min(size.checked_sub(1)?) };
            (start, end)
        };
        (start <= end && start < size).then_some((start, end))
    }

    fn serve(stream: TcpStream, port: u16) -> std::io::Result<()> {
        stream.set_read_timeout(Some(Duration::from_secs(30)))?;
        let mut reader = BufReader::new(stream.try_clone()?);
        let mut out = stream;
        let mut line = String::new();
        reader.by_ref().take(8192).read_line(&mut line)?;
        let mut parts = line.split_whitespace();
        let (method, target) = (parts.next().unwrap_or(""), parts.next().unwrap_or(""));
        let (mut range, mut host) = (None, None);
        for _ in 0..100 {
            let mut h = String::new();
            if reader.by_ref().take(8192).read_line(&mut h)? == 0 || h.trim().is_empty() {
                break;
            }
            if let Some((k, v)) = h.split_once(':') {
                match k.trim().to_ascii_lowercase().as_str() {
                    "range" => range = Some(v.trim().to_string()),
                    "host" => host = Some(v.trim().to_string()),
                    _ => {}
                }
            }
        }
        let cors = "Access-Control-Allow-Origin: *\r\nAccess-Control-Allow-Headers: Range\r\n";
        let reply = |out: &mut TcpStream, status: &str| {
            write!(out, "HTTP/1.1 {status}\r\n{cors}Content-Length: 0\r\nConnection: close\r\n\r\n")
        };
        /* Чужое имя хоста — DNS rebinding: страница из интернета под видом 127.0.0.1 */
        if host.as_deref().is_some_and(|h| h != format!("127.0.0.1:{port}")) {
            return reply(&mut out, "403 Forbidden");
        }
        if method == "OPTIONS" {
            return reply(&mut out, "204 No Content");
        }
        if method != "GET" && method != "HEAD" {
            return reply(&mut out, "405 Method Not Allowed");
        }
        let token = target.trim_start_matches('/').split(['/', '?']).next().unwrap_or("");
        let path = FILES
            .lock()
            .ok()
            .and_then(|files| files.iter().rev().find(|(t, _)| t == token).map(|(_, p)| p.clone()));
        let Some(path) = path else { return reply(&mut out, "404 Not Found") };
        let Ok(mut file) = File::open(&path) else { return reply(&mut out, "404 Not Found") };
        let size = file.metadata()?.len();
        let (status, start, end) = match range.as_deref() {
            None => ("200 OK", 0, size.saturating_sub(1)),
            Some(r) => match parse_range(r, size) {
                Some((s, e)) => ("206 Partial Content", s, e),
                None => {
                    return write!(out, "HTTP/1.1 416 Range Not Satisfiable\r\n{cors}Content-Range: bytes */{size}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
                }
            },
        };
        let len = if size == 0 { 0 } else { end - start + 1 };
        let content_range = if status.starts_with("206") { format!("Content-Range: bytes {start}-{end}/{size}\r\n") } else { String::new() };
        write!(
            out,
            "HTTP/1.1 {status}\r\n{cors}Content-Type: {}\r\nContent-Length: {len}\r\n{content_range}Accept-Ranges: bytes\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n",
            mime(&path)
        )?;
        if method == "HEAD" || len == 0 {
            return Ok(());
        }
        file.seek(SeekFrom::Start(start))?;
        /* Клиент закрыл соединение посреди ответа (перемотка, смена трека) — это не ошибка */
        let _ = std::io::copy(&mut file.take(len), &mut out);
        Ok(())
    }
}

#[cfg(all(test, target_os = "linux"))]
mod tests {
    use super::linux::parse_range;

    #[test]
    fn ranges() {
        assert_eq!(parse_range("bytes=0-", 100), Some((0, 99)));
        assert_eq!(parse_range("bytes=10-19", 100), Some((10, 19)));
        assert_eq!(parse_range("bytes=90-200", 100), Some((90, 99)));
        assert_eq!(parse_range("bytes=-10", 100), Some((90, 99)));
        assert_eq!(parse_range("bytes=-200", 100), Some((0, 99)));
        assert_eq!(parse_range("bytes=100-", 100), None);
        assert_eq!(parse_range("bytes=5-1", 100), None);
        assert_eq!(parse_range("bytes=-0", 100), None);
        assert_eq!(parse_range("items=0-1", 100), None);
        assert_eq!(parse_range("bytes=0-", 0), None);
    }
}
