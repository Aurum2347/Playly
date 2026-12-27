import { useEffect, useMemo, useRef, useState } from 'react'
import { open } from '@tauri-apps/plugin-shell'
import { save } from '@tauri-apps/plugin-dialog'
import { writeTextFile } from '@tauri-apps/plugin-fs'
import { useI18n } from '../../i18n'
import { APP_VERSION } from '../../lib/version'
import { copyText } from '../../lib/clipboard'
import { buildReport, formatEntry, formatTime, scrubText, type LogEntry, type LogLevel } from '../../lib/logFormat'
import {
  clearLogs,
  getLogs,
  getSystemInfo,
  LOGS_CHANGED_EVENT,
  reloadLogs,
  sessionStartedAt,
  type SystemInfo,
} from '../../lib/logs'
import './LogsView.css'

/* Тот же контакт, что в «О программе» */
const TELEGRAM_CONTACT = 'https://t.me/aurums2347'
const PAGE = 300

type Filter = 'error' | 'warn' | 'all'
type Status = { kind: 'ok' | 'fail'; key: string } | null

function fileStamp(): string {
  return formatTime(Date.now()).slice(0, 16).replace(/[-: ]/g, (c) => (c === ' ' ? '-' : ''))
}

/** Страница «Журнал»: ошибки и предупреждения приложения, отчёт разработчику */
export default function LogsView() {
  const { t } = useI18n()
  const [entries, setEntries] = useState<LogEntry[]>(() => getLogs())
  const [info, setInfo] = useState<SystemInfo | null>(null)
  const [filter, setFilter] = useState<Filter>('all')
  const [query, setQuery] = useState('')
  const [limit, setLimit] = useState(PAGE)
  const [expanded, setExpanded] = useState<Set<string>>(() => new Set())
  const [status, setStatus] = useState<Status>(null)
  const [confirmClear, setConfirmClear] = useState(false)
  const statusTimer = useRef<ReturnType<typeof setTimeout> | null>(null)

  useEffect(() => {
    let alive = true
    const sync = () => alive && setEntries(getLogs())
    window.addEventListener(LOGS_CHANGED_EVENT, sync)
    void reloadLogs().then(sync)
    void getSystemInfo().then((i) => alive && setInfo(i))
    return () => {
      alive = false
      window.removeEventListener(LOGS_CHANGED_EVENT, sync)
      if (statusTimer.current) clearTimeout(statusTimer.current)
    }
  }, [])

  /* «Очистить» подтверждается вторым нажатием в течение 4 с */
  useEffect(() => {
    if (!confirmClear) return
    const id = setTimeout(() => setConfirmClear(false), 4000)
    return () => clearTimeout(id)
  }, [confirmClear])

  const counts = useMemo(() => {
    const c = { error: 0, warn: 0, info: 0 }
    for (const e of entries) c[e.l]++
    return c
  }, [entries])

  /* Новые сверху */
  const visible = useMemo(() => {
    const q = query.trim().toLowerCase()
    const out: LogEntry[] = []
    for (let i = entries.length - 1; i >= 0; i--) {
      const e = entries[i]
      if (filter !== 'all' && e.l !== filter) continue
      if (q && !`${e.m}\n${e.s}\n${e.d ?? ''}`.toLowerCase().includes(q)) continue
      out.push(e)
    }
    return out
  }, [entries, filter, query])

  const flash = (kind: 'ok' | 'fail', key: string) => {
    setStatus({ kind, key })
    if (statusTimer.current) clearTimeout(statusTimer.current)
    statusTimer.current = setTimeout(() => setStatus(null), 6000)
  }

  const reportInfo = () => ({
    version: APP_VERSION,
    os: info?.os ?? navigator.userAgent,
    webview: info?.webview,
    username: info?.username,
  })

  const handleCopy = async () => {
    // как и в отчёте, имя пользователя Windows в путях заменяется на %USERNAME%
    const text = scrubText([...visible].reverse().map(formatEntry).join('\n'), info?.username)
    if (!text) {
      flash('fail', 'nothingToCopy')
      return
    }
    const ok = await copyText(text)
    flash(ok ? 'ok' : 'fail', ok ? 'copied' : 'copyFailed')
  }

  const handleSave = async () => {
    try {
      const path = await save({
        defaultPath: `playly-log-${fileStamp()}.txt`,
        filters: [{ name: t('logs.fileFilter'), extensions: ['txt', 'log'] }],
      })
      if (!path) return
      await writeTextFile(path, buildReport(reportInfo(), entries, entries.length || 1))
      flash('ok', 'saved')
    } catch (e) {
      console.warn('Не удалось сохранить журнал:', e)
      flash('fail', 'saveFailed')
    }
  }

  const handleClear = async () => {
    if (!confirmClear) {
      setConfirmClear(true)
      return
    }
    setConfirmClear(false)
    await clearLogs()
    setExpanded(new Set())
    setEntries(getLogs())
    flash('ok', 'cleared')
  }

  const handleSend = async () => {
    const copied = await copyText(buildReport(reportInfo(), entries))
    if (!copied) {
      flash('fail', 'copyFailed')
      return
    }
    flash('ok', 'reportCopied')
    try {
      await open(TELEGRAM_CONTACT)
    } catch {
      window.open(TELEGRAM_CONTACT, '_blank', 'noopener')
    }
  }

  const toggle = (id: string) =>
    setExpanded((prev) => {
      const next = new Set(prev)
      if (next.has(id)) next.delete(id)
      else next.add(id)
      return next
    })

  const filters: Array<{ id: Filter; label: string; n: number }> = [
    { id: 'error', label: t('logs.filterErrors'), n: counts.error },
    { id: 'warn', label: t('logs.filterWarnings'), n: counts.warn },
    { id: 'all', label: t('logs.filterAll'), n: entries.length },
  ]
  const levelLabel: Record<LogLevel, string> = { error: t('logs.levelError'), warn: t('logs.levelWarn'), info: t('logs.levelInfo') }

  return (
    <div className="settings-section logs-view">
      <div className="logs-head">
        <div className="section-title">{t('logs.title')}</div>
        <div className="logs-sub">{t('logs.subtitle')}</div>
        <div className="logs-sysinfo" dir="ltr">
          <span>Playly {APP_VERSION}</span>
          <span>{info?.os ?? '…'}</span>
          <span>WebView2 {info ? info.webview ?? '—' : '…'}</span>
        </div>
      </div>

      <div className="logs-toolbar">
        <div className="logs-filters" role="tablist" aria-label={t('logs.filterLabel')}>
          {filters.map((f) => (
            <button
              key={f.id}
              role="tab"
              aria-selected={filter === f.id}
              className={`logs-filter ${filter === f.id ? 'active' : ''} is-${f.id}`}
              onClick={() => {
                setFilter(f.id)
                setLimit(PAGE)
              }}
            >
              {f.label}
              <span className="logs-filter-count">{f.n}</span>
            </button>
          ))}
        </div>
        <input
          className="logs-search"
          type="search"
          value={query}
          placeholder={t('logs.search')}
          aria-label={t('logs.search')}
          onChange={(e) => {
            setQuery(e.target.value)
            setLimit(PAGE)
          }}
        />
      </div>

      <div className="logs-actions">
        <button className="btn" onClick={handleCopy}>{t('logs.copy')}</button>
        <button className="btn" onClick={handleSave}>{t('logs.save')}</button>
        <button className={`btn ${confirmClear ? 'btn-danger' : ''}`} onClick={handleClear} disabled={!entries.length && !confirmClear}>
          {confirmClear ? t('logs.clearConfirm') : t('logs.clear')}
        </button>
        <button className="btn btn-primary logs-send" onClick={handleSend} title={t('logs.sendDesc')}>{t('logs.send')}</button>
      </div>

      {status && (
        <div className={`logs-status ${status.kind}`} role="status">{t(`logs.status.${status.key}`)}</div>
      )}

      {visible.length === 0 ? (
        <div className="logs-empty">{entries.length ? t('logs.noMatches') : t('logs.empty')}</div>
      ) : (
        <ul className="logs-list">
          {visible.slice(0, limit).map((e) => {
            const id = `${e.sid}|${e.t}|${e.s}|${e.m.length}|${e.m.slice(0, 24)}`
            const isOpen = expanded.has(id)
            return (
              <li key={id} className={`logs-entry is-${e.l} ${isOpen ? 'open' : ''}`}>
                <button className="logs-entry-row" onClick={() => e.d && toggle(id)} aria-expanded={e.d ? isOpen : undefined}>
                  <span className={`logs-level is-${e.l}`}>{levelLabel[e.l]}</span>
                  <time className="logs-time" dir="ltr" dateTime={new Date(e.t).toISOString()}>{formatTime(e.t).slice(5)}</time>
                  <span className="logs-source" dir="ltr">{e.s}</span>
                  {e.t < sessionStartedAt && <span className="logs-prev">{t('logs.previousRun')}</span>}
                  <span className="logs-message" dir="auto">{e.m}</span>
                  {e.d && <span className="logs-chevron" aria-hidden="true">▾</span>}
                </button>
                {isOpen && e.d && <pre className="logs-details" dir="ltr">{e.d}</pre>}
              </li>
            )
          })}
        </ul>
      )}
      {visible.length > limit && (
        <button className="btn btn-ghost logs-more" onClick={() => setLimit((n) => n + PAGE)}>
          {t('logs.showMore', { n: Math.min(PAGE, visible.length - limit) })}
        </button>
      )}
    </div>
  )
}
