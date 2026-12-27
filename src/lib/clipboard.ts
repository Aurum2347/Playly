/*
 * Копирование текста в буфер обмена. WebKitGTK (Linux) отклоняет navigator.clipboard,
 * если вызов пришёл не прямо из клика: из системного меню (lib/nativeMenu), после await и т. п.
 * Тогда копируем старым способом — через скрытое поле и document.execCommand('copy').
 */

function copyViaTextarea(text: string): boolean {
  const active = document.activeElement as HTMLElement | null
  const area = document.createElement('textarea')
  area.value = text
  area.setAttribute('readonly', '')
  area.style.cssText = 'position:fixed;left:-9999px;top:0;opacity:0;pointer-events:none'
  document.body.appendChild(area)
  area.select()
  let ok: boolean
  try {
    ok = document.execCommand('copy')
  } catch {
    ok = false
  }
  area.remove()
  /* Фокус возвращаем туда, где он был до копирования */
  active?.focus?.({ preventScroll: true })
  return ok
}

/** Скопировать текст; false — не вышло ни одним способом */
export async function copyText(text: string): Promise<boolean> {
  try {
    await navigator.clipboard.writeText(text)
    return true
  } catch (e) {
    if (copyViaTextarea(text)) return true
    console.warn('[clipboard] Не удалось скопировать текст:', e)
    return false
  }
}
