/*
 * Эффекты трека: модель настроек, границы параметров, встроенные пресеты.
 * Модуль без импортов — его проверяет scripts/test.mjs напрямую.
 */

export type EffectId = 'speed' | 'reverb' | 'echo' | 'bass' | 'eightD' | 'lofi' | 'karaoke' | 'gain' | 'fade'

export interface EffectsSettings {
  /* Скорость вместе с тональностью (slowed / nightcore) */
  speed: { on: boolean; rate: number }
  /* Реверберация: доля «зала» и его размер */
  reverb: { on: boolean; mix: number; size: number }
  /* Эхо: задержка в секундах, обратная связь, громкость повторов */
  echo: { on: boolean; time: number; feedback: number; mix: number }
  /* Подъём низких частот, дБ */
  bass: { on: boolean; gain: number }
  /* 8D: звук ходит по кругу между ушами, частота в Гц и глубина */
  eightD: { on: boolean; rate: number; depth: number }
  /* Lo-fi: глухой верх, лёгкая перегрузка и «зерно» */
  lofi: { on: boolean; amount: number }
  /* Караоке: подавление голоса по центру панорамы */
  karaoke: { on: boolean; amount: number }
  /* Громкость, дБ */
  gain: { on: boolean; db: number }
  /* Нарастание и затухание — только при сохранении в файл */
  fade: { on: boolean; inSec: number; outSec: number }
}

export const EFFECT_IDS: EffectId[] = ['speed', 'reverb', 'echo', 'bass', 'eightD', 'lofi', 'karaoke', 'gain', 'fade']

/* Параметр эффекта: границы, шаг и значение по умолчанию */
export interface ParamSpec {
  key: string
  min: number
  max: number
  step: number
  def: number
  /* Как показать значение: ×, %, дБ, с, мс, Гц */
  unit: 'x' | '%' | 'db' | 's' | 'ms' | 'hz'
}

export const PARAMS: Record<EffectId, ParamSpec[]> = {
  speed: [{ key: 'rate', min: 0.5, max: 2, step: 0.01, def: 1, unit: 'x' }],
  reverb: [
    { key: 'mix', min: 0, max: 1, step: 0.01, def: 0.35, unit: '%' },
    { key: 'size', min: 0, max: 1, step: 0.01, def: 0.6, unit: '%' },
  ],
  echo: [
    { key: 'time', min: 0.05, max: 1, step: 0.01, def: 0.32, unit: 'ms' },
    { key: 'feedback', min: 0, max: 0.8, step: 0.01, def: 0.35, unit: '%' },
    { key: 'mix', min: 0, max: 1, step: 0.01, def: 0.35, unit: '%' },
  ],
  bass: [{ key: 'gain', min: 0, max: 15, step: 0.5, def: 6, unit: 'db' }],
  eightD: [
    { key: 'rate', min: 0.05, max: 1, step: 0.01, def: 0.15, unit: 'hz' },
    { key: 'depth', min: 0, max: 1, step: 0.01, def: 0.9, unit: '%' },
  ],
  lofi: [{ key: 'amount', min: 0, max: 1, step: 0.01, def: 0.6, unit: '%' }],
  karaoke: [{ key: 'amount', min: 0, max: 1, step: 0.01, def: 0.85, unit: '%' }],
  gain: [{ key: 'db', min: -12, max: 12, step: 0.5, def: 0, unit: 'db' }],
  fade: [
    { key: 'inSec', min: 0, max: 10, step: 0.1, def: 2, unit: 's' },
    { key: 'outSec', min: 0, max: 15, step: 0.1, def: 4, unit: 's' },
  ],
}

export function defaultEffects(): EffectsSettings {
  const out = {} as Record<EffectId, Record<string, number | boolean>>
  for (const id of EFFECT_IDS) {
    const block: Record<string, number | boolean> = { on: false }
    for (const p of PARAMS[id]) block[p.key] = p.def
    out[id] = block
  }
  return out as unknown as EffectsSettings
}

function clampNum(v: unknown, p: ParamSpec): number {
  const n = typeof v === 'number' ? v : typeof v === 'string' ? Number(v) : NaN
  if (!Number.isFinite(n)) return p.def
  return Math.min(p.max, Math.max(p.min, n))
}

/**
 * Настройки из чего угодно (файл, старая версия, ручная правка): неизвестное отбрасывается,
 * числа зажимаются в границы, недостающее берётся по умолчанию.
 */
