import { useEffect, useState } from 'react'
import { applyTheme, loadThemeSetting, removeSettingsKeys, saveThemeSetting, type ThemeMode } from './helpers'
import { useI18n } from '../../../i18n'
import type { Track } from '../../../App'
import type { AppBackdrop, ParticleSettings } from '../../../lib/appearance'
import BackdropSettings from './BackdropSettings'
import ParticleSettingsSection from './ParticleSettingsSection'
import {
  FolderIcon,
  PALETTE_PATH,
  PlusIcon,
  ReloadIcon,
  ShelfActions,
  ShelfEmpty,
  SoonBadge,
} from './ExtensionShelf'
import { openAppFolder, useShelfHint } from './shelf'

/*
 * ===== Задел под свои темы (пока только комментарий, кода нет) =====
 * Тема — папка в appData/playly/themes/<id>/:
 *   theme.json — { id, name, author, version, description?, base: 'dark' | 'light',
 *                  preview?: 'preview.png', vars?: { '--accent': '#1db954', ... } }
 *   theme.css  — любые правила поверх встроенной темы (подключается последним <style>)
 *   ассеты     — шрифты и картинки рядом, пути в theme.css относительные
 * Список читается при открытии вкладки и по кнопке «Перезагрузить список тем»;
 * выбранная тема хранится в settings.json (ключ customTheme — его уже чистит выбор встроенной).
 */

const BUILT_IN: ThemeMode[] = ['dark', 'light', 'system']

interface ThemesSectionProps {
  theme?: ThemeMode
  onChangeTheme?: (theme: ThemeMode) => void
  backdrop?: AppBackdrop
  onChangeBackdrop?: (b: AppBackdrop) => void
  backdropUrl?: string | null
  coverUrl?: string | null
  particles?: ParticleSettings
  onChangeParticles?: (p: ParticleSettings) => void
  tracks?: Track[]
}

export default function ThemesSection({
  theme,
  onChangeTheme,
  backdrop,
  onChangeBackdrop,
  backdropUrl = null,
  coverUrl = null,
  particles,
  onChangeParticles,
  tracks = [],
}: ThemesSectionProps) {
  const { t } = useI18n()
  const [localTheme, setLocalTheme] = useState<ThemeMode>('dark')
  const [hint, showHint] = useShelfHint()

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
    void removeSettingsKeys(['customTheme'])
    setLocalTheme(value)
    applyTheme(value)
    saveThemeSetting(value).catch((e) => console.error('Не удалось сохранить тему:', e))
    onChangeTheme?.(value)
  }

  const openFolder = () => {
    openAppFolder('themes').catch((e) => {
      console.error('Не удалось открыть папку тем:', e)
      showHint(t('themes.folderError'), true)
    })
  }
  const soon = () => showHint(t('themes.soonHint'))

  return (
    <>
      <h1 className="page-title">{t('themes.title')}</h1>
      <p className="page-subtitle">{t('themes.subtitle')}</p>

      <section className="settings-section">
        <div className="section-head">
          <div className="section-title">{t('themes.builtinSection')}</div>
          <p className="section-desc">{t('themes.builtinDesc')}</p>
        </div>
        <div className="theme-tiles" role="radiogroup" aria-label={t('settings.appearance.theme')}>
          {BUILT_IN.map((mode) => (
            <label key={mode} className={`theme-tile ${currentTheme === mode ? 'active' : ''}`}>
              <input
                type="radio"
                name="playly-builtin-theme"
                value={mode}
                checked={currentTheme === mode}
                onChange={() => handleThemeChange(mode)}
              />
              <span className="theme-tile-preview" data-preview={mode} aria-hidden="true">
                <i className="tp-side" />
                <i className="tp-line" />
                <i className="tp-line short" />
                <i className="tp-bar" />
              </span>
              <span className="theme-tile-name">{t(`settings.appearance.${mode}`)}</span>
              <span className="theme-tile-desc">{t(`themes.${mode}Desc`)}</span>
            </label>
          ))}
        </div>
      </section>

      {backdrop && onChangeBackdrop && (
        <section className="settings-section">
          <div className="section-head">
            <div className="section-title">{t('settings.appearance.backdropSection')}</div>
            <p className="section-desc">{t('themes.backdropDesc')}</p>
          </div>
          <BackdropSettings backdrop={backdrop} onChange={onChangeBackdrop} imageUrl={backdropUrl} coverUrl={coverUrl} />
        </section>
      )}

      {particles && onChangeParticles && (
        <ParticleSettingsSection value={particles} onChange={onChangeParticles} tracks={tracks} />
      )}

      <section className="settings-section">
        <div className="section-head">
          <div className="section-head-row">
            <div className="section-title">{t('themes.customSection')}</div>
            <SoonBadge label={t('themes.soon')} />
          </div>
          <p className="section-desc">{t('themes.customDesc')}</p>
        </div>
        <ShelfEmpty
          icon={
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <path d={PALETTE_PATH} />
            </svg>
          }
          title={t('themes.emptyTitle')}
          text={t('themes.emptyText')}
        >
          <ShelfActions
            hint={hint}
            actions={[
              { id: 'open', label: t('themes.openFolder'), icon: <FolderIcon />, onClick: openFolder, primary: true },
              { id: 'create', label: t('themes.create'), icon: <PlusIcon />, onClick: soon },
              { id: 'reload', label: t('themes.reload'), icon: <ReloadIcon />, onClick: soon },
            ]}
          />
        </ShelfEmpty>
      </section>
    </>
  )
}
