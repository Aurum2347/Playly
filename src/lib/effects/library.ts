/*
 * Связь раздела «Эффекты» с библиотекой. App регистрирует доступ (registerEffectsLibrary),
 * а раздел через него узнаёт сведения о треке и добавляет «отдельную версию».
 *
 * Отдельная версия — новый WAV-файл со «вшитыми» эффектами и новый трек библиотеки:
 * исходный файл и его запись в библиотеке не меняются, удаление версии их не трогает.
 * Файл кладётся в папку библиотеки (если она выбрана), иначе рядом с исходником,
 * а если туда нельзя писать — в папку данных Playly (versions).
 */
import { appDataDir, dirname, join } from '@tauri-apps/api/path'
import { invoke } from '@tauri-apps/api/core'
import { ensureCoversDir } from '../trackLoader'
import { type EffectsSettings, safeFileName } from './model'
import { type RenderResult, type RenderStage, renderToWav } from './render'
import { setVersionInfo } from './store'

export interface LibraryTrackInfo {
  id: number
  title: string
  artist: string
  album: string
  filePath: string
  coverFile?: string | null
}

export interface EffectsLibrary {
  getTrack: (id: number) => LibraryTrackInfo | null
  /* id трека с этим файлом (сравнение без учёта регистра и вида слэшей) */
  findByPath: (path: string) => number | null
  libraryFolder: () => string | null
  addTracksFromPaths: (paths: string[]) => Promise<number[]>
}

let api: EffectsLibrary | null = null

export function registerEffectsLibrary(next: EffectsLibrary | null) {
  api = next
}

export function effectsLibrary(): EffectsLibrary | null {
  return api
}

/** Обложка библиотеки трека как путь к файлу (для тегов результата) */
async function coverPath(track: LibraryTrackInfo | null): Promise<string | undefined> {
  if (!track?.coverFile) return undefined
  try {
    return await join(await ensureCoversDir(), track.coverFile)
  } catch {
    return undefined
  }
}

export interface SaveCommon {
  trackId: number
  path: string
  title: string
  fx: EffectsSettings
  /* Подпись эффектов: «Slowed + Reverb» */
  label: string
  signal?: AbortSignal
  onProgress?: (fraction: number, stage: RenderStage) => void
}

/** «Сохранить как…»: в выбранный пользователем файл */
export async function saveEffectsAs(opts: SaveCommon & { target: string }): Promise<RenderResult> {
  const track = api?.getTrack(opts.trackId) ?? null
  return renderToWav({
    path: opts.path,
    fx: opts.fx,
    target: opts.target,
    signal: opts.signal,
    onProgress: opts.onProgress,
    meta: {
      title: `${track?.title ?? opts.title} (${opts.label})`,
      artist: track?.artist ?? '',
      album: track?.album ?? '',
      source: opts.path,
      cover: await coverPath(track),
    },
  })
}

/* Наблюдатель за папкой библиотеки мог начать импорт раньше нас — тогда ждём его */
async function waitForTrack(path: string): Promise<number | null> {
  for (let i = 0; i < 40; i++) {
    const id = api?.findByPath(path) ?? null
    if (id !== null) return id
    await new Promise((r) => setTimeout(r, 250))
  }
  return null
}

/** «Сохранить как отдельный трек»: новый файл + новый трек библиотеки. Возвращает id версии */
export async function saveEffectsVersion(opts: SaveCommon): Promise<{ trackId: number | null; path: string }> {
  if (!api) throw new Error('library unavailable')
  const track = api.getTrack(opts.trackId)
  const name = safeFileName(`${track?.title ?? opts.title} (${opts.label})`)
  const dirs: string[] = []
  const folder = api.libraryFolder()
  if (folder) dirs.push(folder)
  try { dirs.push(await dirname(opts.path)) } catch { /* путь без папки */ }
  dirs.push(await join(await appDataDir(), 'playly', 'versions'))
  let lastError: unknown = null
  for (const dir of dirs) {
    let target: string
    try {
      target = await invoke<string>('effects_free_path', { dir, name })
    } catch (e) {
      lastError = e
      continue
    }
    try {
      const done = await saveEffectsAs({ ...opts, target })
      const ids = await api.addTracksFromPaths([done.path])
      const id = ids[0] ?? (await waitForTrack(done.path))
      if (id !== null && id !== undefined) {
        setVersionInfo(id, { of: opts.trackId, label: opts.label, settings: opts.fx, createdAt: Date.now() })
      }
      return { trackId: id ?? null, path: done.path }
    } catch (e) {
      if (opts.signal?.aborted) throw e
      lastError = e
      /* Нет прав на папку — пробуем следующую; другие ошибки сразу наружу */
      if (!/denied|access|доступ|readonly|read-only|os error 5\b/i.test(String(e))) throw e
    }
  }
  throw lastError ?? new Error('no folder')
}
