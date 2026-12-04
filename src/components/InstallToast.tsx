import { useEffect, useState } from 'react'
import { useI18n } from '../i18n'
import { reportError } from '../lib/feedback'
import { getInstallStatus, installAndRelaunch } from '../lib/install'
import { isUpdateToastVisible, useUpdater } from '../lib/updater'
import { readSettingsRaw, writeSettingsRaw } from './views/settings/helpers'
import './UpdateToast.css'

/* Не сразу после заставки: сначала пусть откроется сам плеер */
const SHOW_DELAY = 4000

/**
 * Один раз предлагает установить Playly, если запущен Playly.exe без установки и установленной копии нет.
 * «Не сейчас» запоминается (installPromptDismissed); поставить можно и потом — «Настройки» → «Система».
 */
export default function InstallToast() {
  const { t } = useI18n()
  const u = useUpdater()
  const [show, setShow] = useState(false)
  const [desktop, setDesktop] = useState(true)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    let alive = true
    const timer = setTimeout(async () => {
      const [status, raw] = await Promise.all([getInstallStatus(), readSettingsRaw()])
      if (!alive) return
      if (status.supported && !status.installed && !status.runningInstalled && raw.installPromptDismissed !== true) setShow(true)
    }, SHOW_DELAY)
    return () => {
      alive = false
      clearTimeout(timer)
    }
  }, [])

  /* Уведомление об обновлении занимает тот же угол — ждём, пока его закроют */
  if (!show || isUpdateToastVisible(u)) return null

  const later = () => {
    setShow(false)
    void writeSettingsRaw({ installPromptDismissed: true })
  }

  const install = async () => {
    setBusy(true)
    try {
      /* Установленная копия откроется сама, эта закроется */
      await installAndRelaunch(desktop)
    } catch (e) {
      reportError('installFailed', e)
      setShow(false)
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="update-toast install-toast" role="status">
      <span className="update-toast-icon" aria-hidden="true">
        <svg data-ic="download" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
          <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" />
          <polyline points="7 10 12 15 17 10" />
          <line x1="12" y1="15" x2="12" y2="3" />
        </svg>
      </span>
      <span className="update-toast-text">
        <span className="update-toast-title">{t('install.promptTitle')}</span>
        <span className="update-toast-sub">{t('install.promptSub')}</span>
        <label className="install-toast-check">
          <input type="checkbox" checked={desktop} disabled={busy} onChange={(e) => setDesktop(e.target.checked)} />
          {t('install.desktop')}
        </label>
      </span>
      <span className="update-toast-actions">
        <button className="btn btn-ghost" onClick={later} disabled={busy}>
          {t('install.promptLater')}
        </button>
        <button className="btn btn-primary" onClick={() => void install()} disabled={busy}>
          {busy ? t('install.installing') : t('install.install')}
        </button>
      </span>
    </div>
  )
}
