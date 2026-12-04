import { useState } from 'react'
import { useI18n } from '../../../i18n'
import { reportError } from '../../../lib/feedback'
import { installAndRelaunch, uninstallApp, type InstallStatus } from '../../../lib/install'
import { versionLabel } from '../../../lib/version'
import PlayerDialog from '../../PlayerDialog'

interface InstallSettingsProps {
  status: InstallStatus
  /* Состояние установки изменилось (например, удаление не закрыло приложение) — перечитать */
  onChanged: () => void
}

/**
 * «Система» → «Установка». Три состояния:
 *   • Playly нигде не установлен — «Установить» и галочка ярлыка на рабочем столе;
 *   • установлен, но запущена другая копия — версия установленной и «Установить эту версию»;
 *   • запущена установленная копия — её папка и «Удалить из системы» с подтверждением.
 */
export default function InstallSettings({ status, onChanged }: InstallSettingsProps) {
  const { t } = useI18n()
  const [desktop, setDesktop] = useState(true)
  const [installing, setInstalling] = useState(false)
  const [confirmOpen, setConfirmOpen] = useState(false)
  const [removeData, setRemoveData] = useState(false)
  const [uninstalling, setUninstalling] = useState(false)

  const install = async () => {
    setInstalling(true)
    try {
      /* После установки эта копия закрывается и открывается установленная */
      await installAndRelaunch(desktop)
    } catch (e) {
      reportError('installFailed', e)
      onChanged()
    } finally {
      setInstalling(false)
    }
  }

  const uninstall = async () => {
    setUninstalling(true)
    try {
      /* Запущена установленная копия — Rust закроет приложение сам */
      await uninstallApp(removeData)
      setConfirmOpen(false)
      onChanged()
    } catch (e) {
      reportError('uninstallFailed', e)
    } finally {
      setUninstalling(false)
    }
  }

  let name: string
  let desc: string
  if (status.runningInstalled) {
    name = t('install.installed')
    desc = status.dir ? t('install.installedDesc', { dir: status.dir }) : ''
  } else if (status.installed) {
    name = status.installedVersion
      ? t('install.otherInstalled', { v: versionLabel(status.installedVersion) })
      : t('install.otherInstalledUnknown')
    desc = t('install.otherInstalledDesc', { cur: versionLabel() })
  } else {
    name = t('install.notInstalled')
    desc = t('install.notInstalledDesc')
  }

  return (
    <div className="settings-section">
      <div className="section-title">{t('install.section')}</div>
      <div className="setting-row">
        <div className="setting-info">
          <div className="setting-name">{name}</div>
          {desc && <div className="setting-desc install-desc">{desc}</div>}
        </div>
        <div className="setting-control install-control">
          {status.runningInstalled ? (
            <button
              className="btn btn-danger"
              onClick={() => {
                /* Данные по умолчанию сохраняем — каждый раз заново */
                setRemoveData(false)
                setConfirmOpen(true)
              }}
              disabled={uninstalling}
            >
              {t('install.uninstall')}
            </button>
          ) : (
            <>
              <label className="install-check">
                <input type="checkbox" checked={desktop} disabled={installing} onChange={(e) => setDesktop(e.target.checked)} />
                {t('install.desktop')}
              </label>
              <button className="btn btn-primary" onClick={() => void install()} disabled={installing}>
                {installing ? t('install.installing') : status.installed ? t('install.installThis') : t('install.install')}
              </button>
            </>
          )}
        </div>
      </div>

      <PlayerDialog
        open={confirmOpen}
        title={t('install.uninstallTitle')}
        busy={uninstalling}
        onClose={() => setConfirmOpen(false)}
      >
        <p className="player-dialog-copy">{t('install.uninstallText')}</p>
        <label className="install-check install-check-block">
          <input type="checkbox" checked={removeData} disabled={uninstalling} onChange={(e) => setRemoveData(e.target.checked)} />
          <span>
            <span className="install-check-title">{t('install.removeData')}</span>
            <span className="install-check-sub">{t('install.removeDataDesc')}</span>
          </span>
        </label>
        <footer className="frame-modal-actions">
          <button className="btn" data-initial-focus onClick={() => setConfirmOpen(false)} disabled={uninstalling}>
            {t('common.cancel')}
          </button>
          <button className="btn btn-danger" onClick={() => void uninstall()} disabled={uninstalling}>
            {uninstalling ? t('install.uninstalling') : t('install.uninstallYes')}
          </button>
        </footer>
      </PlayerDialog>
    </div>
  )
}
