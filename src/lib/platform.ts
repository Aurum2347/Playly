/*
 * Операционная система, на которой запущен Playly. Определяется синхронно по WebView:
 * WebView2 (Windows) пишет в userAgent «Windows», WebKitGTK (Linux) — «Linux», WKWebView — «Mac».
 * Без navigator (тесты в Node) считаем, что это Windows, — так модули ведут себя как раньше.
 */

const ua = typeof navigator === 'undefined' ? 'Windows' : `${navigator.userAgent} ${navigator.platform ?? ''}`

export const isWindows = /windows|win32|win64/i.test(ua)
export const isMac = !isWindows && /mac/i.test(ua)
export const isLinux = !isWindows && !isMac && /linux|x11/i.test(ua)

/** Расширения для фильтра диалога в обоих регистрах: GTK сравнивает их с учётом регистра (Song.MP3) */
export function anyCaseExtensions(exts: readonly string[]): string[] {
  return [...new Set(exts.flatMap((e) => [e.toLowerCase(), e.toUpperCase()]))]
}
