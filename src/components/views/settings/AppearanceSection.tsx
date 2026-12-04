import { useEffect, useRef, useState, type CSSProperties } from 'react'
import { createPortal } from 'react-dom'
import { join } from '@tauri-apps/api/path'
import { exists, readFile, writeFile } from '@tauri-apps/plugin-fs'
import { open } from '@tauri-apps/plugin-dialog'
import { anyCaseExtensions } from '../../../lib/platform'
import {
  activateFont,
  applyTheme,
  deactivateFont,
  deleteFontFiles,
  getFontsDir,
  loadThemeSetting,
  readFontSetting,
  readSettingsRaw,
  removeSettingsKeys,
  saveThemeSetting,
  sliderPercent,
  useOutsideClose,
  writeFontSetting,
  writeSettingsRaw,
  type ThemeMode,
} from './helpers'
import { useI18n } from '../../../i18n'
import type { Track } from '../../../App'
import type { AppBackdrop, ParticleSettings } from '../../../lib/appearance'
import IconEditor from './IconEditor'
import { resetIcon } from '../../../lib/appIcon'
import BackdropSettings from './BackdropSettings'
import ParticleSettingsSection from './ParticleSettingsSection'
import {
  applyUiScale,
  clampUiScale,
  UI_SCALE_DEFAULT,
  UI_SCALE_MAX,
  UI_SCALE_MIN,
  UI_SCALE_STEP,
} from '../../../lib/uiScale'

const APPEARANCE_TABS = ['general', 'background', 'icon'] as const

/* Всё, что сбрасывает «Сбросить все настройки». Язык, библиотека и профиль не трогаются */
const RESETTABLE_KEYS = [
  'theme',
  'customTheme',
  'appIcon',
  'customFont',
  'uiScale',
  'volume',
  'isMuted',
  'crossfade',
  'manualCrossfade',
  'crossfadeCurve',
  'outputDevice',
  'normalization',
  'eqEnabled',
  'eq',
  'discordRpc',
  'discordParts',
  'visualizer',
  'appBackdrop',
  'particles',
]

interface AppearanceSectionProps {
  theme?: ThemeMode
  onChangeTheme?: (theme: ThemeMode) => void
  backdrop?: AppBackdrop
  onChangeBackdrop?: (b: AppBackdrop) => void
  /* blob-url картинки фона и обложка играющего трека — для предпросмотра */
  backdropUrl?: string | null
  coverUrl?: string | null
  particles?: ParticleSettings
  onChangeParticles?: (p: ParticleSettings) => void
  tracks?: Track[]
}

