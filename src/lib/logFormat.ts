/*
 * Журнал приложения: формат записей, кольцевой буфер, очистка личных данных и отчёт для разработчика.
 * Модуль без импортов и побочных эффектов: его проверяет scripts/test.mjs. Сбор записей — в logs.ts.
 */

export type LogLevel = 'error' | 'warn' | 'info'

export interface LogEntry {
  /* Время, мс с 1970 */
  t: number
  l: LogLevel
  /* Источник: console, window, promise, feedback, rust, app; для других окон — «окно/источник» */
  s: string
  /* Сообщение (одна строка) */
  m: string
  /* Подробности: стек, аргументы */
  d?: string
  /* Сеанс: у каждого запуска свой, по нему видно записи прошлого запуска (например, перед сбоем) */
  sid: string
}

export const LOG_CAPACITY = 2000
export const MAX_MESSAGE = 2000
export const MAX_DETAILS = 8000

/** Кольцевой буфер: хранит последние capacity элементов, старые вытесняются */
export class RingBuffer<T> {
  private items: T[] = []
  private start = 0
  readonly capacity: number

  constructor(capacity: number) {
    this.capacity = Math.max(1, Math.floor(capacity))
  }

  get size(): number {
    return this.items.length
  }

  push(item: T): void {
    if (this.items.length < this.capacity) {
      this.items.push(item)
      return
    }
    this.items[this.start] = item
    this.start = (this.start + 1) % this.capacity
  }

  /** От старых к новым */
  toArray(): T[] {
    return this.start === 0 ? this.items.slice() : [...this.items.slice(this.start), ...this.items.slice(0, this.start)]
  }

  clear(): void {
    this.items = []
    this.start = 0
  }
}

export function truncate(text: string, max: number): string {
  return text.length > max ? `${text.slice(0, max)}… (+${text.length - max})` : text
}

const escapeRe = (s: string) => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')

/**
 * Убирает личное: имя пользователя Windows в путях (C:\Users\Имя → C:\Users\%USERNAME%),
 * домашние папки Linux/macOS, само имя (если известно) и похожие на токены строки.
 */
