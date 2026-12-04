import { useEffect, useState } from 'react'
import { invoke } from '@tauri-apps/api/core'
import { useI18n } from '../../i18n'
import { toggleStreamer, updatePrefs, usePrefs } from '../../lib/prefs'
import { isLinux } from '../../lib/platform'
import './StreamerControl.css'

/* Скрывать окна от захвата умеют Windows 10 2004+ и macOS; на Linux такого механизма нет */
let captureSupport: Promise<boolean> | null = null
function captureHideSupported(): Promise<boolean> {
  captureSupport ??= invoke<boolean>('capture_hide_supported').catch(() => false)
  return captureSupport
}

/** null — ещё не известно, поддерживается ли скрытие; на Linux ответ известен сразу */
function useCaptureSupport(): boolean | null {
  const [supported, setSupported] = useState<boolean | null>(isLinux ? false : null)
  useEffect(() => {
    void captureHideSupported().then(setSupported)
  }, [])
  return supported
}

/** Кнопка в шапке: нажал — режим включился, нажал ещё раз — выключился */
export default function StreamerButton() {
  const { t } = useI18n()
  const { streamer } = usePrefs()
  const supported = useCaptureSupport()
  const active = streamer && supported === true
  /* Где скрыть окна от захвата нельзя (Linux), кнопки в шапке нет вовсе */
  if (supported === false) return null
  const title = active ? t('streamer.hintOn') : t('streamer.hintOff')

  return (
    <button
      type="button"
      className={`tb-btn tb-streamer ${active ? 'on' : ''}`}
      onClick={toggleStreamer}
      title={title}
      aria-label={title}
      aria-pressed={active}
    >
      <svg data-ic="video-off" data-ic-on={active} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
        <rect x="2" y="6" width="14" height="12" rx="2.5" />
        <path d="m16 10.5 5-3v9l-5-3" />
        <line className="tb-streamer-slash" x1="3" y1="3" x2="21" y2="21" pathLength={1} />
      </svg>
    </button>
  )
}

/** Тот же переключатель в «Настройки → Система» */
export function StreamerSetting() {
  const { t } = useI18n()
  const { streamer } = usePrefs()
  const supported = useCaptureSupport()
  return (
    <div className="setting-row">
      <div className="setting-info">
        <div className="setting-name">{t('streamer.title')}</div>
        <div className="setting-desc">{supported === false ? t('streamer.unsupported') : t('streamer.desc')}</div>
      </div>
      <div className="setting-control">
        <label className="toggle">
          <input
            type="checkbox"
            checked={streamer && supported !== false}
            disabled={supported === false}
            onChange={(e) => updatePrefs({ streamer: e.target.checked })}
          />
          <span className="toggle-slider"></span>
        </label>
      </div>
    </div>
  )
}
