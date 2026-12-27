import { useCallback, useEffect, useState } from 'react'
import { useI18n } from '../../../i18n'
import { askConfirm } from '../../../lib/confirm'
import { APP_VERSION } from '../../../lib/version'
import {
  AUTO_BACKUPS_KEEP,
  applyBackup,
  exportBackup,
  listAutoBackups,
  pickBackup,
  readAutoBackup,
  type AutoBackup,
} from '../../../lib/backup'
import { BACKUP_GROUPS, type BackupError, type BackupGroup, type ParsedBackup, type ParseResult } from '../../../lib/backupFormat'
import './BackupSection.css'

/*
 * ===== Резервная копия настроек =====
 * Экспорт в JSON, импорт с проверкой и выбором групп, автокопии перед каждым импортом.
 * Пропсов нет: раздел сам читает и пишет файлы, после импорта интерфейс перезагружается.
 */

const PLATFORM_LABEL: Record<string, string> = { windows: 'Windows', mac: 'macOS', linux: 'Linux' }

/* Сравнение версий вида 2.1.1: копия из более новой версии получает предупреждение */
function isNewer(a: string, b: string): boolean {
  const pa = a.split('.').map((x) => parseInt(x, 10) || 0)
  const pb = b.split('.').map((x) => parseInt(x, 10) || 0)
  for (let i = 0; i < Math.max(pa.length, pb.length); i++) {
    if ((pa[i] ?? 0) !== (pb[i] ?? 0)) return (pa[i] ?? 0) > (pb[i] ?? 0)
  }
  return false
}

interface Picked {
  /* Имя файла (без пути) или автокопии */
  name: string
  auto: boolean
  backup: ParsedBackup
}

type Status = { kind: 'ok' | 'error'; text: string } | null

const WarningIcon = () => (
  <svg data-ic="warning" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <path d="M10.3 3.9 1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z" />
    <line x1="12" y1="9" x2="12" y2="13" />
    <line x1="12" y1="17" x2="12.01" y2="17" />
  </svg>
)

const DownloadIcon = () => (
  <svg data-ic="download" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" />
    <polyline points="7 10 12 15 17 10" />
    <line x1="12" y1="15" x2="12" y2="3" />
  </svg>
)

const UploadIcon = () => (
  <svg data-ic="upload" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" />
    <polyline points="17 8 12 3 7 8" />
    <line x1="12" y1="3" x2="12" y2="15" />
  </svg>
)

const HistoryIcon = () => (
  <svg data-ic="history" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <path d="M12 8v4l3 2" />
    <path d="M3.05 11a9 9 0 1 1 .5 4" />
    <polyline points="3 4 3 11 10 11" />
  </svg>
)

