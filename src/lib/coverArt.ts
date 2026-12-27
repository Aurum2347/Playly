/*
 * Обложка «по умолчанию» для треков и плейлистов без картинки: мягкий градиент из подобранной палитры,
 * выбранный по хешу названия и исполнителя — у одного и того же трека всегда один и тот же цвет.
 * Здесь только чистая логика (без DOM и импортов) — её проверяет scripts/test.mjs.
 */

export interface CoverLook {
  /* Два цвета градиента (#rrggbb) и его направление в градусах */
  a: string
  b: string
  angle: number
  /* Цвет значка поверх градиента — светлый или тёмный, что контрастнее */
  fg: string
  /* Вид из палитры: номер пары (×2 + порядок цветов) и направления — заглушка берёт цвета из общих
     CSS-правил (presetCss), а не из своего style: в длинном списке это заметно быстрее */
  preset?: { pair: number; angle: number }
}

/* Пары подобраны так, чтобы белый значок читался на обоих концах (контраст ≥ 3:1) и в светлой, и в тёмной теме */
export const COVER_PALETTE: ReadonlyArray<readonly [string, string]> = [
  ['#5b4bdb', '#a24fd6'], // фиалка
  ['#3557d4', '#3f86d8'], // кобальт
  ['#1f6fa8', '#1f8f8a'], // океан
  ['#12807a', '#2f8c50'], // бирюза
  ['#2f7f45', '#6d8a22'], // луг
  ['#a8501a', '#b5711e'], // янтарь
  ['#c2413d', '#cf6248'], // коралл
  ['#b8336a', '#cc4f82'], // роза
  ['#9c2f9e', '#c4469a'], // фуксия
  ['#6a3a8c', '#a84a84'], // слива
  ['#3d4a66', '#62738f'], // сланец
  ['#2b2f7a', '#5a4fb0'], // полночь
  ['#2d5e4a', '#4a8058'], // хвоя
  ['#8f3b2a', '#b5583a'], // кирпич
  ['#2f5d8c', '#5580b0'], // деним
  ['#c2410c', '#c92a6e'], // закат
]

export const COVER_ANGLES: readonly number[] = [135, 155, 115, 200, 45, 170]

export const LIGHT_FG = '#ffffff'
export const DARK_FG = '#15171c'

/** FNV-1a (32 бита): быстрый и стабильный между запусками хеш строки */
export function hashString(s: string): number {
  let h = 0x811c9dc5
  for (let i = 0; i < s.length; i++) {
    h ^= s.charCodeAt(i)
    h = Math.imul(h, 0x01000193)
  }
  return h >>> 0
}

/** Перемешивание битов (fmix32 из MurmurHash3): у FNV младшие биты почти не меняются у похожих строк
 *  («Track 1», «Track 2»…), а цвет берётся именно из них */
export function mixHash(x: number): number {
  let h = x >>> 0
  h = Math.imul(h ^ (h >>> 16), 0x85ebca6b)
  h = Math.imul(h ^ (h >>> 13), 0xc2b2ae35)
  return (h ^ (h >>> 16)) >>> 0
}

/** Ключ трека для цвета: исполнитель + название, без регистра; если их нет — путь к файлу */
export function coverSeed(t: { title?: string | null; artist?: string | null; filePath?: string | null }): string {
  const title = (t.title ?? '').trim().toLowerCase()
  const artist = (t.artist ?? '').trim().toLowerCase()
  if (title || artist) return `${artist}\u0000${title}`
  return (t.filePath ?? '').trim().toLowerCase()
}

/* ===== Цвета ===== */

