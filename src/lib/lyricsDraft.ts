/*
 * Черновик текста песни для редактора меток (как LyricsDraft на Android).
 * Исходник — сырой текст редактора: строка с меткой «[01:02.34]слова» размечена, без метки — ещё нет.
 * Служебные строки ([ar:…], [offset:…]) не теряются: они идут в начало файла как были.
 * Время в черновике — значение самой метки в миллисекундах; звучит строка в момент «метка − offset».
 * Всё чистое (без React и Tauri), поэтому проверяется в scripts/test.mjs.
 */

export interface DraftLine {
  /** Метка строки, мс; null — строка ещё не размечена */
  time: number | null
  text: string
  /** Дополнительные метки той же строки (припев: «[00:10.00][01:20.00]слова») */
  extra?: string
  /** Первая метка как она записана в файле: нетронутая строка сохраняется байт в байт */
  tag?: string
}

export interface Draft {
  /** Служебные строки LRC в исходном порядке */
  head: string[]
  lines: DraftLine[]
}

const LEADING_TAGS = /^((?:\[\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?\])+)/
const TIME_TAG = /\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?\]/
const META_TAG = /^\[[a-z]+:.*\]$/i
const OFFSET_TAG = /^\[offset:\s*([+-]?\d+)\s*\]$/i
const WORD_TAG = /<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>/g

function tagMs(m: RegExpMatchArray): number {
  const frac = m[3] ?? ''
  const fracMs = frac.length === 0 ? 0 : frac.length === 1 ? Number(frac) * 100 : frac.length === 2 ? Number(frac) * 10 : Number(frac.slice(0, 3))
  return (Number(m[1]) * 60 + Number(m[2])) * 1000 + fracMs
}

/** Сырой текст редактора → строки черновика; пустые строки по краям отбрасываются, внутри остаются */
export function parseDraft(raw: string): Draft {
  const head: string[] = []
  const all: string[] = []
  for (const rawLine of raw.replace(/^\uFEFF/, '').split(/\r?\n/)) {
    const line = rawLine.trim()
    if (META_TAG.test(line) && !LEADING_TAGS.test(line)) head.push(line)
    else all.push(line)
  }
  let first = 0
  let last = all.length - 1
  while (first <= last && !all[first]) first++
  while (last >= first && !all[last]) last--
  const lines = all.slice(first, last + 1).map((line): DraftLine => {
    const tags = LEADING_TAGS.exec(line)
    if (!tags) return { time: null, text: line }
    const m = TIME_TAG.exec(tags[1])!
    const extra = tags[1].slice(m[0].length)
    const text = line.slice(tags[1].length).trim()
    const item: DraftLine = { time: tagMs(m), text, tag: m[0] }
    if (extra) item.extra = extra
    return item
  })
  return { head, lines }
}

/** Сдвиг [offset:±мс] из служебных строк */
export function draftOffset(draft: Draft): number {
  for (const line of draft.head) {
    const m = OFFSET_TAG.exec(line)
    if (m) return Number(m[1])
  }
  return 0
}

/** «[мм:сс.сс]», как пишет и Android */
export function stamp(ms: number): string {
  const cs = Math.round(Math.max(0, ms) / 10)
  const m = Math.floor(cs / 6000)
  const s = Math.floor(cs / 100) % 60
  return `[${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}.${String(cs % 100).padStart(2, '0')}]`
}

/** «1:02.3» для колонки времени */
export function label(ms: number): string {
  const ds = Math.round(Math.max(0, ms) / 100)
  return `${Math.floor(ds / 600)}:${String(Math.floor(ds / 10) % 60).padStart(2, '0')}.${ds % 10}`
}

/** Текст строки для показа: без пословных меток <00:12.34> */
export const shownText = (text: string) => text.replace(WORD_TAG, '').replace(/\s{2,}/g, ' ').trim()

/** Метка строки для записи: исходная, если время не менялось, иначе «[мм:сс.сс]» */
function tagOf(l: DraftLine & { time: number }): string {
  const m = l.tag ? TIME_TAG.exec(l.tag) : null
  return m && tagMs(m) === l.time ? l.tag! : stamp(l.time)
}

/**
 * Текст черновика — он же сохраняемый файл: служебные строки, затем строки по порядку.
 * Размеченная — «[мм:сс.сс]слова», неразмеченная — просто слова без метки на своём месте
 * (никакого времени соседней строки или нуля), пустые строки-разделители остаются.
 */
export function draftText(draft: Draft): string {
  const body = draft.lines.map((l) => (l.time === null ? l.text : tagOf(l as DraftLine & { time: number }) + (l.extra ?? '') + l.text))
  return [...draft.head, ...body].join('\n')
}

/** Строки со словами (пустые разделители не в счёт; припев с несколькими метками — одна строка) */
export const worded = (lines: DraftLine[]) => lines.filter((l) => !!l.text).length
/** Строки со словами и меткой */
export const marked = (lines: DraftLine[]) => lines.filter((l) => l.time !== null && !!l.text).length
/** Строки со словами, которым ещё нужна метка */
export const unstamped = (lines: DraftLine[]) => worded(lines) - marked(lines)

/**
 * Что записать в файл. Без правок — исходный текст как был (байт в байт).
 * С правками — текст черновика как есть; переводы строк — как в исходном файле.
 */
export function saveText(text: string, original = ''): string {
  if (text === original) return original
  return /\r\n/.test(original) ? text.replace(/\r?\n/g, '\r\n') : text
}

/* История правок меток: снимки текста и курсора. Новая правка стирает «повтор» */
export interface Snapshot { text: string; cursor: number }
export interface History { past: Snapshot[]; future: Snapshot[] }
export const UNDO_LIMIT = 200
export const emptyHistory = (): History => ({ past: [], future: [] })
/** Запомнить состояние до правки */
export const pushHistory = (h: History, before: Snapshot): History => ({ past: [...h.past.slice(-(UNDO_LIMIT - 1)), before], future: [] })
/** Шаг назад: возвращает снимок, в который перейти, и новую историю (null — нечего отменять) */
export function undoHistory(h: History, current: Snapshot): { to: Snapshot; history: History } | null {
  const to = h.past[h.past.length - 1]
  return to ? { to, history: { past: h.past.slice(0, -1), future: [current, ...h.future] } } : null
}
export function redoHistory(h: History, current: Snapshot): { to: Snapshot; history: History } | null {
  const to = h.future[0]
  return to ? { to, history: { past: [...h.past, current], future: h.future.slice(1) } } : null
}

/** Метка строки index в момент ms; возвращает строки и куда встаёт курсор (следующая строка) */
export function stampAt(lines: DraftLine[], index: number, ms: number): { lines: DraftLine[]; next: number } {
  if (index < 0 || index >= lines.length) return { lines, next: index }
  const updated = lines.slice()
  updated[index] = { ...updated[index], time: Math.round(Math.max(0, ms) / 10) * 10, tag: undefined }
  return { lines: updated, next: Math.min(index + 1, lines.length - 1) }
}

export function clearAt(lines: DraftLine[], index: number): DraftLine[] {
  if (index < 0 || index >= lines.length || lines[index].time === null) return lines
  const updated = lines.slice()
  updated[index] = { ...updated[index], time: null, tag: undefined }
  return updated
}

/** Строка черновика, которая звучит в момент ms (по меткам, -1 — до первой) */
export function playingIndex(lines: DraftLine[], ms: number): number {
  let best = -1
  let bestTime = -1
  lines.forEach((l, i) => {
    if (l.time !== null && l.time <= ms && l.time >= bestTime) {
      best = i
      bestTime = l.time
    }
  })
  return best
}