export default function BackupSection() {
  const { t, locale } = useI18n()
  const [exporting, setExporting] = useState(false)
  const [exportStatus, setExportStatus] = useState<Status>(null)
  const [reading, setReading] = useState(false)
  const [pickError, setPickError] = useState<BackupError | null>(null)
  const [picked, setPicked] = useState<Picked | null>(null)
  const [selected, setSelected] = useState<Set<BackupGroup>>(new Set())
  const [applying, setApplying] = useState(false)
  const [applyStatus, setApplyStatus] = useState<Status>(null)
  const [needsReload, setNeedsReload] = useState(false)
  const [autos, setAutos] = useState<AutoBackup[]>([])

  const refreshAutos = useCallback(() => {
    void listAutoBackups().then(setAutos)
  }, [])
  useEffect(refreshAutos, [refreshAutos])

  const formatDate = (d: Date | string) => {
    const date = typeof d === 'string' ? new Date(d) : d
    if (!Number.isFinite(date.getTime()) || date.getTime() === 0) return t('backup.unknownDate')
    return new Intl.DateTimeFormat(locale, { dateStyle: 'medium', timeStyle: 'short' }).format(date)
  }

  /* ===== Экспорт ===== */
  const onExport = async () => {
    setExporting(true)
    setExportStatus(null)
    try {
      const path = await exportBackup()
      if (path) setExportStatus({ kind: 'ok', text: t('backup.exported', { path }) })
    } catch (e) {
      console.error('Копия не сохранилась:', e)
      setExportStatus({ kind: 'error', text: t('backup.exportFailed') })
    } finally {
      setExporting(false)
    }
  }

  /* ===== Импорт ===== */
  const showResult = (result: ParseResult, name: string, auto: boolean) => {
    setApplyStatus(null)
    if (!result.ok) {
      setPicked(null)
      setPickError(result.error)
      return
    }
    setPickError(null)
    setPicked({ name, auto, backup: result.backup })
    setSelected(new Set(result.backup.groups))
  }

  const onPick = async () => {
    setReading(true)
    try {
      const res = await pickBackup()
      if (res) showResult(res.result, res.path.split(/[/\\]/).pop() ?? res.path, false)
    } catch (e) {
      console.error('Копия не открылась:', e)
      showResult({ ok: false, error: 'notJson' }, '', false)
    } finally {
      setReading(false)
    }
  }

  const onOpenAuto = async (name: string) => {
    setReading(true)
    try {
      showResult(await readAutoBackup(name), name, true)
    } finally {
      setReading(false)
    }
  }

  const toggleGroup = (g: BackupGroup) => {
    setSelected((prev) => {
      const next = new Set(prev)
      if (next.has(g)) next.delete(g)
      else next.add(g)
      return next
    })
  }

  const onApply = async () => {
    if (!picked || selected.size === 0) return
    if (!(await askConfirm(t('backup.confirm')))) return
    setApplying(true)
    setApplyStatus(null)
    try {
      const groups = BACKUP_GROUPS.filter((g) => selected.has(g))
      const failed = await applyBackup(picked.backup, groups)
      if (failed.length === 0) {
        window.location.reload()
        return
      }
      setApplyStatus({ kind: 'error', text: t('backup.partFailed', { groups: failed.map((g) => t(`backup.groups.${g}`)).join(', ') }) })
      setNeedsReload(true)
    } catch (e) {
      console.error('Копия не применилась:', e)
      setApplyStatus({ kind: 'error', text: t('backup.applyFailed') })
    } finally {
      setApplying(false)
      refreshAutos()
    }
  }

  const meta = picked?.backup.meta
  const metaText = meta
    ? meta.platform
      ? t('backup.previewMetaPlatform', { version: meta.appVersion || '?', platform: PLATFORM_LABEL[meta.platform] ?? meta.platform, date: formatDate(meta.createdAt) })
      : t('backup.previewMeta', { version: meta.appVersion || '?', date: formatDate(meta.createdAt) })
    : ''
  const allSelected = !!picked && picked.backup.groups.every((g) => selected.has(g))

  return (
    <>
      <h1 className="page-title">{t('backup.title')}</h1>
      <p className="page-subtitle">{t('backup.subtitle')}</p>

      <div className="backup-warning" role="note">
        <span className="backup-warning-icon">
          <WarningIcon />
        </span>
        <div>
          <div className="backup-warning-title">{t('backup.warningTitle')}</div>
          <p className="backup-warning-text">{t('backup.warning')}</p>
        </div>
      </div>

      {/* ===== Экспорт ===== */}
      <section className="settings-section backup-card" data-card="export">
        <div className="backup-card-head">
          <span className="backup-card-icon">
            <DownloadIcon />
          </span>
          <div className="backup-card-titles">
            <div className="backup-card-title">{t('backup.exportTitle')}</div>
            <div className="backup-card-desc">{t('backup.exportDesc')}</div>
          </div>
          <button className="btn btn-primary" onClick={() => void onExport()} disabled={exporting}>
            {exporting ? t('backup.exporting') : t('backup.exportButton')}
          </button>
        </div>
        {exportStatus && <p className={`backup-status ${exportStatus.kind}`}>{exportStatus.text}</p>}
        <div className="backup-lists">
          <div className="backup-list">
            <div className="backup-list-title">{t('backup.included')}</div>
            <ul>
              {BACKUP_GROUPS.map((g) => (
                <li key={g}>
                  <span className="backup-group-name">{t(`backup.groups.${g}`)}</span>
                  <span className="backup-group-hint">{t(`backup.groupHints.${g}`)}</span>
                </li>
              ))}
            </ul>
          </div>
          <div className="backup-list">
            <div className="backup-list-title">{t('backup.excluded')}</div>
            <p className="backup-list-text">{t('backup.excludedList')}</p>
            <p className="backup-list-text backup-note">{t('backup.noImages')}</p>
          </div>
        </div>
      </section>

      {/* ===== Импорт ===== */}
      <section className="settings-section backup-card" data-card="import">
        <div className="backup-card-head">
          <span className="backup-card-icon">
            <UploadIcon />
          </span>
          <div className="backup-card-titles">
            <div className="backup-card-title">{t('backup.importTitle')}</div>
            <div className="backup-card-desc">{t('backup.importDesc')}</div>
          </div>
          <button className="btn" onClick={() => void onPick()} disabled={reading || applying}>
            {reading ? t('backup.reading') : t('backup.importButton')}
          </button>
        </div>
        {pickError && (
          <p className="backup-status error" data-error={pickError}>
            {t(`backup.errors.${pickError}`)}
          </p>
        )}

        {picked && (
          <div className="backup-preview">
            <div className="backup-preview-head">
              <div>
                <div className="backup-preview-title">{t('backup.previewTitle')}</div>
                <div className="backup-preview-meta">
                  {picked.auto && <span className="backup-chip">{t('backup.fromAuto')}</span>}
                  <span className="backup-file">{picked.name}</span>
                  <span>{metaText}</span>
                </div>
              </div>
              <button
                className="btn backup-select-all"
                disabled={allSelected}
                onClick={() => setSelected(new Set(picked.backup.groups))}
              >
                {t('backup.selectAll')}
              </button>
            </div>

            {meta && meta.appVersion && isNewer(meta.appVersion, APP_VERSION) && (
              <p className="backup-status warn">{t('backup.newerApp', { version: meta.appVersion })}</p>
            )}

            <div className="backup-groups">
              {picked.backup.groups.map((g) => (
                <label key={g} className={`backup-group ${selected.has(g) ? 'on' : ''}`}>
                  <input type="checkbox" checked={selected.has(g)} onChange={() => toggleGroup(g)} data-group={g} />
                  <span className="backup-group-text">
                    <span className="backup-group-name">{t(`backup.groups.${g}`)}</span>
                    <span className="backup-group-hint">{t(`backup.groupHints.${g}`)}</span>
                  </span>
                </label>
              ))}
            </div>

            {picked.backup.ignored.length > 0 && (
              <details className="backup-details" data-kind="ignored">
                <summary>
                  {t('backup.ignored', { n: picked.backup.ignored.length })} · {t('backup.details')}
                </summary>
                <code>{picked.backup.ignored.slice(0, 50).join(', ')}</code>
              </details>
            )}
            {picked.backup.invalid.length > 0 && (
              <details className="backup-details" data-kind="invalid">
                <summary>
                  {t('backup.invalid', { n: picked.backup.invalid.length })} · {t('backup.details')}
                </summary>
                <code>{picked.backup.invalid.slice(0, 50).join(', ')}</code>
              </details>
            )}

            {applyStatus && <p className={`backup-status ${applyStatus.kind}`}>{applyStatus.text}</p>}
            {selected.size === 0 && <p className="backup-status warn">{t('backup.nothingSelected')}</p>}

            <div className="backup-actions">
              <button
                className="btn"
                onClick={() => {
                  setPicked(null)
                  setApplyStatus(null)
                }}
                disabled={applying}
              >
                {t('backup.cancel')}
              </button>
              {needsReload ? (
                <button className="btn btn-primary" onClick={() => window.location.reload()}>
                  {t('backup.reloadNow')}
                </button>
              ) : (
                <button className="btn btn-primary" onClick={() => void onApply()} disabled={applying || selected.size === 0}>
                  {applying ? t('backup.applying') : t('backup.apply')}
                </button>
              )}
            </div>
          </div>
        )}
      </section>

      {/* ===== Автокопии ===== */}
      <section className="settings-section backup-card" data-card="auto">
        <div className="backup-card-head">
          <span className="backup-card-icon">
            <HistoryIcon />
          </span>
          <div className="backup-card-titles">
            <div className="backup-card-title">{t('backup.autoTitle')}</div>
            <div className="backup-card-desc">{t('backup.autoDesc', { n: AUTO_BACKUPS_KEEP })}</div>
          </div>
        </div>
        {autos.length === 0 ? (
          <p className="backup-empty">{t('backup.autoEmpty')}</p>
        ) : (
          <ul className="backup-autos">
            {autos.map((a) => (
              <li key={a.name}>
                <span className="backup-auto-date">{formatDate(a.date)}</span>
                <button className="btn" onClick={() => void onOpenAuto(a.name)} disabled={reading || applying}>
                  {t('backup.autoOpen')}
                </button>
              </li>
            ))}
          </ul>
        )}
      </section>
    </>
  )
}
