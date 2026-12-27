/*
 * Журнал приложения: перехватывает console.error/warn, необработанные ошибки и отклонённые промисы,
 * сообщения FeedbackHost; держит последние 2000 записей в памяти и дописывает их в файл
 * (logs.rs: папка данных приложения, ротация ~1 МБ), чтобы журнал пережил перезапуск и сбой.
 * В простое ничего не делает: таймер записи заводится только при новой записи.
 */
import { invoke } from '@tauri-apps/api/core'
import { FEEDBACK_EVENT, type FeedbackMessage } from './feedback'
import { formatArgs, LOG_CAPACITY, MAX_DETAILS, parseLogLines, RingBuffer, truncate, type LogEntry, type LogLevel } from './logFormat'

export const OPEN_LOGS_EVENT = 'playly-open-logs'
export const LOGS_CHANGED_EVENT = 'playly-logs-changed'

const buffer = new RingBuffer<LogEntry>(LOG_CAPACITY)
/* Начало этого запуска: записи раньше него — из прошлых запусков (в том числе перед сбоем) */
export const sessionStartedAt = Date.now()
const sessionId = `${sessionStartedAt.toString(36)}-${Math.random().toString(36).slice(2, 6)}`
let windowLabel = 'main'
let installed = false
let pending: string[] = []
let flushTimer: ReturnType<typeof setTimeout> | null = null
let notifyQueued = false
/* Защита от рекурсии: ошибка внутри записи не должна снова попасть в журнал */
let inside = false

const hasTauri = () => typeof window !== 'undefined' && '__TAURI_INTERNALS__' in window

function scheduleNotify() {
  if (notifyQueued) return
  notifyQueued = true
  queueMicrotask(() => {
    notifyQueued = false
    window.dispatchEvent(new Event(LOGS_CHANGED_EVENT))
  })
}

function scheduleFlush(soon: boolean) {
  if (!hasTauri()) return
  const delay = soon ? 300 : 1500
  if (flushTimer) {
    if (!soon) return
    clearTimeout(flushTimer)
  }
  flushTimer = setTimeout(() => {
    flushTimer = null
    void flushLogs()
  }, delay)
}

/** Дописать накопленное в файл */
export async function flushLogs(): Promise<void> {
  if (flushTimer) {
    clearTimeout(flushTimer)
    flushTimer = null
  }
  if (!pending.length || !hasTauri()) return
  const lines = pending
  pending = []
  try {
    await invoke('logs_append', { lines })
  } catch {
    /* Файл недоступен — записи остаются в памяти */
  }
}

/** Добавить запись (уровень info — для заметных событий, не для горячих путей) */
export function addLog(level: LogLevel, source: string, message: string, details?: string) {
  if (inside) return
  inside = true
  try {
    const entry: LogEntry = {
      t: Date.now(),
      l: level,
      s: windowLabel === 'main' ? source : `${windowLabel}/${source}`,
      m: message,
      d: details ? truncate(details, MAX_DETAILS) : undefined,
      sid: sessionId,
    }
    buffer.push(entry)
    pending.push(JSON.stringify(entry))
    if (pending.length > LOG_CAPACITY) pending = pending.slice(-LOG_CAPACITY)
    scheduleFlush(level === 'error')
    scheduleNotify()
  } finally {
    inside = false
  }
}

function wrapConsole(method: 'error' | 'warn') {
  const original = console[method]
  /* Оригинал вызывается первым и с теми же аргументами: инструменты разработчика показывают всё как раньше */
  console[method] = function (...args: unknown[]) {
    original.apply(console, args)
    if (inside) return
    try {
      const { m, d } = formatArgs(args)
      /* reportError пишет «[playly] ключ» — это ошибки из окон FeedbackHost */
      const source = typeof args[0] === 'string' && args[0].startsWith('[playly] ') ? 'feedback' : 'console'
      addLog(method, source, m, d)
    } catch {
      /* Журнал не должен ломать console */
    }
  }
}

/** Подключить журнал (один раз на окно) */
export function installLogging(label = 'main') {
  if (installed || typeof window === 'undefined') return
  installed = true
  windowLabel = label
  wrapConsole('error')
  wrapConsole('warn')
  window.addEventListener('error', (e) => {
    /* Ошибки загрузки ресурсов (img, audio) приходят Event без message — их не пишем */
    if (!(e instanceof ErrorEvent) || !e.message) return
    const where = e.filename ? `${e.filename}:${e.lineno}:${e.colno}` : ''
    const stack = e.error instanceof Error ? e.error.stack : undefined
    addLog('error', 'window', e.message, [where, stack].filter(Boolean).join('\n') || undefined)
  })
  window.addEventListener('unhandledrejection', (e) => {
    const { m, d } = formatArgs([e.reason])
    addLog('error', 'promise', m, d)
  })
  window.addEventListener(FEEDBACK_EVENT, (e) => {
    const msg = (e as CustomEvent<FeedbackMessage>).detail
    /* Ошибки уже записаны через console.error в reportError; уведомления — как info */
    if (msg?.kind === 'notice') addLog('info', 'feedback', msg.key, msg.vars ? JSON.stringify(msg.vars) : undefined)
  })
  window.addEventListener('pagehide', () => void flushLogs())
}

/** Записи в памяти: от старых к новым */
export function getLogs(): LogEntry[] {
  return buffer.toArray()
}

/** Сеанс этого запуска */
export function currentSessionId(): string {
  return sessionId
}

/** Перечитать файл журнала: там же записи прошлых запусков и других окон */
export async function reloadLogs(): Promise<LogEntry[]> {
  if (!hasTauri()) return getLogs()
  await flushLogs()
  try {
    const text = await invoke<string>('logs_read')
    const entries = parseLogLines(text).slice(-LOG_CAPACITY)
    buffer.clear()
    for (const entry of entries) buffer.push(entry)
    scheduleNotify()
  } catch {
    /* Остаётся то, что в памяти */
  }
  return getLogs()
}

export async function clearLogs(): Promise<void> {
  pending = []
  buffer.clear()
  if (hasTauri()) {
    try {
      await invoke('logs_clear')
    } catch (e) {
      console.warn('Не удалось очистить файл журнала:', e)
    }
  }
  scheduleNotify()
}

export interface SystemInfo {
  os: string
  webview: string | null
  username: string | null
  logPath: string | null
}

let systemInfo: Promise<SystemInfo> | null = null

/** Система, версия WebView2 и имя пользователя (для вычистки из отчёта) */
export function getSystemInfo(): Promise<SystemInfo> {
  if (!systemInfo) {
    const fallback: SystemInfo = { os: navigator.userAgent, webview: null, username: null, logPath: null }
    systemInfo = hasTauri()
      ? invoke<SystemInfo>('logs_system_info').catch(() => fallback)
      : Promise.resolve(fallback)
  }
  return systemInfo
}

/** Открыть страницу журнала (из окон ошибок и откуда угодно) */
export function openLogs() {
  window.dispatchEvent(new Event(OPEN_LOGS_EVENT))
}
