/*
 * ===== Резервная копия настроек: формат, строгая проверка и план применения =====
 * Чистый модуль без импортов: его целиком проверяет scripts/test.mjs. Чтение и запись файлов — в backup.ts.
 *
 * Файл playly-backup-ГГГГ-ММ-ДД.json:
 *   { format: 'playly-settings-backup', formatVersion: 1, appVersion, createdAt, platform,
 *     sections: { app: { settings, profile, effects, os }, plugins: {} } }
 * sections.plugins зарезервирован под настройки плагинов: пока плагинов нет, там пустой объект,
 *   а при импорте его содержимое пропускается (попадает в список «пропущено»).
 * В копии только настройки: ни кода, ни путей к программам, ни скриптов. Библиотека, плейлисты,
 *   лайки, история, обложки, тексты песен, картинки, шрифты и кэш в неё не входят.
 * null у ключа значит «значение по умолчанию»: при импорте ключ удаляется из файла настроек.
 */

export const BACKUP_FORMAT = 'playly-settings-backup'
export const BACKUP_FORMAT_VERSION = 1
/* Копия настроек весит килобайты; всё, что больше, — не наша копия */
export const MAX_BACKUP_BYTES = 2 * 1024 * 1024

const MAX_DEPTH = 6
const MAX_STRING = 200
const MAX_ARRAY = 200
const MAX_OBJECT_KEYS = 80
const FORBIDDEN_KEYS = new Set(['__proto__', 'constructor', 'prototype'])
const KEY_RE = /^[A-Za-z][A-Za-z0-9_-]{0,47}$/
/* Имя файла картинки внутри папки Playly: без путей, без «..» */
export const SAFE_FILE_RE = /^[A-Za-z0-9_-][A-Za-z0-9._-]{0,99}$/

export type BackupGroup = 'appearance' | 'profile' | 'language' | 'playback' | 'equalizer' | 'effects' | 'discord' | 'mini' | 'system'
export const BACKUP_GROUPS: BackupGroup[] = ['appearance', 'profile', 'language', 'playback', 'equalizer', 'effects', 'discord', 'mini', 'system']

/* settings — settings.json, profile — profile.json, effects — effects.json (только свои пресеты), os — система */
export type BackupStore = 'settings' | 'profile' | 'effects' | 'os'
export const BACKUP_STORES: BackupStore[] = ['settings', 'profile', 'effects', 'os']

type Spec =
  | { t: 'bool' }
  | { t: 'num'; min: number; max: number }
  | { t: 'enum'; v: readonly string[] }
  | { t: 'str'; max: number; re: RegExp }
  | { t: 'obj' }
  | { t: 'arr' }

interface Field {
  store: BackupStore
  key: string
  group: BackupGroup
  spec: Spec
}

const bool: Spec = { t: 'bool' }
const obj: Spec = { t: 'obj' }
const arr: Spec = { t: 'arr' }
const f = (store: BackupStore, group: BackupGroup, key: string, spec: Spec): Field => ({ store, key, group, spec })