export default function AppearanceSection({
  theme,
  onChangeTheme,
  backdrop,
  onChangeBackdrop,
  backdropUrl = null,
  coverUrl = null,
  particles,
  onChangeParticles,
  tracks = [],
}: AppearanceSectionProps) {
  const { t } = useI18n()
  const [tab, setTab] = useState<(typeof APPEARANCE_TABS)[number]>('general')
  const [localTheme, setLocalTheme] = useState<ThemeMode>('dark')
  const [isThemeOpen, setIsThemeOpen] = useState(false)
  const dropdownRef = useRef<HTMLDivElement>(null)
  const [customFontName, setCustomFontName] = useState<string | null>(null)
  const [isFontLoading, setIsFontLoading] = useState(false)

  useOutsideClose(dropdownRef, () => setIsThemeOpen(false))

  /* ===== Масштаб ===== */
  const [uiScale, setUiScale] = useState(UI_SCALE_DEFAULT)
  /* Значение под ползунком во время перетаскивания; применяется при отпускании,
     иначе ползунок «уезжает» из-под курсора вместе с масштабом */
  const [scaleDraft, setScaleDraft] = useState<number | null>(null)
  const [isResetOpen, setIsResetOpen] = useState(false)
  const [isResetting, setIsResetting] = useState(false)

  useEffect(() => {
    let cancelled = false
    readSettingsRaw().then((data) => {
      if (!cancelled) setUiScale(clampUiScale(data.uiScale))
    })
    return () => {
      cancelled = true
    }
  }, [])

  useEffect(() => {
    const sync = (e: Event) => { setUiScale((e as CustomEvent<number>).detail); setScaleDraft(null) }
    window.addEventListener('playly-ui-scale', sync)
    return () => window.removeEventListener('playly-ui-scale', sync)
  }, [])

  const commitScale = (value: number) => {
    const v = clampUiScale(value)
    setScaleDraft(null)
    if (v === uiScale) return
    setUiScale(v)
    void applyUiScale(v)
    writeSettingsRaw({ uiScale: v })
  }

  const shownScale = scaleDraft ?? uiScale

  const handleResetAll = async () => {
    if (isResetting) return
    setIsResetting(true)
    try {
      deactivateFont()
      await deleteFontFiles()
      await resetIcon().catch((e) => console.error('Иконка не сбросилась:', e))
      await removeSettingsKeys(RESETTABLE_KEYS)
      applyTheme('dark')
      await applyUiScale(UI_SCALE_DEFAULT)
    } finally {
      /* Проще и надёжнее перечитать всё с нуля, чем сбрасывать состояние по кусочкам */
      window.location.reload()
    }
  }

  useEffect(() => {
    if (theme !== undefined) {
      applyTheme(theme)
      return
    }
    let cancelled = false
    loadThemeSetting()
      .then((savedTheme) => {
        if (!cancelled) {
          setLocalTheme(savedTheme)
          applyTheme(savedTheme)
        }
      })
      .catch(() => {})
    return () => {
      cancelled = true
    }
  }, [theme])

  const currentTheme: ThemeMode = theme ?? localTheme

  useEffect(() => {
    if (currentTheme !== 'system') return
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return
    const media = window.matchMedia('(prefers-color-scheme: light)')
    const update = () => applyTheme('system')
    media.addEventListener('change', update)
    return () => media.removeEventListener('change', update)
  }, [currentTheme])

  const handleThemeChange = (value: ThemeMode) => {
    setLocalTheme(value)
    applyTheme(value)
    saveThemeSetting(value).catch((e) => console.error('Не удалось сохранить тему:', e))
    onChangeTheme?.(value)
  }

  /* Подхватываем сохранённый шрифт при открытии */
  useEffect(() => {
    let cancelled = false
    ;(async () => {
      const setting = await readFontSetting()
      if (!setting) return
      try {
        const fontsDir = await getFontsDir()
        const filePath = await join(fontsDir, setting.file)
        if (await exists(filePath)) {
          await activateFont(filePath)
          if (!cancelled) setCustomFontName(setting.name)
        } else {
          deactivateFont()
          await removeSettingsKeys(['customFont'])
        }
      } catch (e) {
        console.error('Не удалось загрузить сохранённый шрифт:', e)
      }
    })()
    return () => {
      cancelled = true
    }
  }, [])

  const handleUploadFont = async () => {
    if (isFontLoading) return
    setIsFontLoading(true)
    try {
      const selected = await open({
        multiple: false,
        filters: [
          { name: t('settings.appearance.fontsFilter'), extensions: anyCaseExtensions(['ttf', 'otf', 'woff', 'woff2']) },
        ],
      })
      if (!selected || Array.isArray(selected)) return
      const ext = selected.split('.').pop()?.toLowerCase() || 'ttf'
      const fileName = `custom.${ext}`
      const fontsDir = await getFontsDir()
      const targetPath = await join(fontsDir, fileName)
      const bytes = await readFile(selected)
      await writeFile(targetPath, bytes)
      await activateFont(targetPath)
      const originalName = selected.split(/[\\/]/).pop() || fileName
      setCustomFontName(originalName)
      await writeFontSetting({ file: fileName, name: originalName })
    } catch (e) {
      console.error('Ошибка установки шрифта:', e)
      alert(t('settings.appearance.fontError'))
    } finally {
      setIsFontLoading(false)
    }
  }

  const handleResetFont = async () => {
    try {
      deactivateFont()
      setCustomFontName(null)
      await writeFontSetting(null)
      await deleteFontFiles()
    } catch (e) {
      console.error('Ошибка сброса шрифта:', e)
    }
  }

  const themeLabel = (m: ThemeMode) =>
    m === 'dark'
      ? t('settings.appearance.dark')
      : m === 'light'
        ? t('settings.appearance.light')
        : t('settings.appearance.system')

  return (
    <>
      <h1 className="page-title">{t('settings.appearance.title')}</h1>
      <p className="page-subtitle">{t('settings.appearance.subtitle')}</p>
      <div className="appearance-tabs" role="tablist" aria-label={t('settings.appearance.title')}>
        {APPEARANCE_TABS.map((id) => (
          <button key={id} role="tab" aria-selected={tab === id} className="appearance-tab" onClick={() => setTab(id)}>
            {t(`appearanceTabs.${id}`)}
          </button>
        ))}
      </div>
      {tab === 'icon' && <IconEditor />}
      <div className="appearance-pane" hidden={tab !== 'general'}>
      <div className="settings-section">
        <div className="section-title">{t('settings.appearance.section')}</div>
        <div className="setting-row">
          <div className="setting-info">
            <div className="setting-name">{t('settings.appearance.theme')}</div>
            <div className="setting-desc">{t('settings.appearance.themeDesc')}</div>
          </div>
          <div className="setting-control" ref={dropdownRef}>
            <div className="dropdown">
              <button
                className={`select-btn ${isThemeOpen ? 'open' : ''}`}
                onClick={() => setIsThemeOpen((v) => !v)}
              >
                <span className="btn-label">{themeLabel(currentTheme)}</span>
                <svg data-ic="chevron-down" className="chevron" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                  <polyline points="6 9 12 15 18 9" />
                </svg>
              </button>
              {isThemeOpen && (
                <div className="dropdown-menu open">
                  {(['dark', 'light', 'system'] as ThemeMode[]).map((val) => (
                    <button
                      key={val}
                      className={`dropdown-option ${currentTheme === val ? 'active' : ''}`}
                      onClick={() => {
                        void removeSettingsKeys(['customTheme'])
                        handleThemeChange(val)
                        setIsThemeOpen(false)
                      }}
                    >
                      <span>{themeLabel(val)}</span>
                      <svg data-ic="check"
                        className="check"
                        viewBox="0 0 24 24"
                        fill="none"
                        stroke="currentColor"
                        strokeWidth="2.5"
                        strokeLinecap="round"
                        strokeLinejoin="round"
                      >
                        <polyline points="20 6 9 17 4 12" />
                      </svg>
                    </button>
                  ))}
                </div>
              )}
            </div>
          </div>
        </div>
        <div className="setting-row">
          <div className="setting-info">
            <div className="setting-name">{t('settings.appearance.font')}</div>
            <div className="setting-desc">
              {customFontName
                ? t('settings.appearance.fontCurrent', { name: customFontName })
                : t('settings.appearance.fontDesc')}
            </div>
          </div>
          <div className="setting-control">
            <div style={{ display: 'flex', gap: '8px', alignItems: 'center' }}>
              <button
                className="btn"
                onClick={handleUploadFont}
                disabled={isFontLoading}
                style={isFontLoading ? { opacity: 0.6, cursor: 'not-allowed' } : undefined}
              >
                <svg data-ic="upload" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                  <path d="M21 15v4a2 2 0 01-2 2H5a2 2 0 01-2-2v-4" />
                  <polyline points="17 8 12 3 7 8" />
                  <line x1="12" y1="3" x2="12" y2="15" />
                </svg>
                {isFontLoading ? t('common.loading') : t('settings.appearance.uploadFont')}
              </button>
              <button
                className="btn btn-ghost"
                onClick={handleResetFont}
                disabled={!customFontName || isFontLoading}
                style={!customFontName || isFontLoading ? { opacity: 0.5, cursor: 'not-allowed' } : undefined}
              >
                {t('settings.appearance.reset')}
              </button>
            </div>
          </div>
        </div>
        <div className="setting-row">
          <div className="setting-info">
            <div className="setting-name">{t('settings.appearance.scale')}</div>
            <div className="setting-desc">{t('settings.appearance.scaleDesc')}</div>
          </div>
          <div className="setting-control">
            <div className="slider-wrap scale-wrap">
              <input
                type="range"
                min={UI_SCALE_MIN}
                max={UI_SCALE_MAX}
                step={UI_SCALE_STEP}
                value={shownScale}
                style={{ '--val': `${sliderPercent(shownScale, UI_SCALE_MIN, UI_SCALE_MAX)}%` } as CSSProperties}
                onChange={(e) => setScaleDraft(Number(e.target.value))}
                onPointerUp={(e) => commitScale(Number(e.currentTarget.value))}
                onKeyUp={(e) => commitScale(Number(e.currentTarget.value))}
                onBlur={() => scaleDraft !== null && commitScale(scaleDraft)}
              />
              <span className="slider-value">{shownScale}%</span>
              <button
                className="btn btn-ghost btn-icon"
                onClick={() => commitScale(UI_SCALE_DEFAULT)}
                disabled={shownScale === UI_SCALE_DEFAULT}
                title={t('settings.appearance.scaleReset')}
              >
                <svg data-ic="reset" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                  <path d="M3 12a9 9 0 1 0 3-6.7" />
                  <polyline points="3 3 3 9 9 9" />
                </svg>
              </button>
            </div>
          </div>
        </div>
      </div>

      </div>
      <div className="appearance-pane" hidden={tab !== 'background'}>
      {backdrop && onChangeBackdrop && (
        <div className="settings-section">
          <div className="section-title">{t('settings.appearance.backdropSection')}</div>
          <BackdropSettings backdrop={backdrop} onChange={onChangeBackdrop} imageUrl={backdropUrl} coverUrl={coverUrl} />
        </div>
      )}

      {particles && onChangeParticles && (
        <ParticleSettingsSection value={particles} onChange={onChangeParticles} tracks={tracks} />
      )}

      </div>
      <div className="settings-section">
        <div className="section-title">{t('settings.appearance.resetSection')}</div>
        <div className="setting-row">
          <div className="setting-info">
            <div className="setting-name">{t('settings.appearance.resetAll')}</div>
            <div className="setting-desc">{t('settings.appearance.resetAllDesc')}</div>
          </div>
          <div className="setting-control">
            <button className="btn btn-danger" onClick={() => setIsResetOpen(true)}>
              <svg data-ic="reset" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                <path d="M3 12a9 9 0 1 0 3-6.7" />
                <polyline points="3 3 3 9 9 9" />
              </svg>
              {t('settings.appearance.resetAllBtn')}
            </button>
          </div>
        </div>
      </div>

      {createPortal(
        <div
          className={`modal-overlay ${isResetOpen ? 'open' : ''}`}
          onClick={(e) => e.target === e.currentTarget && !isResetting && setIsResetOpen(false)}
        >
          <div className="modal">
            <div className="modal-title">{t('settings.appearance.resetConfirmTitle')}</div>
            <div className="modal-text">{t('settings.appearance.resetConfirmText')}</div>
            <div className="modal-actions">
              <button className="btn" onClick={() => setIsResetOpen(false)} disabled={isResetting}>
                {t('common.cancel')}
              </button>
              <button className="btn btn-danger-solid" onClick={handleResetAll} disabled={isResetting}>
                {t('settings.appearance.resetAllBtn')}
              </button>
            </div>
          </div>
        </div>,
        document.body
      )}
    </>
  )
}