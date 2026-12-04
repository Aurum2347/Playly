import { useEffect, useState } from 'react'
import { createPortal } from 'react-dom'
import {
  enable as enableAutostart,
  disable as disableAutostart,
  isEnabled as isAutostartEnabled,
} from '@tauri-apps/plugin-autostart'
import Twemoji from '../../../components/Twemoji'
import Collapse from '../../Collapse'
import { useI18n, LANGS } from '../../../i18n'
import { LangNotices } from './LangNotices'
import { DEFAULT_DISCORD_PARTS, DISCORD_PART_KEYS, type DiscordParts } from '../../../lib/discord'
import DiscordPreview from './DiscordPreview'
import MiniSettings from './MiniSettings'
import CacheSettings from './CacheSettings'
import InstallSettings from './InstallSettings'
import { useInstallStatus } from '../../../lib/install'
import { updatePrefs, usePrefs } from '../../../lib/prefs'
import { StreamerSetting } from '../../layout/StreamerControl'

interface SystemSectionProps {
  discordRpc?: boolean
  onChangeDiscordRpc?: (v: boolean) => void
  discordParts?: DiscordParts
  onChangeDiscordParts?: (parts: DiscordParts) => void
  /* Имена файлов обложек, которые сейчас используются, — их очистка кеша не трогает */
  getReferencedCovers?: () => Set<string>
}