export function scrubText(text: string, username?: string | null): string {
  let out = text
    .replace(/([A-Za-z]:[\\/]+(?:Users|Documents and Settings)[\\/]+)[^\\/:*?"<>|\r\n]+/gi, '$1%USERNAME%')
    .replace(/(\/(?:home|Users)\/)[^/\s'"]+/g, '$1%USERNAME%')
  /* file:///C:/Users/… и закодированные пути */
  out = out.replace(/([A-Za-z]:(?:%5C|%2F)+Users(?:%5C|%2F)+)[^%/\\\s'"]+/gi, '$1%USERNAME%')
  const name = username?.trim()
  if (name && name.length >= 3 && name.toUpperCase() !== '%USERNAME%') {
    out = out.replace(new RegExp(`(^|[^\\p{L}\\p{N}_])${escapeRe(name)}(?=$|[^\\p{L}\\p{N}_])`, 'giu'), '$1%USERNAME%')
  }
  return out
    /* Токен Telegram-бота: 123456789:AA… */
    .replace(/\b\d{6,12}:[A-Za-z0-9_-]{30,}\b/g, '***')
    .replace(/\b(Bearer|Basic)\s+[A-Za-z0-9._~+/=-]{8,}/gi, '$1 ***')
    .replace(/\b(token|access_token|refresh_token|api[_-]?key|secret|password|passwd|authorization)(["']?\s*[:=]\s*["']?)(?!(?:Bearer|Basic)\s)[^\s"'&,;]+/gi, '$1$2***')
}

function describe(value: unknown, seen = new WeakSet<object>()): string {
  if (value instanceof Error) return `${value.name}: ${value.message}`
  if (typeof value === 'string') return value
  if (value === undefined) return 'undefined'
  if (typeof value === 'bigint') return `${value}n`
  if (typeof value !== 'object' || value === null) return String(value)
  try {
    return JSON.stringify(value, (_k, v) => {
      if (v instanceof Error) return `${v.name}: ${v.message}`
      if (typeof v === 'object' && v !== null) {
        if (seen.has(v)) return '[circular]'
        seen.add(v)
      }
      return typeof v === 'bigint' ? `${v}n` : v
    }) ?? String(value)
  } catch {
    return String(value)
  }
}

/** Аргументы console.* → сообщение и подробности (стеки ошибок) */
export function formatArgs(args: unknown[]): { m: string; d?: string } {
  const message = args.map((a) => describe(a)).join(' ').trim() || '(пусто)'
  const stacks = args
    .filter((a): a is Error => a instanceof Error && typeof a.stack === 'string')
    .map((e) => e.stack as string)
  const firstLine = message.split(/\r?\n/)[0]
  const rest = message.slice(firstLine.length).trim()
  const details = [rest, ...stacks].filter(Boolean).join('\n')
  return { m: truncate(firstLine, MAX_MESSAGE), d: details ? truncate(details, MAX_DETAILS) : undefined }
}

const LEVELS: readonly LogLevel[] = ['error', 'warn', 'info']

/** Строка файла журнала (JSON) → запись; битые строки пропускаются */
export function parseLogLine(line: string): LogEntry | null {
  const text = line.trim()
  if (!text.startsWith('{')) return null
  try {
    const raw = JSON.parse(text) as Record<string, unknown>
    const l = LEVELS.includes(raw.l as LogLevel) ? (raw.l as LogLevel) : 'info'
    const t = typeof raw.t === 'number' && Number.isFinite(raw.t) ? raw.t : 0
    const m = typeof raw.m === 'string' ? raw.m : ''
    if (!m) return null
    return {
      t,
      l,
      s: typeof raw.s === 'string' ? raw.s : 'app',
      m,
      d: typeof raw.d === 'string' && raw.d ? raw.d : undefined,
      sid: typeof raw.sid === 'string' ? raw.sid : '',
    }
  } catch {
    return null
  }
}

export function parseLogLines(text: string): LogEntry[] {
  const out: LogEntry[] = []
  for (const line of text.split(/\r?\n/)) {
    const entry = parseLogLine(line)
    if (entry) out.push(entry)
  }
  return out
}

const pad = (n: number, w = 2) => String(n).padStart(w, '0')

/** Локальное время записи: 2026-12-23 14:05:09.123 */
export function formatTime(t: number): string {
  const d = new Date(t)
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}.${pad(d.getMilliseconds(), 3)}`
}

/** Запись в текст для копирования и файла */
export function formatEntry(e: LogEntry): string {
  const head = `[${formatTime(e.t)}] ${e.l.toUpperCase().padEnd(5)} ${e.s}: ${e.m}`
  return e.d ? `${head}\n${e.d.replace(/^/gm, '    ')}` : head
}

export interface ReportInfo {
  version: string
  os: string
  webview?: string | null
  username?: string | null
}

export const REPORT_ENTRIES = 200

/**
 * Отчёт для разработчика: версия, система и последние maxN записей (сначала ошибки и предупреждения,
 * если всех слишком много), с вычищенным именем пользователя и токенами.
 */
export function buildReport(info: ReportInfo, entries: LogEntry[], maxN = REPORT_ENTRIES): string {
  const important = entries.filter((e) => e.l !== 'info')
  const pool = important.length >= maxN ? important : entries
  const tail = pool.slice(-maxN)
  const counts = { error: 0, warn: 0, info: 0 }
  for (const e of entries) counts[e.l]++
  const lines = [
    'Playly — отчёт журнала / log report',
    `Version: ${info.version}`,
    `OS: ${info.os}`,
    `WebView: ${info.webview || '—'}`,
    `Created: ${formatTime(Date.now())}`,
    `Entries: ${entries.length} (errors ${counts.error}, warnings ${counts.warn}, info ${counts.info}); shown ${tail.length}`,
    '',
    ...tail.map(formatEntry),
  ]
  return scrubText(lines.join('\n'), info.username)
}
