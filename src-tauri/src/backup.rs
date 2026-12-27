// Резервная копия настроек: чтение выбранного файла копии с ограничением размера.
// Копия весит килобайты; огромный «файл копии» не читается в память целиком, а сразу отклоняется.
// Разбор и проверка содержимого — на стороне интерфейса (src/lib/backupFormat.ts).

use std::fs;
use std::io::Read;

const MAX_BACKUP_BYTES: u64 = 2 * 1024 * 1024;

/// Err("tooBig") — больше 2 МБ, Err("notText") — не UTF-8, Err("notFile") — не файл.
#[tauri::command]
pub async fn backup_read_file(path: String) -> Result<String, String> {
    tauri::async_runtime::spawn_blocking(move || {
        let meta = fs::metadata(&path).map_err(|e| e.to_string())?;
        if !meta.is_file() {
            return Err("notFile".into());
        }
        if meta.len() > MAX_BACKUP_BYTES {
            return Err("tooBig".into());
        }
        // Файл мог вырасти между проверкой и чтением — читаем не больше предела + 1 байт
        let mut bytes = Vec::new();
        fs::File::open(&path)
            .map_err(|e| e.to_string())?
            .take(MAX_BACKUP_BYTES + 1)
            .read_to_end(&mut bytes)
            .map_err(|e| e.to_string())?;
        if bytes.len() as u64 > MAX_BACKUP_BYTES {
            return Err("tooBig".into());
        }
        String::from_utf8(bytes).map_err(|_| "notText".to_string())
    })
    .await
    .map_err(|e| e.to_string())?
}
