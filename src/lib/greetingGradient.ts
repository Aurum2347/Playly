/*
 * Градиент ника в приветствии на главной («Добрый вечер, …»).
 * Нет настройки (null) — стандартный вид из HomeView.css (зависит от темы).
 * Модуль без импортов: его проверяет scripts/test.mjs.
 */

export interface GreetingGradient {
  /* 2–4 цвета #rrggbb */
  stops: string[]
  /* Угол в градусах, 0–360 */
  angle: number
  /* Медленный перелив; выключен в режиме энергосбережения и при «уменьшить движение» */
  shimmer: boolean
}

export const GREETING_MIN_STOPS = 2
export const GREETING_MAX_STOPS = 4

/* Фон приложения в тёмной и светлой теме (src/index.css, --bg) */
export const THEME_BG = { dark: '#0a0a0c', light: '#f2f2f5' } as const

/* Ниже этого контраста с фоном имя читается плохо: редактор предупреждает, на главной добавляется обводка */
export const GREETING_WARN_CONTRAST = 2.2
/* Тот же порог: предупреждение обещает обводку — значит, они включаются вместе */
export const GREETING_LOW_CONTRAST = GREETING_WARN_CONTRAST

/* Средние по яркости цвета: читаются и в тёмной (контраст ≥ 4.5), и в светлой теме (≥ 2.4) */
export const GREETING_PRESETS: Array<{ id: string; stops: string[]; angle: number }> = [
  { id: 'lavender', stops: ['#8b80ff', '#b07cff'], angle: 120 },
  { id: 'sunset', stops: ['#ff6a3d', '#f0437a', '#a35cff'], angle: 110 },
  { id: 'ocean', stops: ['#1f9fe8', '#4a6cff'], angle: 120 },
  { id: 'mint', stops: ['#17b377', '#1597aa'], angle: 135 },
  { id: 'gold', stops: ['#d18b00', '#e2631a'], angle: 120 },
  { id: 'neon', stops: ['#ec44c0', '#7a5cff', '#169fd0'], angle: 100 },
]

const HEX6 = /^#[\da-f]{6}$/i

/** Приводит #rgb / #rrggbb к #rrggbb в нижнем регистре; иначе null */
export function normalizeHex(value: unknown): string | null {
  if (typeof value !== 'string') return null
  const v = value.trim().toLowerCase()
  if (HEX6.test(v)) return v
  if (/^#[\da-f]{3}$/.test(v)) return `#${v[1]}${v[1]}${v[2]}${v[2]}${v[3]}${v[3]}`
  return null
}

/** Настройка из profile.json; всё непонятное — null (стандартный вид) */
export function normalizeGreeting(raw: unknown): GreetingGradient | null {
  if (!raw || typeof raw !== 'object') return null
  const r = raw as Record<string, unknown>
  const stops = Array.isArray(r.stops)
    ? r.stops.map(normalizeHex).filter((s): s is string => !!s).slice(0, GREETING_MAX_STOPS)
    : []
  if (stops.length < GREETING_MIN_STOPS) return null
  const angleRaw = typeof r.angle === 'number' && Number.isFinite(r.angle) ? r.angle : 120
  const angle = Math.round(((angleRaw % 360) + 360) % 360)
  return { stops, angle, shimmer: r.shimmer === true }
}

/** CSS-градиент. В RTL угол зеркалится: первый цвет остаётся в начале строки */
export function greetingCss(g: GreetingGradient, rtl = false): string {
  const angle = rtl ? (360 - g.angle) % 360 : g.angle
  /* Для перелива цвета повторяются в обратном порядке: при сдвиге фона нет резкого шва */
  const stops = g.shimmer ? [...g.stops, ...g.stops.slice(0, -1).reverse()] : g.stops
  return `linear-gradient(${angle}deg, ${stops.join(', ')})`
}

/* ===== Контраст (WCAG) ===== */

export function hexToRgb(hex: string): [number, number, number] | null {
  const h = normalizeHex(hex)
  if (!h) return null
  return [parseInt(h.slice(1, 3), 16), parseInt(h.slice(3, 5), 16), parseInt(h.slice(5, 7), 16)]
}

function luminance([r, g, b]: [number, number, number]): number {
  const lin = (c: number) => {
    const s = c / 255
    return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4
  }
  return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)
}

/** Контраст двух цветов, 1–21 */
export function contrastRatio(a: string, b: string): number {
  const ca = hexToRgb(a)
  const cb = hexToRgb(b)
  if (!ca || !cb) return 21
  const la = luminance(ca)
  const lb = luminance(cb)
  return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05)
}

/** Худший контраст среди цветов градиента */
export function minContrast(g: GreetingGradient, bg: string): number {
  return Math.min(...g.stops.map((s) => contrastRatio(s, bg)))
}

/** Темы, в которых ник будет читаться плохо */
export function weakThemes(g: GreetingGradient, limit = GREETING_WARN_CONTRAST): Array<'dark' | 'light'> {
  return (['dark', 'light'] as const).filter((theme) => minContrast(g, THEME_BG[theme]) < limit)
}
