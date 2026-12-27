import { useEffect, useState, type CSSProperties } from 'react'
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
  readFontSetting,
  readSettingsRaw,
  removeSettingsKeys,
  sliderPercent,
  writeFontSetting,
  writeSettingsRaw,
} from './helpers'
import { useI18n } from '../../../i18n'
import IconEditor from './IconEditor'
import CardHead from './CardHead'
import { resetIcon } from '../../../lib/appIcon'
import {
  applyUiScale,
  clampUiScale,
  UI_SCALE_DEFAULT,
  UI_SCALE_MAX,
  UI_SCALE_MIN,
  UI_SCALE_STEP,
} from '../../../lib/uiScale'

/*
 * «Внешний вид»: карточки «Текст и масштаб», «Значок приложения», «Сброс».
 * Тема, фон и частицы переехали во вкладку «Темы» — отсюда на неё ведёт ссылка-карточка.
 */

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
  /* Перейти во вкладку «Темы» (там теперь тема, фон и частицы) */
  onOpenThemes?: () => void
}

export default function AppearanceSection({ onOpenThemes }: AppearanceSectionProps) {
  const { t } = useI18n()
  const [customFontName, setCustomFontName] = useState<string | null>(null)
  const [isFontLoading, setIsFontLoading] = useState(false)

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

  const resetIconSvg = (
    <svg data-ic="reset" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M3 12a9 9 0 1 0 3-6.7" />
      <polyline points="3 3 3 9 9 9" />
    </svg>
  )

  return (
    <>
      <h1 className="page-title">{t('settings.appearance.title')}</h1>
      <p className="page-subtitle">{t('settings.appearance.subtitle')}</p>

      <section className="settings-section" data-card="text">
        <CardHead title={t('settings.appearance.textSection')} desc={t('settings.appearance.textSectionDesc')} />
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
            <div className="setting-actions">
              <button type="button" className="btn" onClick={handleUploadFont} disabled={isFontLoading}>
                <svg data-ic="upload" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
                  <path d="M21 15v4a2 2 0 01-2 2H5a2 2 0 01-2-2v-4" />
                  <polyline points="17 8 12 3 7 8" />
                  <line x1="12" y1="3" x2="12" y2="15" />
                </svg>
                {isFontLoading ? t('common.loading') : t('settings.appearance.uploadFont')}
              </button>
              <button
                type="button"
                className="btn btn-ghost"
                onClick={handleResetFont}
                disabled={!customFontName || isFontLoading}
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
                aria-label={t('settings.appearance.scale')}
                style={{ '--val': `${sliderPercent(shownScale, UI_SCALE_MIN, UI_SCALE_MAX)}%` } as CSSProperties}
                onChange={(e) => setScaleDraft(Number(e.target.value))}
                onPointerUp={(e) => commitScale(Number(e.currentTarget.value))}
                onKeyUp={(e) => commitScale(Number(e.currentTarget.value))}
                onBlur={() => scaleDraft !== null && commitScale(scaleDraft)}
              />
              <span className="slider-value">{shownScale}%</span>
              <button
                type="button"
                className="btn btn-ghost btn-icon"
                onClick={() => commitScale(UI_SCALE_DEFAULT)}
                disabled={shownScale === UI_SCALE_DEFAULT}
                title={t('settings.appearance.scaleReset')}
                aria-label={t('settings.appearance.scaleReset')}
              >
                {resetIconSvg}
              </button>
            </div>
          </div>
        </div>
      </section>

      {onOpenThemes && (
        <section className="settings-section" data-card="themes-link">
          <CardHead title={t('settings.appearance.themeSection')} desc={t('settings.appearance.themeSectionDesc')} />
          <div className="setting-row">
            <div className="setting-info">
              <div className="setting-name">{t('settings.appearance.themeMoved')}</div>
              <div className="setting-desc">{t('settings.appearance.themeMovedDesc')}</div>
            </div>
            <div className="setting-control">
              <button type="button" className="btn" onClick={onOpenThemes}>
                <svg data-ic="chevron-right" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                  <polyline points="9 18 15 12 9 6" />
                </svg>
                {t('settings.appearance.openThemes')}
              </button>
            </div>
          </div>
        </section>
      )}

      <IconEditor />

      <section className="settings-section" data-card="reset">
        <CardHead title={t('settings.appearance.resetSection')} desc={t('settings.appearance.resetSectionDesc')} />
        <div className="setting-row">
          <div className="setting-info">
            <div className="setting-name">{t('settings.appearance.resetAll')}</div>
            <div className="setting-desc">{t('settings.appearance.resetAllDesc')}</div>
          </div>
          <div className="setting-control">
            <button type="button" className="btn btn-danger" onClick={() => setIsResetOpen(true)}>
              {resetIconSvg}
              {t('settings.appearance.resetAllBtn')}
            </button>
          </div>
        </div>
      </section>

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
