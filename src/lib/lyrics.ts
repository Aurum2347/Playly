import { invoke } from '@tauri-apps/api/core'

export interface LyricLine {
  time: number
  text: string
  /** Строка без метки в частично размеченном файле: показывается на своём месте,
   *  но не подсвечивается и не перематывает (time — время строки перед ней) */
  unsynced?: true
}

export type Lyrics =
  | { synced: true; lines: LyricLine[] }
  | { synced: false; lines: string[] }

const TIME_TAG = /\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?\]/g
/* Пословные метки расширенного LRC: <00:12.34> */
const WORD_TAG = /<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>/g
const META_TAG = /^\[[a-z]+:.*\]$/i

/**
 * Разбирает LRC ([мм:сс.xx]строка, несколько меток на строку, [offset:±мс]).
 * Текст без меток времени возвращается как обычный (несинхронизированный).
 * Частично размеченный файл (хотя бы одна метка) — синхронный: строки без метки идут
 * следом за размеченной строкой перед ними и помечены unsynced.
 */
export function parseLyrics(raw: string): Lyrics | null {
  const src = raw.replace(/^\uFEFF/, '').trim()
  if (!src) return null

  let offset = 0
  /* seq — порядок в файле: строка без метки встаёт сразу за своей предшественницей */
  const synced: (LyricLine & { seq: number })[] = []
  const loose: { text: string; seq: number; anchor: number | null }[] = []
  const plain: string[] = []
  let anchor: number | null = null

  src.split(/\r?\n/).forEach((rawLine, seq) => {
    const line = rawLine.trim()
    const off = line.match(/^\[offset:\s*([+-]?\d+)\s*\]$/i)
    if (off) {
      offset = Number(off[1]) / 1000
      return
    }

    const times: number[] = []
    TIME_TAG.lastIndex = 0
    let m: RegExpExecArray | null
    let rest = line
    while ((m = TIME_TAG.exec(line)) !== null) {
      const frac = m[3] ? Number(m[3]) / Math.pow(10, m[3].length) : 0
      times.push(Number(m[1]) * 60 + Number(m[2]) + frac)
      rest = rest.replace(m[0], '')
    }
    const text = rest.replace(WORD_TAG, '').trim()

    if (times.length > 0) {
      for (const time of times) synced.push({ time, text, seq })
      anchor = times[0]
    } else if (!META_TAG.test(line)) {
      plain.push(text)
      if (text) loose.push({ text, seq, anchor })
    }
  })

  if (synced.length >= 1) {
    const all = [
      ...synced.map((l) => ({ time: Math.max(0, l.time - offset), text: l.text, seq: l.seq, unsynced: false })),
      ...loose.map((l) => ({ time: l.anchor === null ? 0 : Math.max(0, l.anchor - offset), text: l.text, seq: l.seq, unsynced: true })),
    ]
    all.sort((a, b) => a.time - b.time || a.seq - b.seq)
    const lines = all.map((l): LyricLine => (l.unsynced ? { time: l.time, text: l.text, unsynced: true } : { time: l.time, text: l.text }))
    return { synced: true, lines }
  }

  /* Убираем пустые строки по краям, внутри оставляем — это разбивка на куплеты */
  while (plain.length && !plain[0]) plain.shift()
  while (plain.length && !plain[plain.length - 1]) plain.pop()
  return plain.length ? { synced: false, lines: plain } : null
}

const cache = new Map<string, Promise<Lyrics | null>>()

const LYRICS_EVENT = 'playly-lyrics-updated'

/** Текст трека изменился: сбрасываем кэш и сообщаем открытым экранам */
export function lyricsUpdated(path: string) {
  cache.delete(path)
  window.dispatchEvent(new CustomEvent<string>(LYRICS_EVENT, { detail: path }))
}

export function onLyricsUpdated(listener: (path: string) => void) {
  const handler = (event: Event) => listener((event as CustomEvent<string>).detail)
  window.addEventListener(LYRICS_EVENT, handler)
  return () => window.removeEventListener(LYRICS_EVENT, handler)
}

/* .lrc, найденные после перемещения не рядом с треком: путь трека → путь текста */
const lrcPaths = new Map<string, string>()

/** Обновить список отдельно лежащих .lrc (зовёт главное окно при каждом изменении библиотеки) */
export function registerLrcPaths(tracks: ReadonlyArray<{ filePath: string; lrcPath?: string | null }>) {
  const next = new Map<string, string>()
  for (const t of tracks) if (t.lrcPath) next.set(t.filePath, t.lrcPath)
  for (const [path, lrc] of next) if (lrcPaths.get(path) !== lrc) cache.delete(path)
  for (const path of lrcPaths.keys()) if (!next.has(path)) cache.delete(path)
  lrcPaths.clear()
  next.forEach((v, k) => lrcPaths.set(k, v))
}

export const lrcPathFor = (filePath: string) => lrcPaths.get(filePath) ?? null

export function loadLyrics(filePath: string): Promise<Lyrics | null> {
  const hit = cache.get(filePath)
  if (hit) return hit
  const job = invoke<string | null>('get_track_lyrics', { path: filePath, lrcPath: lrcPathFor(filePath) })
    .then((raw) => (raw ? parseLyrics(raw) : null))
    .catch((e) => {
      console.warn('Не удалось прочитать текст песни:', e)
      return null
    })
  cache.set(filePath, job)
  if (cache.size > 64) cache.delete(cache.keys().next().value as string)
  return job
}

/** Индекс строки, которая звучит в момент time (-1 — до первой строки); строки без метки не в счёт */
export function activeLineIndex(lines: ReadonlyArray<{ time: number; unsynced?: true }>, time: number): number {
  let lo = 0
  let hi = lines.length - 1
  let ans = -1
  while (lo <= hi) {
    const mid = (lo + hi) >> 1
    if (lines[mid].time <= time) {
      ans = mid
      lo = mid + 1
    } else {
      hi = mid - 1
    }
  }
  while (ans >= 0 && lines[ans].unsynced) ans--
  return ans
}