/* Белый список: только эти ключи читаются из копии и только они пишутся в хранилища */
export const BACKUP_FIELDS: Field[] = [
  f('settings', 'appearance', 'theme', { t: 'enum', v: ['dark', 'light', 'system'] }),
  f('settings', 'appearance', 'uiScale', { t: 'num', min: 25, max: 400 }),
  f('settings', 'appearance', 'appIcon', obj),
  f('settings', 'appearance', 'appBackdrop', obj),
  f('settings', 'appearance', 'particles', obj),
  f('profile', 'profile', 'avatarShape', { t: 'enum', v: ['circle', 'square'] }),
  f('profile', 'profile', 'card', obj),
  f('profile', 'profile', 'banner', obj),
  f('profile', 'profile', 'greeting', obj),
  f('settings', 'language', 'language', { t: 'str', max: 24, re: /^[a-z]{2,3}(-[A-Za-z0-9]{1,8}){0,2}$/ }),
  f('settings', 'language', 'changelogLanguage', { t: 'enum', v: ['ru', 'en'] }),
  f('settings', 'playback', 'volume', { t: 'num', min: 0, max: 100 }),
  f('settings', 'playback', 'isMuted', bool),
  f('settings', 'playback', 'crossfade', { t: 'num', min: 0, max: 12 }),
  f('settings', 'playback', 'manualCrossfade', bool),
  f('settings', 'playback', 'crossfadeCurve', { t: 'enum', v: ['equal', 'linear', 'smooth'] }),
  f('settings', 'playback', 'normalization', bool),
  f('settings', 'playback', 'channelMode', { t: 'enum', v: ['original', 'mono', 'stereo'] }),
  f('settings', 'playback', 'pauseOnDeviceLoss', bool),
  f('settings', 'playback', 'visualizer', bool),
  f('settings', 'equalizer', 'eqEnabled', bool),
  f('settings', 'equalizer', 'eq', { t: 'str', max: 64, re: /^[A-Za-z0-9_-]+$/ }),
  f('settings', 'equalizer', 'eqCustomPresets', arr),
  f('effects', 'effects', 'presets', arr),
  f('settings', 'discord', 'discordRpc', bool),
  f('settings', 'discord', 'discordParts', obj),
  f('settings', 'mini', 'miniPreferences', obj),
  f('settings', 'system', 'powerSave', bool),
  f('settings', 'system', 'streamerMode', bool),
  f('settings', 'system', 'trayNotice', bool),
  f('settings', 'system', 'checkUpdatesOnStartup', bool),
  f('settings', 'system', 'autoUpdate', bool),
  f('settings', 'system', 'syncMode', { t: 'enum', v: ['auto', 'manual'] }),
  f('os', 'system', 'autostart', bool),
]

export type BackupData = Record<BackupStore, Record<string, unknown>>

const isPlainObject = (v: unknown): v is Record<string, unknown> => {
  if (!v || typeof v !== 'object' || Array.isArray(v)) return false
  const proto = Object.getPrototypeOf(v)
  return proto === Object.prototype || proto === null
}

/* Управляющие символы и угловые скобки убираются: в настройках им взяться неоткуда */
// eslint-disable-next-line no-control-regex
const cleanString = (s: string, max = MAX_STRING) => s.replace(/[\u0000-\u001f\u007f<>]/g, '').slice(0, max)

/**
 * Чистый JSON: числа только конечные, строки и массивы ограничены, ключи — простые имена
 * (без __proto__/constructor/prototype), вложенность — не глубже MAX_DEPTH. Лишнее отбрасывается
 * и записывается в ignored. undefined — значение целиком не годится.
 */
export function sanitizeJson(v: unknown, path: string, ignored: string[], depth = 0): unknown {
  if (v === null || typeof v === 'boolean') return v
  if (typeof v === 'number') return Number.isFinite(v) ? v : undefined
  if (typeof v === 'string') return cleanString(v)
  if (depth >= MAX_DEPTH) {
    ignored.push(`${path} (depth)`)
    return undefined
  }
  if (Array.isArray(v)) {
    if (v.length > MAX_ARRAY) ignored.push(`${path}[${MAX_ARRAY}…]`)
    const out: unknown[] = []
    v.slice(0, MAX_ARRAY).forEach((item, i) => {
      const clean = sanitizeJson(item, `${path}[${i}]`, ignored, depth + 1)
      if (clean !== undefined) out.push(clean)
    })
    return out
  }
  if (!isPlainObject(v)) return undefined
  const out: Record<string, unknown> = {}
  let count = 0
  for (const key of Object.keys(v)) {
    if (FORBIDDEN_KEYS.has(key) || !KEY_RE.test(key) || count >= MAX_OBJECT_KEYS) {
      ignored.push(`${path}.${cleanString(key, 48)}`)
      continue
    }
    const clean = sanitizeJson(v[key], `${path}.${key}`, ignored, depth + 1)
    if (clean === undefined) ignored.push(`${path}.${key}`)
    else {
      out[key] = clean
      count++
    }
  }
  return out
}

