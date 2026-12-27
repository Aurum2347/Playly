/*
 * Хранилище эффектов: свои пресеты, эффекты каждого трека и сведения об «отдельных версиях».
 * Файл effects.json в папке данных Playly (атомарная запись с .bak, src-tauri/src/effects.rs).
 * Отдельный файл, а не tracks.json: так эффекты не мешают сохранению библиотеки и наоборот.
 */
import { useSyncExternalStore } from 'react'
import { invoke } from '@tauri-apps/api/core'
import {
  type EffectsSettings, type UserPreset, MAX_USER_PRESETS, clampEffects, cleanPresetName, isActive, parseUserPresets,
} from './model'

export interface VersionInfo {
  /* id исходного трека */
  of: number
  /* Подпись эффектов: «Slowed + Reverb» */
  label: string
  settings: EffectsSettings
  createdAt: number
}

interface Data {
  presets: UserPreset[]
  tracks: Record<string, EffectsSettings>
  versions: Record<string, VersionInfo>
}

let data: Data = { presets: [], tracks: {}, versions: {} }
/* Предпросмотр из раздела «Эффекты»: звучит вместо сохранённых, пока раздел открыт */
const preview = new Map<number, EffectsSettings | null>()
let loaded: Promise<void> | null = null
let readFailed = false
let rev = 0
let saveTimer: ReturnType<typeof setTimeout> | undefined
let writing: Promise<void> = Promise.resolve()
const listeners = new Set<() => void>()
const trackListeners = new Set<(trackId: number | null) => void>()

function emit(trackId: number | null) {
  rev++
  listeners.forEach((fn) => fn())
  trackListeners.forEach((fn) => fn(trackId))
}

function parse(raw: unknown): Data {
  const r = raw && typeof raw === 'object' ? (raw as Record<string, unknown>) : {}
  const tracks: Record<string, EffectsSettings> = {}
  if (r.tracks && typeof r.tracks === 'object') {
    for (const [id, fx] of Object.entries(r.tracks as Record<string, unknown>)) {
      if (!/^\d+$/.test(id)) continue
      const clean = clampEffects(fx)
      if (isActive(clean)) tracks[id] = clean
    }
  }
  const versions: Record<string, VersionInfo> = {}
  if (r.versions && typeof r.versions === 'object') {
    for (const [id, v] of Object.entries(r.versions as Record<string, unknown>)) {
      const x = v as Record<string, unknown> | null
      if (!/^\d+$/.test(id) || !x || !Number.isSafeInteger(x.of)) continue
      versions[id] = {
        of: x.of as number,
        label: typeof x.label === 'string' ? x.label.slice(0, 80) : '',
        settings: clampEffects(x.settings),
        createdAt: Number.isFinite(x.createdAt) ? (x.createdAt as number) : 0,
      }
    }
  }
  return { presets: parseUserPresets(r.presets), tracks, versions }
}

/** Загрузить один раз; повторные вызовы ждут ту же загрузку */
export function loadEffectsStore(): Promise<void> {
  if (!loaded) {
    loaded = (async () => {
      try {
        const text = await invoke<string | null>('effects_read_store')
        if (text) data = parse(JSON.parse(text))
      } catch (e) {
        /* Файл есть, но не прочитался: не перезаписываем его пустым */
        readFailed = true
        console.error('Эффекты не прочитались:', e)
      }
      emit(null)
    })()
  }
  return loaded
}

function scheduleSave() {
  if (readFailed) return
  clearTimeout(saveTimer)
  saveTimer = setTimeout(() => {
    const snapshot = JSON.stringify({ version: 1, ...data })
    writing = writing
      .catch(() => {})
      .then(() => invoke<void>('effects_write_store', { contents: snapshot }))
      .catch((e) => console.error('Эффекты не сохранились:', e))
  }, 400)
}

/* ===== Эффекты треков ===== */

export function storedEffects(trackId: number): EffectsSettings | null {
  return data.tracks[String(trackId)] ?? null
}

