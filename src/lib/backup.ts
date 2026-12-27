/*
 * ===== Резервная копия настроек: файлы и применение =====
 * Формат и проверка — в backupFormat.ts (чистый модуль). Здесь — чтение текущих настроек,
 * диалоги сохранения/открытия, автокопии перед импортом и запись в хранилища.
 * После применения интерфейс перезагружается: при запуске всё перечитывается из файлов.
 */
import { invoke } from '@tauri-apps/api/core'
import { appDataDir, join } from '@tauri-apps/api/path'
import { open, save } from '@tauri-apps/plugin-dialog'
import { exists, mkdir, readDir, remove, writeTextFile } from '@tauri-apps/plugin-fs'
import { enable as enableAutostart, disable as disableAutostart, isEnabled as isAutostartEnabled } from '@tauri-apps/plugin-autostart'
import { applyTheme, readSettingsRaw, removeSettingsKeys, writeSettingsRaw, type ThemeMode } from '../components/views/settings/helpers'
import { isBuiltInLang } from '../i18n/registry'
import { normalizeBackdrop, normalizeParticles } from './appearance'
import { normalizeAppIcon, storedAppIcon } from './appIcon'
import { normalizeChannelMode } from './audioEngine'
import { normalizeDiscordParts } from './discord'
import { parseUserPresets } from './effects/model'
import { normalizeCustomPresets } from './equalizer'
import { normalizeGreeting } from './greetingGradient'
import { normalizeMiniPreferences } from './miniPreferences'
import { isLinux, isMac, isWindows } from './platform'
import { normalizeLook, patchProfileFile, readProfileFile } from './profile'
import { clampUiScale } from './uiScale'
import { APP_VERSION } from './version'
import {
  type BackupError,
  type BackupGroup,
  type ParsedBackup,
  type ParseResult,
  backupFileName,
  buildBackup,
  fileRefs,
  parseBackup,
  planApply,
  refKey,
} from './backupFormat'

export const platformName = isWindows ? 'windows' : isMac ? 'mac' : isLinux ? 'linux' : ''

/* Автокопий перед импортом хранится не больше пяти: старые удаляются */
export const AUTO_BACKUPS_KEEP = 5
const AUTO_RE = /^before-import-\d{4}-\d{2}-\d{2}-\d{6}\.json$/

const playlyPath = async (...parts: string[]) => join(await appDataDir(), 'playly', ...parts)

/* Своих пресетов эффектов нет в settings.json: они в effects.json вместе с эффектами треков */
async function readEffectsStore(): Promise<Record<string, unknown> | null> {
  const text = await invoke<string | null>('effects_read_store')
  if (!text) return null
  const parsed: unknown = JSON.parse(text)
  return parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? (parsed as Record<string, unknown>) : null
}

/** Текущие настройки в виде разделов копии */
export async function collectCurrent() {
  const settings = { ...(await readSettingsRaw()) }
  /* Старый объект «режима стримера» (2.0.7) сводится к флагу, свой язык из файла в копию не идёт */
  if (settings.streamerMode && typeof settings.streamerMode === 'object') {
    settings.streamerMode = (settings.streamerMode as { window?: unknown }).window === true
  }
  if (!isBuiltInLang(settings.language)) delete settings.language
  const profile = (await readProfileFile()) as Record<string, unknown>
  const effects: Record<string, unknown> = {}
  try {
    const store = await readEffectsStore()
    effects.presets = parseUserPresets(store?.presets)
  } catch {
    /* effects.json не читается — пресеты в копию не попадут */
  }
  const os: Record<string, unknown> = {}
  try {
    os.autostart = await isAutostartEnabled()
  } catch {
    /* автозапуск недоступен на этой системе */
  }
  return { settings, profile, effects, os }
}

export async function makeBackupText(now = new Date()): Promise<string> {
  const backup = buildBackup(await collectCurrent(), { appVersion: APP_VERSION, platform: platformName, now })
  return JSON.stringify(backup, null, 2)
}

/** Экспорт: диалог «Сохранить как» и запись файла. null — пользователь передумал */
export async function exportBackup(): Promise<string | null> {
  const path = await save({
    defaultPath: backupFileName(new Date()),
    filters: [{ name: 'Playly backup', extensions: ['json'] }],
  })
  if (!path) return null
  await writeTextFile(path, await makeBackupText())
  return path
}

/* Ошибки чтения файла в Rust совпадают с ошибками разбора */
const readError = (e: unknown): BackupError => (String(e).includes('tooBig') ? 'tooBig' : 'notJson')

export async function readBackupFile(path: string): Promise<ParseResult> {
  try {
    return parseBackup(await invoke<string>('backup_read_file', { path }))
  } catch (e) {
    return { ok: false, error: readError(e) }
  }
}

/** Импорт, шаг 1: выбрать файл и проверить. null — диалог закрыт */
export async function pickBackup(): Promise<{ path: string; result: ParseResult } | null> {
  const path = await open({ multiple: false, directory: false, filters: [{ name: 'Playly backup', extensions: ['json'] }] })
  if (typeof path !== 'string') return null
  return { path, result: await readBackupFile(path) }
}

/* ===== Автокопии: appData/playly/backups/before-import-ГГГГ-ММ-ДД-ЧЧММСС.json ===== */

export interface AutoBackup {
  name: string
  /* Время из имени файла */
  date: Date
}

async function backupsDir(): Promise<string> {
  const dir = await playlyPath('backups')
  await mkdir(dir, { recursive: true }).catch(() => {})
  return dir
}

