/* ===== Наборы треков .playly (формат общий с Android) ===== */
import { invoke } from '@tauri-apps/api/core'
import { sep } from '@tauri-apps/api/path'
import type { Track } from '../App'

export const PACK_EXT = 'playly'
export const PACK_EXPORT_EVENT = 'playly-pack-export'
export const PACK_OPEN_EVENT = 'playly-pack-open'
export const PACK_UNDO_EVENT = 'playly-pack-undo'
const LAST_IMPORT_KEY = 'playly.lastPackImport'

export interface PackTrack {
  path: string
  title: string
  artist?: string
  album?: string
  durationMs: number
  size: number
  sha256?: string
  fileName?: string
  lyrics?: string
  cover?: string
}

export interface PackManifest {
  format: string
  version: number
  createdAt: number
  app?: string
  title?: string
  playlist?: string
  tracks: PackTrack[]
}

export interface LastImport {
  files: string[]
  trackIds: number[]
  playlistId: number | null
}

export function isPackFile(path: string): boolean {
  return path.toLowerCase().endsWith('.' + PACK_EXT)
}

/** Попросить App сохранить эти треки в .playly (name — плейлист/название набора). */
export function requestPackExport(trackIds: number[], name?: string) {
  if (trackIds.length === 0) return
  window.dispatchEvent(new CustomEvent(PACK_EXPORT_EVENT, { detail: { trackIds, name } }))
}

export function requestPackOpen(path: string) {
  window.dispatchEvent(new CustomEvent(PACK_OPEN_EVENT, { detail: { path } }))
}

export function durationToMs(text: string): number {
  const parts = (text || '').split(':').map((p) => Number(p))
  if (parts.length === 0 || parts.some((n) => !Number.isFinite(n))) return 0
  return parts.reduce((acc, n) => acc * 60 + n, 0) * 1000
}

export function safeFileName(text: string): string {
  // eslint-disable-next-line no-control-regex
  const clean = text.replace(/\s+/g, ' ').replace(/[\\/:*?"<>|\u0000-\u001F\u007F]/g, '_').trim().replace(/^[. ]+|[. ]+$/g, '')
  return clean.slice(0, 96) || 'Playly'
}

function norm(s?: string | null): string {
  return (s || '').toLowerCase().replace(/\s+/g, ' ').trim()
}

function fileOf(path: string): string {
  return (path.split(/[\\/]/).pop() || '').toLowerCase()
}

/** Делит треки набора на новые и уже имеющиеся (имя файла или название+артист с длительностью ±2 с). */
export function splitPack(tracks: PackTrack[], library: Track[]): { fresh: PackTrack[]; present: PackTrack[] } {
  const files = new Set(library.map((t) => fileOf(t.filePath)))
  const names = new Map<string, number[]>()
  for (const t of library) {
    const key = norm(t.title) + '\u0001' + norm(t.artist)
    const list = names.get(key) ?? []
    list.push(durationToMs(t.duration))
    names.set(key, list)
  }
  const seen = new Set<string>()
  const fresh: PackTrack[] = []
  const present: PackTrack[] = []
  for (const t of tracks) {
    const key = norm(t.title) + '\u0001' + norm(t.artist)
    const dup = (t.sha256 && seen.has(t.sha256)) ||
      (t.fileName && files.has(t.fileName.toLowerCase())) ||
      (t.durationMs > 0 && (names.get(key) ?? []).some((d) => d > 0 && Math.abs(d - t.durationMs) <= 2000))
    if (dup) present.push(t)
    else fresh.push(t)
    if (t.sha256) seen.add(t.sha256)
  }
  return { fresh, present }
}

export function exportItems(tracks: Track[], coversDir: string) {
  return tracks.map((t) => ({
    path: t.filePath,
    title: t.title,
    artist: t.artist || null,
    album: t.album || null,
    durationMs: durationToMs(t.duration),
    lyrics: t.lrcPath || t.filePath.replace(/\.[^.\\/]+$/, '') + '.lrc',
    /* Разделитель системы: «\» на Windows, «/» на Linux */
    cover: t.coverFile ? coversDir + sep() + t.coverFile : null,
  }))
}

export function loadLastImport(): LastImport | null {
  try {
    const raw = localStorage.getItem(LAST_IMPORT_KEY)
    return raw ? (JSON.parse(raw) as LastImport) : null
  } catch {
    return null
  }
}

export function saveLastImport(v: LastImport | null) {
  if (v) localStorage.setItem(LAST_IMPORT_KEY, JSON.stringify(v))
  else localStorage.removeItem(LAST_IMPORT_KEY)
  window.dispatchEvent(new Event('playly-pack-last'))
}

export const packApi = {
  peek: (path: string) => invoke<PackManifest>('pack_peek', { path }),
  exportPack: (dest: string, items: ReturnType<typeof exportItems>, title: string | null, playlist: string | null) =>
    invoke<number>('pack_export', { dest, items, title, playlist }),
  importPack: (path: string, dir: string, paths: string[]) => invoke<string[]>('pack_import', { path, dir, paths }),
  removeFiles: (paths: string[]) => invoke<number>('pack_remove_files', { paths }),
}