export function normalizeHex(value: string | null | undefined): string | null {
  if (typeof value !== 'string') return null
  const v = value.trim().toLowerCase()
  if (/^#[\da-f]{6}$/.test(v)) return v
  if (/^#[\da-f]{3}$/.test(v)) return `#${v[1]}${v[1]}${v[2]}${v[2]}${v[3]}${v[3]}`
  return null
}

export function hexToRgb(hex: string): [number, number, number] {
  const v = normalizeHex(hex) ?? '#000000'
  return [parseInt(v.slice(1, 3), 16), parseInt(v.slice(3, 5), 16), parseInt(v.slice(5, 7), 16)]
}

export function rgbToHex(r: number, g: number, b: number): string {
  const c = (x: number) => Math.max(0, Math.min(255, Math.round(x))).toString(16).padStart(2, '0')
  return `#${c(r)}${c(g)}${c(b)}`
}

/** HSL: h 0..360, s и l 0..1 */
export function hexToHsl(hex: string): [number, number, number] {
  const [r, g, b] = hexToRgb(hex).map((x) => x / 255)
  const max = Math.max(r, g, b)
  const min = Math.min(r, g, b)
  const l = (max + min) / 2
  if (max === min) return [0, 0, l]
  const d = max - min
  const s = l > 0.5 ? d / (2 - max - min) : d / (max + min)
  let h = max === r ? (g - b) / d + (g < b ? 6 : 0) : max === g ? (b - r) / d + 2 : (r - g) / d + 4
  h *= 60
  return [h, s, l]
}

export function hslToHex(h: number, s: number, l: number): string {
  const hh = (((h % 360) + 360) % 360) / 360
  const ss = Math.max(0, Math.min(1, s))
  const ll = Math.max(0, Math.min(1, l))
  if (ss === 0) return rgbToHex(ll * 255, ll * 255, ll * 255)
  const q = ll < 0.5 ? ll * (1 + ss) : ll + ss - ll * ss
  const p = 2 * ll - q
  const ch = (t: number) => {
    const x = t < 0 ? t + 1 : t > 1 ? t - 1 : t
    if (x < 1 / 6) return p + (q - p) * 6 * x
    if (x < 1 / 2) return q
    if (x < 2 / 3) return p + (q - p) * (2 / 3 - x) * 6
    return p
  }
  return rgbToHex(ch(hh + 1 / 3) * 255, ch(hh) * 255, ch(hh - 1 / 3) * 255)
}

/** Относительная яркость по WCAG 2 */
export function relativeLuminance(hex: string): number {
  const [r, g, b] = hexToRgb(hex).map((x) => {
    const c = x / 255
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4
  })
  return 0.2126 * r + 0.7152 * g + 0.0722 * b
}

export function contrastRatio(x: string, y: string): number {
  const a = relativeLuminance(x)
  const b = relativeLuminance(y)
  return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05)
}

/** Значок контрастнее на обоих концах градиента: белый или почти чёрный */
export function glyphColor(a: string, b: string): string {
  const light = Math.min(contrastRatio(LIGHT_FG, a), contrastRatio(LIGHT_FG, b))
  const dark = Math.min(contrastRatio(DARK_FG, a), contrastRatio(DARK_FG, b))
  return light >= 3 || light >= dark ? LIGHT_FG : DARK_FG
}

/** "r, g, b" для rgba(var(--tint), a) — подсветка фона под цвет обложки-заглушки */
export function lookTint(look: CoverLook): string {
  const [r1, g1, b1] = hexToRgb(look.a)
  const [r2, g2, b2] = hexToRgb(look.b)
  return `${Math.round((r1 + r2) / 2)}, ${Math.round((g1 + g2) / 2)}, ${Math.round((b1 + b2) / 2)}`
}

/* ===== Вид обложки ===== */

/** Автоматический вид по ключу (coverSeed): цвет пары, направление и порядок цветов — из разных битов хеша */
export function lookFromSeed(seed: string): CoverLook {
  const h = mixHash(hashString(seed))
  const pi = h % COVER_PALETTE.length
  const ai = (h >>> 8) % COVER_ANGLES.length
  const swap = (h >>> 16) & 1
  const [x, y] = COVER_PALETTE[pi]
  const [a, b] = swap ? [y, x] : [x, y]
  return { a, b, angle: COVER_ANGLES[ai], fg: glyphColor(a, b), preset: { pair: pi * 2 + swap, angle: ai } }
}

/** Общие правила для видов из палитры: .cover-ph[data-ph="N"] — цвета, [data-pa="N"] — направление */
export function presetCss(): string {
  const pairs = COVER_PALETTE.flatMap(([x, y], i) => [[x, y], [y, x]].map(([a, b], swap) =>
    `.cover-ph[data-ph="${i * 2 + swap}"]{--ph-a:${a};--ph-b:${b};--ph-fg:${glyphColor(a, b)}}`))
  const angles = COVER_ANGLES.map((g, i) => `.cover-ph[data-pa="${i}"]{--ph-angle:${g}deg}`)
  return [...pairs, ...angles].join('\n')
}

/**
 * Вид из одного выбранного цвета: второй цвет градиента — соседний оттенок, сдвинутый по яркости
 * в сторону от значка, поэтому значок на нём читается не хуже, чем на выбранном цвете.
 */
export function lookFromColor(hex: string, angle = 135): CoverLook {
  const a = normalizeHex(hex) ?? COVER_PALETTE[0][0]
  const fg = contrastRatio(LIGHT_FG, a) >= contrastRatio(DARK_FG, a) ? LIGHT_FG : DARK_FG
  const [h, s, l] = hexToHsl(a)
  const step = fg === LIGHT_FG ? -0.02 : 0.02
  /* Соседний оттенок бывает заметно ярче (красный → оранжевый): двигаем яркость дальше, пока значок
     на нём не станет читаться хотя бы как на выбранном цвете (или на 3:1) */
  const need = Math.min(3, contrastRatio(fg, a))
  let ll = l + step * 4
  let b = hslToHex(h + 24, s, ll)
  for (let i = 0; i < 40 && contrastRatio(fg, b) < need; i++) {
    ll = Math.max(0, Math.min(1, ll + step))
    b = hslToHex(h + 24, s, ll)
  }
  return { a, b, angle, fg }
}

/** Случайный приятный цвет: насыщенный, но не кислотный, средней яркости */
export function randomCoverColor(rand: () => number = Math.random): string {
  return hslToHex(rand() * 360, 0.45 + rand() * 0.3, 0.36 + rand() * 0.14)
}

/* Быстрый выбор цвета в генераторе: часть палитры + светлый и тёмный, чтобы было видно, что можно любой */
export const COVER_SWATCHES: readonly string[] = [
  COVER_PALETTE[0][0], COVER_PALETTE[1][0], COVER_PALETTE[3][0], COVER_PALETTE[4][0],
  COVER_PALETTE[5][0], COVER_PALETTE[6][0], COVER_PALETTE[7][0], '#f2c94c', '#1d1f26',
]

/* ---------- Значок созданной обложки (генератор в «Изменить трек») ---------- */

/* Часть значка в сетке 24 × 24: контур толщиной 1.7, по желанию с заливкой. Одни и те же данные
   рисует и SVG в выборе значка, и холст (Path2D) — превью совпадает с сохранённой картинкой */
export interface CoverGlyphPart { d: string; fill?: boolean }
export interface CoverGlyph { id: string; parts: readonly CoverGlyphPart[] }

/* Кружок как путь: Path2D и SVG понимают его одинаково */
const ring = (cx: number, cy: number, r: number) => `M${cx - r} ${cy}a${r} ${r} 0 1 0 ${r * 2} 0a${r} ${r} 0 1 0 ${-r * 2} 0Z`

export const COVER_GLYPHS: readonly CoverGlyph[] = [
  /* Нотки — тот же рисунок, что у автоматической заглушки (CoverPlaceholder) */
  { id: 'note', parts: [{ d: 'M9 17.5V5.2l11-2v12.3' }, { d: ring(6.5, 17.5, 2.6), fill: true }, { d: ring(17.5, 15.5, 2.6), fill: true }] },
  { id: 'note1', parts: [{ d: 'M12 18V4c1.5 2.5 5.5 3 6 7' }, { d: ring(9.4, 18, 2.6), fill: true }] },
  { id: 'headphones', parts: [{ d: 'M4 15.5v-3.5a8 8 0 0 1 16 0v3.5' },
    { d: 'M4 14h2.5a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1Z', fill: true },
    { d: 'M20 14h-2.5a1 1 0 0 0-1 1v4a1 1 0 0 0 1 1H19a1 1 0 0 0 1-1Z', fill: true }] },
  { id: 'mic', parts: [{ d: 'M9 6a3 3 0 0 1 6 0v5a3 3 0 0 1-6 0Z', fill: true }, { d: 'M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21M8.5 21h7' }] },
  { id: 'vinyl', parts: [{ d: ring(12, 12, 9) }, { d: ring(12, 12, 2.5), fill: true }, { d: 'M7 10a5.3 5.3 0 0 1 3-3.2M17 14a5.3 5.3 0 0 1-3 3.2' }] },
  { id: 'heart', parts: [{ d: 'M12 20s-7.5-4.6-7.5-10.2A4.3 4.3 0 0 1 12 7.2a4.3 4.3 0 0 1 7.5 2.6C19.5 15.4 12 20 12 20Z', fill: true }] },
  { id: 'star', parts: [{ d: 'M12 3.5l2.6 5.4 5.9.8-4.3 4.1 1 5.8L12 16.8l-5.2 2.8 1-5.8-4.3-4.1 5.9-.8Z', fill: true }] },
  { id: 'flame', parts: [{ d: 'M12 21c-3.6 0-6-2.5-6-5.8 0-3.3 2.4-5.2 3.6-8.2.4 1.9 1.4 3 2.4 3.4C12.4 7.7 13 5 15 3c.6 3.2 3 5.4 3 9.8 0 4.5-2.6 8.2-6 8.2Z', fill: true }] },
  { id: 'moon', parts: [{ d: 'M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5Z', fill: true }] },
  { id: 'sun', parts: [{ d: ring(12, 12, 4), fill: true },
    { d: 'M12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4' }] },
  { id: 'bolt', parts: [{ d: 'M13 2.5 5 13.5h6l-1 8 8-11h-6Z', fill: true }] },
  { id: 'guitar', parts: [
    { d: 'M10.3 9.2c1-1 2.8-1.1 3.7-.2s.8 2.7-.2 3.7c-.4.4-.5 1-.3 1.6.6 1.6.2 3.4-1.1 4.7-2 2-5.2 2.1-7.1.2s-1.8-5.1.2-7.1c1.3-1.3 3.1-1.7 4.7-1.1.6.2 1.2.1 1.6-.3Z', fill: true },
    { d: 'M12.5 11.5 19 5M17.5 3.5l3 3' }] },
  { id: 'keys', parts: [
    { d: 'M5 5h14a1.5 1.5 0 0 1 1.5 1.5v11A1.5 1.5 0 0 1 19 19H5a1.5 1.5 0 0 1-1.5-1.5v-11A1.5 1.5 0 0 1 5 5Z' },
    { d: 'M7.6 5h1.8v7h-1.8ZM11.1 5h1.8v7h-1.8ZM14.6 5h1.8v7h-1.8Z', fill: true }, { d: 'M8.5 12v7M12 12v7M15.5 12v7' }] },
  { id: 'wave', parts: [{ d: 'M2.5 12h2l2-5 3 10 3-13 3 12 2-6 1.5 2h2.5' }] },
  { id: 'leaf', parts: [{ d: 'M5 19c0-8 5-14 15-14 0 10-6 15-14 15Z', fill: true }, { d: 'M4 20l3-3' }] },
  { id: 'none', parts: [] },
]
export const DEFAULT_COVER_GLYPH = 'note'

/* Значок: один из готовых или свой символ (1–2 знака, эмодзи тоже) */
export type CoverIcon = { kind: 'glyph'; id: string } | { kind: 'text'; text: string }
/* Вид созданной обложки: CoverLook + значок и его размер (доля стороны) */
export interface CoverArtLook extends CoverLook { icon?: CoverIcon; iconScale?: number }

export const ICON_SCALE_MIN = 0.25
export const ICON_SCALE_MAX = 0.6
export const ICON_SCALE_DEFAULT = 0.4
export function clampIconScale(v: unknown): number {
  const n = typeof v === 'number' && Number.isFinite(v) ? v : ICON_SCALE_DEFAULT
  return Math.round(Math.min(ICON_SCALE_MAX, Math.max(ICON_SCALE_MIN, n)) * 100) / 100
}

export const coverGlyph = (id: string | null | undefined): CoverGlyph | null => COVER_GLYPHS.find((g) => g.id === id) ?? null

/** Свой символ: без пробелов по краям и управляющих знаков, не больше двух видимых знаков (эмодзи целиком) */
export function coverSymbol(raw: string | null | undefined): string {
  // eslint-disable-next-line no-control-regex
  const s = (raw ?? '').replace(/[\u0000-\u001f\u007f-\u009f\u2028\u2029]/g, '').trim()
  if (!s) return ''
  const Seg = (Intl as unknown as { Segmenter?: new (l?: string, o?: { granularity: string }) => { segment(t: string): Iterable<{ segment: string }> } }).Segmenter
  const parts = Seg ? Array.from(new Seg(undefined, { granularity: 'grapheme' }).segment(s), (x) => x.segment) : Array.from(s)
  return parts.filter((p) => p.trim()).slice(0, 2).join('')
}

/* Что генератор запоминает между открытиями (localStorage playly.coverGen.last) */
export interface CoverGenPrefs { icon: CoverIcon; scale: number; color: string | null; angle: number }
export const DEFAULT_COVER_GEN_PREFS: CoverGenPrefs = { icon: { kind: 'glyph', id: DEFAULT_COVER_GLYPH }, scale: ICON_SCALE_DEFAULT, color: null, angle: COVER_ANGLES[0] }

/** Разобрать сохранённое; всё битое или чужое — к значениям по умолчанию */
export function parseCoverGenPrefs(raw: string | null | undefined): CoverGenPrefs {
  let v: Record<string, unknown> = {}
  try {
    const parsed: unknown = raw ? JSON.parse(raw) : null
    if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) v = parsed as Record<string, unknown>
  } catch { /* битое — по умолчанию */ }
  const ic = (v.icon && typeof v.icon === 'object' ? v.icon : {}) as Record<string, unknown>
  let icon: CoverIcon = DEFAULT_COVER_GEN_PREFS.icon
  if (ic.kind === 'glyph' && typeof ic.id === 'string' && coverGlyph(ic.id)) icon = { kind: 'glyph', id: ic.id }
  else if (ic.kind === 'text' && typeof ic.text === 'string' && coverSymbol(ic.text)) icon = { kind: 'text', text: coverSymbol(ic.text) }
  const angle = typeof v.angle === 'number' && COVER_ANGLES.includes(v.angle) ? v.angle : DEFAULT_COVER_GEN_PREFS.angle
  return { icon, scale: clampIconScale(v.scale), color: normalizeHex(typeof v.color === 'string' ? v.color : null), angle }
}