/* Ссылки на картинки: имя файла — только простое имя из SAFE_FILE_RE, blob-url никогда не сохраняется */
function scrubRefs(v: unknown): unknown {
  if (Array.isArray(v)) return v.map(scrubRefs)
  if (!isPlainObject(v)) return v
  const out: Record<string, unknown> = {}
  for (const [key, item] of Object.entries(v)) {
    if (key === 'url' || key === 'path') continue
    if (key === 'file') out[key] = typeof item === 'string' && SAFE_FILE_RE.test(item) && !item.includes('..') ? item : null
    else out[key] = scrubRefs(item)
  }
  return out
}

/* Поля, которые никогда не попадают в копию: правила частиц привязаны к трекам этой библиотеки */
const DROP_KEYS: Record<string, string[]> = { particles: ['rules'] }

/** Проверяет одно значение по белому списку. undefined — значение не подходит; null — «по умолчанию» */
export function checkField(field: Field, raw: unknown, ignored: string[]): unknown {
  if (raw === null) return null
  const s = field.spec
  const path = `${field.store}.${field.key}`
  switch (s.t) {
    case 'bool':
      return typeof raw === 'boolean' ? raw : undefined
    case 'num':
      return typeof raw === 'number' && Number.isFinite(raw) ? Math.min(s.max, Math.max(s.min, raw)) : undefined
    case 'enum':
      return typeof raw === 'string' && s.v.includes(raw) ? raw : undefined
    case 'str':
      return typeof raw === 'string' && raw.length <= s.max && s.re.test(raw) ? raw : undefined
    case 'arr':
      return Array.isArray(raw) ? scrubRefs(sanitizeJson(raw, path, ignored)) : undefined
    case 'obj': {
      if (!isPlainObject(raw)) return undefined
      const clean = scrubRefs(sanitizeJson(raw, path, ignored)) as Record<string, unknown>
      for (const key of DROP_KEYS[field.key] ?? []) delete clean[key]
      return clean
    }
  }
}

export interface BackupMeta {
  formatVersion: number
  appVersion: string
  createdAt: string
  platform: string
}

export interface ParsedBackup {
  meta: BackupMeta
  data: BackupData
  /* Группы, для которых в копии есть хотя бы одно годное значение */
  groups: BackupGroup[]
  /* Неизвестные ключи и отброшенные куски (лишняя вложенность, запрещённые имена) */
  ignored: string[]
  /* Известные ключи с неверным типом или значением — не применяются */
  invalid: string[]
}

export type BackupError = 'tooBig' | 'notJson' | 'notBackup' | 'newerFormat' | 'empty'
export type ParseResult = { ok: true; backup: ParsedBackup } | { ok: false; error: BackupError }

const emptyData = (): BackupData => ({ settings: {}, profile: {}, effects: {}, os: {} })
const fieldsOf = (store: BackupStore) => BACKUP_FIELDS.filter((x) => x.store === store)
const hasOwn = (o: object, k: string) => Object.prototype.hasOwnProperty.call(o, k)

export function byteLength(text: string): number {
  return new TextEncoder().encode(text).length
}

const PLATFORMS = ['windows', 'mac', 'linux']
const ROOT_KEYS = new Set(['format', 'formatVersion', 'appVersion', 'createdAt', 'platform', 'sections'])