export default function SystemSection({
  discordRpc = true,
  onChangeDiscordRpc,
  discordParts = DEFAULT_DISCORD_PARTS,
  onChangeDiscordParts,
  getReferencedCovers,
}: SystemSectionProps) {
  const prefs = usePrefs()
  const {
    lang,
    setLang,
    t,
    customLangs,
    refreshCustomLangs,
    createTemplate,
    selectCustom,
    openLanguagesFolder,
    langError,
    langWarning,
  } = useI18n()
  const [tempLang, setTempLang] = useState(lang)
  const [isLangModalOpen, setIsLangModalOpen] = useState(false)
  const [autostart, setAutostart] = useState(false)
  const [install, reloadInstall] = useInstallStatus()
  /* В сборке для Microsoft Store автозапуском управляет Windows (Параметры → Автозагрузка) */
  const showAutostart = !install?.store

  /* Читаем текущее состояние автозапуска из системы */
  useEffect(() => {
    isAutostartEnabled()
      .then((v) => setAutostart(v))
      .catch(() => {})
  }, [])

  /* Открыли модалку — обновили список кастомных языков */
  useEffect(() => {
    if (isLangModalOpen) refreshCustomLangs()
  }, [isLangModalOpen, refreshCustomLangs])

  const handleAutostartChange = async (v: boolean) => {
    setAutostart(v)
    try {
      if (v) {
        await enableAutostart()
      } else {
        await disableAutostart()
      }
    } catch (e) {
      console.error('Не удалось изменить автозапуск:', e)
      /* Возвращаем переключатель к реальному состоянию системы */
      isAutostartEnabled()
        .then((actual) => setAutostart(actual))
        .catch(() => setAutostart(!v))
    }
  }

  /* Что показывать на кнопке выбора языка */
  const currentMeta =
    LANGS.find((l) => l.id === lang) ??
    customLangs.find((c) => c.id === lang) ??
    LANGS[0]
  const currentFlag = 'flag' in currentMeta ? currentMeta.flag : currentMeta.iconemoji

  const handleApply = async () => {
    if (tempLang === 'ru' || tempLang === 'en') {
      setLang(tempLang)
      setIsLangModalOpen(false)
      return
    }
    /* С ошибкой или замечаниями окно остаётся открытым — видно, что не так с файлом */
    if ((await selectCustom(tempLang)) === 'ok') setIsLangModalOpen(false)
  }

  return (
    <>
      <h1 className="page-title">{t('settings.system.title')}</h1>
      <p className="page-subtitle">{t('settings.system.subtitle')}</p>
      <MiniSettings />

      <div className="settings-section">
        <div className="section-title">{t('settings.system.localization')}</div>
        <div className="setting-row">
          <div className="setting-info">
            <div className="setting-name">{t('settings.system.language')}</div>
            <div className="setting-desc">{t('settings.system.languageDesc')}</div>
          </div>
          <div className="setting-control">
            <button
              className="select-btn"
              onClick={() => {
                setTempLang(lang)
                setIsLangModalOpen(true)
              }}
            >
              <span className="btn-label">
                <Twemoji text={`${currentFlag} ${currentMeta.title}`} />
              </span>
              <svg data-ic="chevron-down"
                className="chevron"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth="2"
              >
                <polyline points="6 9 12 15 18 9" />
              </svg>
            </button>
          </div>
        </div>
      </div>

      <div className="settings-section">
        <div className="section-title">{t('powerSave.section')}</div>
        <div className="setting-row">
          <div className="setting-info">
            <div className="setting-name">{t('powerSave.name')}</div>
            <div className="setting-desc">{t('powerSave.desc')}</div>
          </div>
          <div className="setting-control">
            <label className="toggle">
              <input type="checkbox" checked={prefs.powerSave} onChange={(e) => updatePrefs({ powerSave: e.target.checked, powerSavePrompted: true })} />
              <span className="toggle-slider"></span>
            </label>
          </div>
        </div>
        <div className="setting-row">
          <div className="setting-info">
            <div className="setting-name">{t('trayNotice.setting')}</div>
            <div className="setting-desc">{t('trayNotice.settingDesc')}</div>
          </div>
          <div className="setting-control">
            <label className="toggle">
              <input type="checkbox" checked={prefs.trayNotice} onChange={(e) => updatePrefs({ trayNotice: e.target.checked })} />
              <span className="toggle-slider"></span>
            </label>
          </div>
        </div>
      </div>

      <div className="settings-section">
        <div className="section-title">{t('streamer.title')}</div>
        <StreamerSetting />
      </div>

      {install?.supported && <InstallSettings status={install} onChanged={reloadInstall} />}

      <div className="settings-section">
        <div className="section-title">{t('settings.nav.system')}</div>
        {showAutostart && (
          <div className="setting-row">
            <div className="setting-info">
              <div className="setting-name">{t('settings.system.autostart')}</div>
              <div className="setting-desc">{t('settings.system.autostartDesc')}</div>
            </div>
            <div className="setting-control">
              <label className="toggle">
                <input
                  type="checkbox"
                  checked={autostart}
                  onChange={(e) => handleAutostartChange(e.target.checked)}
                />
                <span className="toggle-slider"></span>
              </label>
            </div>
          </div>
        )}
        <div className="setting-row">
          <div className="setting-info">
            <div className="setting-name">{t('settings.system.discord')}</div>
            <div className="setting-desc">{t('settings.system.discordDesc')}</div>
          </div>
          <div className="setting-control">
            <label className="toggle">
              <input
                type="checkbox"
                checked={discordRpc}
                onChange={(e) => onChangeDiscordRpc?.(e.target.checked)}
              />
              <span className="toggle-slider"></span>
            </label>
          </div>
        </div>

        <Collapse open={discordRpc}>
          <div className="rpc-panel">
            <div className="rpc-panel-parts">
              <div className="rpc-panel-title">{t('settings.system.discordParts')}</div>
              <div className="rpc-panel-desc">{t('settings.system.discordPartsDesc')}</div>
              <div className="rpc-chips">
                {DISCORD_PART_KEYS.map((key) => (
                  <label key={key} className={`rpc-chip ${discordParts[key] ? 'on' : ''}`}>
                    <input
                      type="checkbox"
                      checked={discordParts[key]}
                      onChange={(e) => onChangeDiscordParts?.({ ...discordParts, [key]: e.target.checked })}
                    />
                    <span className="rpc-chip-check" aria-hidden="true">
                      <svg data-ic="check" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="3" strokeLinecap="round" strokeLinejoin="round"><polyline points="20 6 9 17 4 12" /></svg>
                    </span>
                    {t(`settings.system.discordPart_${key}`)}
                  </label>
                ))}
              </div>
              <div className="rpc-panel-hint">{t('settings.system.discordHiddenHint')}</div>
            </div>
            <DiscordPreview parts={discordParts} />
          </div>
        </Collapse>
      </div>

      <CacheSettings getReferencedCovers={getReferencedCovers} />

      {/* ===== Модалка языка: ВСЕГДА в DOM, класс open даёт анимации входа и выхода ===== */}
      {createPortal(
        <div
          className={`modal-overlay ${isLangModalOpen ? 'open' : ''}`}
          onClick={(e) => e.target === e.currentTarget && setIsLangModalOpen(false)}
        >
          <div className="modal" onClick={(e) => e.stopPropagation()}>
            <div className="modal-title">{t('settings.system.chooseLanguage')}</div>
            {/* ===== Свой перевод не включился или взят не целиком ===== */}
            <LangNotices error={langError} warning={langWarning} />

            <div className="lang-info-card">
              <div className="lang-info-title">{t('settings.system.helpTitle')}</div>
              <div className="lang-info-text">{t('settings.system.helpText')}</div>
              <a
                href="https://github.com/Aurum2347/Playly/issues/new"
                className="btn-link"
                onClick={async (e) => {
                  e.preventDefault()
                  try {
                    const { open } = await import('@tauri-apps/plugin-shell')
                    await open('https://github.com/Aurum2347/Playly/issues/new')
                  } catch (err) {
                    console.error('Не удалось открыть ссылку:', err)
                  }
                }}
              >
                <svg data-ic="link"
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  strokeWidth="2"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                >
                  <path d="M10 13a5 5 0 007.54.54l3-3a5 5 0 00-7.07-7.07l-1.72 1.71" />
                  <path d="M14 11a5 5 0 00-7.54-.54l-3 3a5 5 0 007.07 7.07l1.71-1.71" />
                </svg>
                {t('common.open')}
              </a>
            </div>

            <div className="language-list">
              {/* Встроенные языки */}
              {LANGS.map((l) => (
                <div
                  key={l.id}
                  className={`language-item ${tempLang === l.id ? 'selected' : ''}`}
                  onClick={() => setTempLang(l.id)}
                >
                  <span className="language-flag">
                    <Twemoji text={l.flag} />
                  </span>
                  <span className="language-name">{t(`settings.system.langNames.${l.id}`)}</span>
                  <span className="language-native">{l.title}</span>
                </div>
              ))}

              {/* Кастомные языки из папки languages */}
              {customLangs.map((cl) => (
                <div
                  key={cl.id}
                  className={`language-item ${tempLang === cl.id ? 'selected' : ''} ${cl.error ? 'broken' : ''}`}
                  onClick={() => setTempLang(cl.id)}
                  title={cl.error ? t('settings.system.langBroken') : undefined}
                >
                  <span className="language-flag">
                    <Twemoji text={cl.iconemoji} />
                  </span>
                  <span className="language-name">{cl.title}</span>
                  <span className="language-native">{cl.error ? t('settings.system.langBroken') : cl.id}</span>
                </div>
              ))}
            </div>

            {/* ===== Свой перевод: шаблон + папка ===== */}
            <div className="lang-info-card">
              <div className="lang-info-title">{t('settings.system.customTitle')}</div>
              <div className="lang-info-text">{t('settings.system.customText')}</div>
              <div style={{ display: 'flex', gap: 8 }}>
                <button
                  className="btn"
                  onClick={() => createTemplate(tempLang === 'ru' ? 'ru' : 'en')}
                >
                  {t('settings.system.createTemplate')}
                </button>
                <button className="btn btn-ghost" onClick={openLanguagesFolder}>
                  {t('settings.system.openFolder')}
                </button>
              </div>
            </div>

            <div className="modal-actions">
              <button className="btn" onClick={() => setIsLangModalOpen(false)}>
                {t('common.cancel')}
              </button>
              <button className="btn btn-primary" onClick={handleApply}>
                {t('settings.system.apply')}
              </button>
            </div>
          </div>
        </div>,
        document.body
      )}
    </>
  )
}