function dateOfName(name: string): Date {
  const m = /(\d{4})-(\d{2})-(\d{2})-(\d{2})(\d{2})(\d{2})/.exec(name)
  return m ? new Date(+m[1], +m[2] - 1, +m[3], +m[4], +m[5], +m[6]) : new Date(0)
}

/** Автокопии, новые сверху */
export async function listAutoBackups(): Promise<AutoBackup[]> {
  try {
    const entries = await readDir(await backupsDir())
    return entries
      .filter((e) => e.isFile && AUTO_RE.test(e.name))
      .map((e) => ({ name: e.name, date: dateOfName(e.name) }))
      .sort((a, b) => b.name.localeCompare(a.name))
  } catch {
    return []
  }
}

export async function readAutoBackup(name: string): Promise<ParseResult> {
  if (!AUTO_RE.test(name)) return { ok: false, error: 'notBackup' }
  return readBackupFile(await join(await backupsDir(), name))
}

/** Копия текущих настроек перед импортом; лишние старые автокопии удаляются */
export async function saveSafetyCopy(now = new Date()): Promise<string> {
  const p = (n: number) => String(n).padStart(2, '0')
  const stamp = `${now.getFullYear()}-${p(now.getMonth() + 1)}-${p(now.getDate())}-${p(now.getHours())}${p(now.getMinutes())}${p(now.getSeconds())}`
  const name = `before-import-${stamp}.json`
  const dir = await backupsDir()
  await writeTextFile(await join(dir, name), await makeBackupText(now))
  const all = await listAutoBackups()
  for (const old of all.slice(AUTO_BACKUPS_KEEP)) await remove(await join(dir, old.name)).catch(() => {})
  return name
}

/* ===== Применение ===== */

const REF_DIRS = { background: 'background', profile: 'profile', particles: 'particles' } as const

/** Какие картинки из копии есть на этом компьютере */
async function presentRefs(backup: ParsedBackup): Promise<Set<string>> {
  const present = new Set<string>()
  for (const ref of fileRefs(backup.data)) {
    const ok = await exists(await playlyPath(REF_DIRS[ref.dir], ref.file)).catch(() => false)
    if (ok) present.add(refKey(ref))
  }
  return present
}

/* Каждое значение ещё раз проходит через нормализатор своего раздела — как при обычном чтении настроек */
function normalizeSetting(key: string, v: unknown): unknown {
  switch (key) {
    case 'appIcon':
      return storedAppIcon(normalizeAppIcon(v))
    case 'appBackdrop': {
      const b: Record<string, unknown> = { ...normalizeBackdrop(v) }
      delete b.url
      return b
    }
    case 'particles':
      return normalizeParticles(v)
    case 'uiScale':
      return clampUiScale(v)
    case 'eqCustomPresets':
      return normalizeCustomPresets(v)
    case 'discordParts':
      return normalizeDiscordParts(v)
    case 'miniPreferences':
      return normalizeMiniPreferences(v)
    case 'channelMode':
      return normalizeChannelMode(v)
    case 'language':
      return isBuiltInLang(v) ? v : undefined
    default:
      return v
  }
}

function normalizeProfile(key: string, v: unknown): unknown {
  if (v === null) return null
  if (key === 'card' || key === 'banner') {
    const look: Record<string, unknown> = { ...normalizeLook(v, key) }
    delete look.url
    return look
  }
  if (key === 'greeting') return normalizeGreeting(v)
  return v
}

/**
 * Применяет выбранные группы: сначала автокопия текущих настроек, потом запись.
 * Перезагрузку интерфейса делает вызывающий код. Возвращает группы, которые не удалось применить.
 */
export async function applyBackup(backup: ParsedBackup, groups: readonly BackupGroup[]): Promise<BackupGroup[]> {
  const failed: BackupGroup[] = []
  await saveSafetyCopy()
  const current = await readSettingsRaw()
  const rules = normalizeParticles(current.particles).rules
  const plan = planApply(backup.data, groups, { particlesRules: rules, present: await presentRefs(backup) })

  const patch: Record<string, unknown> = {}
  const removeKeys = [...plan.removeSettings]
  for (const [key, raw] of Object.entries(plan.settings)) {
    const v = normalizeSetting(key, raw)
    if (v === null) removeKeys.push(key)
    else if (v !== undefined) patch[key] = v
  }
  if (Object.keys(patch).length) await writeSettingsRaw(patch)
  if (removeKeys.length) await removeSettingsKeys(removeKeys)
  /* Тема кэшируется в localStorage для первого кадра — иначе после перезагрузки мелькнёт старая */
  if ('theme' in patch || removeKeys.includes('theme')) applyTheme((patch.theme as ThemeMode | undefined) ?? 'dark')

  const profile: Record<string, unknown> = {}
  for (const [key, raw] of Object.entries(plan.profile)) profile[key] = normalizeProfile(key, raw)
  if (Object.keys(profile).length) await patchProfileFile(profile)

  if (plan.effectsPresets) {
    /* Эффекты треков не трогаются: заменяется только список своих пресетов */
    try {
      const store = await readEffectsStore()
      const next = { version: 1, tracks: {}, versions: {}, ...(store ?? {}), presets: parseUserPresets(plan.effectsPresets) }
      await invoke('effects_write_store', { contents: JSON.stringify(next) })
    } catch {
      /* effects.json повреждён — не перезаписываем его, чтобы не потерять эффекты треков */
      failed.push('effects')
    }
  }

  if (plan.autostart !== null) {
    try {
      const on = await isAutostartEnabled()
      if (plan.autostart && !on) await enableAutostart()
      if (!plan.autostart && on) await disableAutostart()
    } catch {
      /* автозапуск недоступен — остальное уже применено */
      failed.push('system')
    }
  }
  return failed
}