export function clampEffects(raw: unknown): EffectsSettings {
  const base = defaultEffects() as unknown as Record<EffectId, Record<string, number | boolean>>
  const src = raw && typeof raw === 'object' ? (raw as Record<string, unknown>) : {}
  for (const id of EFFECT_IDS) {
    const r = src[id] && typeof src[id] === 'object' ? (src[id] as Record<string, unknown>) : {}
    base[id].on = r.on === true
    for (const p of PARAMS[id]) base[id][p.key] = clampNum(r[p.key], p)
  }
  return base as unknown as EffectsSettings
}

/** Частичные настройки (пресет) поверх выключенных эффектов */
export function withPatch(patch: PartialEffects): EffectsSettings {
  const base = defaultEffects() as unknown as Record<string, Record<string, unknown>>
  for (const [id, block] of Object.entries(patch)) {
    if (base[id] && block) base[id] = { ...base[id], ...block }
  }
  return clampEffects(base)
}

export type PartialEffects = { [K in EffectId]?: Partial<EffectsSettings[K]> }

/** Хоть один эффект меняет звук при воспроизведении (fade — только в файле) */
export function isAudible(fx: EffectsSettings | null | undefined): boolean {
  if (!fx) return false
  return EFFECT_IDS.some((id) => id !== 'fade' && fx[id].on && !isNeutral(id, fx))
}

/** Включён ли хоть один эффект (включая fade) */
export function isActive(fx: EffectsSettings | null | undefined): boolean {
  return !!fx && EFFECT_IDS.some((id) => fx[id].on && !isNeutral(id, fx))
}

/* Включён, но ничего не меняет: скорость 1×, громкость 0 дБ и т. п. */
function isNeutral(id: EffectId, fx: EffectsSettings): boolean {
  switch (id) {
    case 'speed': return Math.abs(fx.speed.rate - 1) < 1e-3
    case 'reverb': return fx.reverb.mix <= 0
    case 'echo': return fx.echo.mix <= 0
    case 'bass': return fx.bass.gain <= 0
    case 'eightD': return fx.eightD.depth <= 0
    case 'lofi': return fx.lofi.amount <= 0
    case 'karaoke': return fx.karaoke.amount <= 0
    case 'gain': return Math.abs(fx.gain.db) < 1e-3
    case 'fade': return fx.fade.inSec <= 0 && fx.fade.outSec <= 0
  }
}

/** Множитель скорости от эффектов (1 — без изменения) */
export function effectRate(fx: EffectsSettings | null | undefined): number {
  return fx && fx.speed.on ? fx.speed.rate : 1
}

export function sameEffects(a: EffectsSettings | null | undefined, b: EffectsSettings | null | undefined): boolean {
  if (!isActive(a) && !isActive(b)) return true
  if (!a || !b) return false
  return JSON.stringify(clampEffects(a)) === JSON.stringify(clampEffects(b))
}

/* ===== Пресеты ===== */

export interface BuiltinPreset {
  id: string
  /* Ключ i18n названия: effects.presets.<id> */
  patch: PartialEffects
}

export const BUILTIN_PRESETS: BuiltinPreset[] = [
  { id: 'slowedReverb', patch: { speed: { on: true, rate: 0.82 }, reverb: { on: true, mix: 0.42, size: 0.75 } } },
  { id: 'nightcore', patch: { speed: { on: true, rate: 1.25 }, bass: { on: true, gain: 3 } } },
  { id: 'eightD', patch: { eightD: { on: true, rate: 0.12, depth: 0.95 }, reverb: { on: true, mix: 0.22, size: 0.5 } } },
  { id: 'lofi', patch: { lofi: { on: true, amount: 0.65 }, speed: { on: true, rate: 0.94 }, reverb: { on: true, mix: 0.15, size: 0.35 } } },
  { id: 'bassBoost', patch: { bass: { on: true, gain: 9 } } },
  { id: 'karaoke', patch: { karaoke: { on: true, amount: 0.9 } } },
  { id: 'echo', patch: { echo: { on: true, time: 0.36, feedback: 0.42, mix: 0.4 } } },
]

export interface UserPreset {
  id: string
  name: string
  settings: EffectsSettings
}

export const MAX_PRESET_NAME = 40
export const MAX_USER_PRESETS = 100

export function cleanPresetName(name: unknown): string {
  return typeof name === 'string' ? name.replace(/\s+/g, ' ').trim().slice(0, MAX_PRESET_NAME) : ''
}