/** Что звучит у трека сейчас: предпросмотр важнее сохранённого */
export function effectiveEffects(trackId: number): EffectsSettings | null {
  return preview.has(trackId) ? preview.get(trackId) ?? null : storedEffects(trackId)
}

export function setTrackEffects(trackId: number, fx: EffectsSettings | null) {
  const key = String(trackId)
  const clean = fx ? clampEffects(fx) : null
  if (clean && isActive(clean)) data = { ...data, tracks: { ...data.tracks, [key]: clean } }
  else {
    const { [key]: _gone, ...rest } = data.tracks
    void _gone
    data = { ...data, tracks: rest }
  }
  scheduleSave()
  emit(trackId)
}

/** Предпросмотр (undefined — снять) */
export function setPreviewEffects(trackId: number, fx: EffectsSettings | null | undefined) {
  if (fx === undefined) {
    if (!preview.delete(trackId)) return
  } else preview.set(trackId, fx ? clampEffects(fx) : null)
  emit(trackId)
}

/** Удалённые треки: их эффекты и сведения о версиях больше не нужны */
export function forgetTracks(ids: number[]) {
  let changed = false
  const tracks = { ...data.tracks }
  const versions = { ...data.versions }
  for (const id of ids) {
    const k = String(id)
    if (k in tracks) { delete tracks[k]; changed = true }
    if (k in versions) { delete versions[k]; changed = true }
  }
  if (!changed) return
  data = { ...data, tracks, versions }
  scheduleSave()
  emit(null)
}

/* ===== Свои пресеты ===== */

export function userPresets(): UserPreset[] {
  return data.presets
}

function newId(): string {
  return `p${Date.now().toString(36)}${Math.floor(Math.random() * 1e6).toString(36)}`
}

/** Сохранить настройки как пресет; то же имя — пресет обновляется. null — пустое имя или лимит */
export function saveUserPreset(name: string, fx: EffectsSettings): UserPreset | null {
  const clean = cleanPresetName(name)
  if (!clean) return null
  const same = data.presets.find((p) => p.name.toLowerCase() === clean.toLowerCase())
  const preset: UserPreset = { id: same?.id ?? newId(), name: clean, settings: clampEffects(fx) }
  if (!same && data.presets.length >= MAX_USER_PRESETS) return null
  data = { ...data, presets: same ? data.presets.map((p) => (p.id === same.id ? preset : p)) : [...data.presets, preset] }
  scheduleSave()
  emit(null)
  return preset
}

export function renameUserPreset(id: string, name: string): boolean {
  const clean = cleanPresetName(name)
  if (!clean || data.presets.some((p) => p.id !== id && p.name.toLowerCase() === clean.toLowerCase())) return false
  data = { ...data, presets: data.presets.map((p) => (p.id === id ? { ...p, name: clean } : p)) }
  scheduleSave()
  emit(null)
  return true
}

export function deleteUserPreset(id: string) {
  data = { ...data, presets: data.presets.filter((p) => p.id !== id) }
  scheduleSave()
  emit(null)
}

/* ===== Отдельные версии ===== */

export function versionInfo(trackId: number): VersionInfo | null {
  return data.versions[String(trackId)] ?? null
}

export function setVersionInfo(trackId: number, info: VersionInfo) {
  data = { ...data, versions: { ...data.versions, [String(trackId)]: info } }
  scheduleSave()
  emit(trackId)
}

/* ===== Подписка ===== */

/** Для движка: какой трек поменялся (null — могли поменяться все) */
export function onTrackEffects(fn: (trackId: number | null) => void): () => void {
  trackListeners.add(fn)
  return () => trackListeners.delete(fn)
}

function subscribe(fn: () => void) {
  listeners.add(fn)
  return () => listeners.delete(fn)
}

/** Номер ревизии хранилища: компонент перерисуется при любом изменении */
export function useEffectsRevision(): number {
  return useSyncExternalStore(subscribe, () => rev)
}