/** Разбирает файл копии. Ничего не исполняет: только JSON.parse и проверка каждого ключа по белому списку */
export function parseBackup(text: unknown): ParseResult {
  if (typeof text !== 'string') return { ok: false, error: 'notJson' }
  if (text.length > MAX_BACKUP_BYTES || byteLength(text) > MAX_BACKUP_BYTES) return { ok: false, error: 'tooBig' }
  let root: unknown
  try {
    root = JSON.parse(text)
  } catch {
    return { ok: false, error: 'notJson' }
  }
  if (!isPlainObject(root) || root.format !== BACKUP_FORMAT) return { ok: false, error: 'notBackup' }
  const version = root.formatVersion
  if (typeof version !== 'number' || !Number.isInteger(version) || version < 1) return { ok: false, error: 'notBackup' }
  if (version > BACKUP_FORMAT_VERSION) return { ok: false, error: 'newerFormat' }
  const sections = root.sections
  if (!isPlainObject(sections) || !isPlainObject(sections.app)) return { ok: false, error: 'notBackup' }

  const ignored: string[] = []
  const invalid: string[] = []
  for (const key of Object.keys(root)) if (!ROOT_KEYS.has(key)) ignored.push(cleanString(key, 48))
  for (const key of Object.keys(sections)) if (key !== 'app' && key !== 'plugins') ignored.push(`sections.${cleanString(key, 48)}`)
  /* Плагинов пока нет: всё, что лежит в plugins, только перечисляется */
  if (isPlainObject(sections.plugins)) for (const key of Object.keys(sections.plugins)) ignored.push(`plugins.${cleanString(key, 48)}`)

  const app = sections.app
  const data = emptyData()
  const groups = new Set<BackupGroup>()
  for (const key of Object.keys(app)) if (!BACKUP_STORES.includes(key as BackupStore)) ignored.push(cleanString(key, 48))
  for (const store of BACKUP_STORES) {
    const src = app[store]
    if (src === undefined) continue
    if (!isPlainObject(src)) {
      invalid.push(store)
      continue
    }
    const known = new Set(fieldsOf(store).map((x) => x.key))
    for (const key of Object.keys(src)) if (!known.has(key)) ignored.push(`${store}.${cleanString(key, 48)}`)
    for (const field of fieldsOf(store)) {
      if (!hasOwn(src, field.key)) continue
      const value = checkField(field, src[field.key], ignored)
      if (value === undefined) invalid.push(`${store}.${field.key}`)
      else {
        data[store][field.key] = value
        groups.add(field.group)
      }
    }
  }
  if (groups.size === 0) return { ok: false, error: 'empty' }

  const createdAt = typeof root.createdAt === 'string' && Number.isFinite(Date.parse(root.createdAt)) ? cleanString(root.createdAt, 40) : ''
  const meta: BackupMeta = {
    formatVersion: version,
    appVersion: typeof root.appVersion === 'string' ? cleanString(root.appVersion, 32) : '',
    createdAt,
    platform: typeof root.platform === 'string' && PLATFORMS.includes(root.platform) ? root.platform : '',
  }
  return { ok: true, backup: { meta, data, groups: BACKUP_GROUPS.filter((g) => groups.has(g)), ignored, invalid } }
}

/** Собирает файл копии из текущих значений; отсутствующий ключ записывается как null («по умолчанию») */
export function buildBackup(current: Partial<Record<BackupStore, Record<string, unknown>>>, meta: { appVersion: string; platform: string; now: Date }) {
  const ignored: string[] = []
  const app = emptyData()
  for (const field of BACKUP_FIELDS) {
    const src = current[field.store] ?? {}
    const raw = hasOwn(src, field.key) ? src[field.key] : undefined
    const value = raw === undefined ? null : checkField(field, raw, ignored)
    app[field.store][field.key] = value === undefined ? null : value
  }
  return {
    format: BACKUP_FORMAT,
    formatVersion: BACKUP_FORMAT_VERSION,
    appVersion: meta.appVersion,
    createdAt: meta.now.toISOString(),
    platform: meta.platform,
    /* plugins — зарезервировано под настройки плагинов (пока пусто) */
    sections: { app, plugins: {} },
  }
}

/* Имя файла по дате: playly-backup-2026-12-24.json */
export function backupFileName(now: Date): string {
  const p = (n: number) => String(n).padStart(2, '0')
  return `playly-backup-${now.getFullYear()}-${p(now.getMonth() + 1)}-${p(now.getDate())}.json`
}

/* ===== Картинки: в копию не входят, только имена. Если файла здесь нет — ссылка снимается ===== */

export type RefDir = 'background' | 'profile' | 'particles'
export interface FileRef {
  dir: RefDir
  file: string
}