/** Свои пресеты из файла: без имени и с повтором id — отбрасываются */
export function parseUserPresets(raw: unknown): UserPreset[] {
  if (!Array.isArray(raw)) return []
  const seen = new Set<string>()
  const out: UserPreset[] = []
  for (const item of raw) {
    const r = item && typeof item === 'object' ? (item as Record<string, unknown>) : null
    const id = r && typeof r.id === 'string' ? r.id.slice(0, 64) : ''
    const name = cleanPresetName(r?.name)
    if (!id || !name || seen.has(id)) continue
    seen.add(id)
    out.push({ id, name, settings: clampEffects(r?.settings) })
    if (out.length >= MAX_USER_PRESETS) break
  }
  return out
}

/** Настройки встроенного пресета */
export function builtinSettings(id: string): EffectsSettings | null {
  const p = BUILTIN_PRESETS.find((x) => x.id === id)
  return p ? withPatch(p.patch) : null
}

/**
 * Какой пресет совпадает с настройками: { builtin: id } | { user: id } | null.
 * Нужен для подписи «Slowed + Reverb» и подсветки чипа.
 */
export function matchPreset(fx: EffectsSettings | null | undefined, user: UserPreset[]): { builtin?: string; user?: string } | null {
  if (!isActive(fx)) return null
  for (const p of user) if (sameEffects(p.settings, fx)) return { user: p.id }
  for (const p of BUILTIN_PRESETS) if (sameEffects(withPatch(p.patch), fx)) return { builtin: p.id }
  return null
}

/** Включённые эффекты по порядку — для подписи «Скорость, Эхо» */
export function activeIds(fx: EffectsSettings | null | undefined): EffectId[] {
  if (!fx) return []
  return EFFECT_IDS.filter((id) => fx[id].on && !isNeutral(id, fx))
}

/** Имя файла без запрещённых в Windows символов */
export function safeFileName(name: string): string {
  /* Управляющие символы — без регулярного выражения (правило no-control-regex) */
  const plain = Array.from(name, (ch) => (ch.charCodeAt(0) < 32 ? ' ' : ch)).join('')
  const s = plain.replace(/[<>:"/\\|?*]/g, ' ').replace(/\s+/g, ' ').trim().replace(/[. ]+$/, '')
  const reserved = /^(con|prn|aux|nul|com\d|lpt\d)$/i
  const out = s.slice(0, 150) || 'Playly'
  return reserved.test(out) ? `${out}_` : out
}

/** Длина результата в секундах: скорость меняет длительность в 1/rate раз */
export function renderedSeconds(sourceSec: number, fx: EffectsSettings): number {
  const base = sourceSec / effectRate(fx)
  /* Хвост реверберации и эха, чтобы конец не обрывался */
  return base + tailSeconds(fx)
}

export function tailSeconds(fx: EffectsSettings): number {
  let tail = 0
  if (fx.reverb.on && fx.reverb.mix > 0) tail = Math.max(tail, reverbSeconds(fx.reverb.size))
  if (fx.echo.on && fx.echo.mix > 0 && fx.echo.feedback > 0) {
    /* Повторы, пока не стихнут до −50 дБ */
    const n = Math.ceil(Math.log(0.003) / Math.log(Math.max(0.01, fx.echo.feedback)))
    tail = Math.max(tail, Math.min(12, fx.echo.time * (n + 1)))
  } else if (fx.echo.on && fx.echo.mix > 0) tail = Math.max(tail, fx.echo.time)
  /* С затуханием в конце хвост не нужен — трек и так стихает */
  if (fx.fade.on && fx.fade.outSec > 0) return Math.min(tail, 0.5)
  return tail
}

/** Длина импульса реверберации, с: 0.6 (комната) … 5 (собор) */
export function reverbSeconds(size: number): number {
  return 0.6 + Math.min(1, Math.max(0, size)) * 4.4
}

/** Громкость нарастания/затухания в момент t (сек результата) */
export function fadeGainAt(t: number, total: number, fx: EffectsSettings): number {
  if (!fx.fade.on) return 1
  let g = 1
  if (fx.fade.inSec > 0 && t < fx.fade.inSec) g *= t / fx.fade.inSec
  const outStart = total - fx.fade.outSec
  if (fx.fade.outSec > 0 && t > outStart) g *= Math.max(0, (total - t) / fx.fade.outSec)
  return Math.max(0, Math.min(1, g))
}