const fileOf = (v: unknown): string | null => (isPlainObject(v) && typeof v.file === 'string' && v.file ? v.file : null)
const customList = (particles: unknown): Record<string, unknown>[] =>
  isPlainObject(particles) && Array.isArray(particles.custom) ? particles.custom.filter(isPlainObject) : []

/** Все имена картинок, на которые ссылается копия, — чтобы проверить, есть ли они на этом компьютере */
export function fileRefs(data: BackupData): FileRef[] {
  const out: FileRef[] = []
  const push = (dir: RefDir, file: string | null) => {
    if (file && !out.some((r) => r.dir === dir && r.file === file)) out.push({ dir, file })
  }
  push('background', fileOf(data.settings.appBackdrop))
  push('profile', fileOf(data.profile.card))
  push('profile', fileOf(data.profile.banner))
  for (const c of customList(data.settings.particles)) push('particles', fileOf(c.source))
  return out
}

export const refKey = (r: FileRef) => `${r.dir}/${r.file}`

/* Фон или оформление профиля без своей картинки становятся «без картинки» */
function detachLook(v: unknown, dir: RefDir, present: Set<string>): unknown {
  const file = fileOf(v)
  if (!file || present.has(refKey({ dir, file }))) return v
  const look: Record<string, unknown> = { ...(v as Record<string, unknown>), file: null }
  if (look.mode === 'image') look.mode = 'none'
  return look
}

function detachParticles(v: unknown, present: Set<string>): unknown {
  if (!isPlainObject(v) || !Array.isArray(v.custom)) return v
  const custom = v.custom.map((c) => {
    const file = fileOf(isPlainObject(c) ? c.source : null)
    if (!file || present.has(refKey({ dir: 'particles', file }))) return c
    /* Своя картинка частицы не найдена — остаётся простая точка */
    return { ...(c as Record<string, unknown>), source: { type: 'shape', shape: 'dot', color: '#ffffff' } }
  })
  return { ...v, custom }
}

export interface ApplyPlan {
  /* Ключи settings.json, которые записываются */
  settings: Record<string, unknown>
  /* Ключи settings.json, которые удаляются (вернутся к значению по умолчанию) */
  removeSettings: string[]
  /* Поля profile.json; null удаляет поле */
  profile: Record<string, unknown>
  /* Свои пресеты эффектов целиком (null — не трогать) */
  effectsPresets: unknown[] | null
  /* Автозапуск с системой (null — не трогать) */
  autostart: boolean | null
}

/**
 * Что именно записать для выбранных групп. Правила частиц (по трекам) и прочие данные
 * этой библиотеки сохраняются: particlesRules — текущие правила.
 */
export function planApply(data: BackupData, groups: readonly BackupGroup[], ctx: { particlesRules: unknown[]; present: Set<string> }): ApplyPlan {
  const plan: ApplyPlan = { settings: {}, removeSettings: [], profile: {}, effectsPresets: null, autostart: null }
  const on = new Set(groups)
  for (const field of BACKUP_FIELDS) {
    if (!on.has(field.group)) continue
    const src = data[field.store]
    if (!hasOwn(src, field.key)) continue
    let value = src[field.key]
    if (field.store === 'settings') {
      if (field.key === 'appBackdrop') value = detachLook(value, 'background', ctx.present)
      if (field.key === 'particles') {
        value = value === null ? (ctx.particlesRules.length ? { rules: ctx.particlesRules } : null) : { ...(detachParticles(value, ctx.present) as object), rules: ctx.particlesRules }
      }
      if (value === null) plan.removeSettings.push(field.key)
      else plan.settings[field.key] = value
    } else if (field.store === 'profile') {
      plan.profile[field.key] = field.key === 'card' || field.key === 'banner' ? detachLook(value, 'profile', ctx.present) : value
    } else if (field.store === 'effects') {
      /* null — пресеты при экспорте не прочитались: не стираем текущие */
      plan.effectsPresets = Array.isArray(value) ? value : null
    } else if (field.store === 'os') {
      plan.autostart = typeof value === 'boolean' ? value : null
    }
  }
  return plan
}
