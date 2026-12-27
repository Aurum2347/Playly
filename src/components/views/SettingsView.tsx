import { useState, type KeyboardEvent } from 'react'
import { DEBUG_DIAGNOSTICS_SCREEN, type ThemeMode } from './settings/helpers'
import { useI18n } from '../../i18n'
import type { CrossfadeCurve } from '../../lib/audioEngine'
import type { EqPreset } from '../../lib/equalizer'
import type { ProfileLooks } from '../../lib/profile'
import type { DiscordParts } from '../../lib/discord'
import type { AppBackdrop, ParticleSettings } from '../../lib/appearance'
import type { Track } from '../../App'
import AppearanceSection from './settings/AppearanceSection'
import ThemesSection from './settings/ThemesSection'
import PlaybackSection from './settings/PlaybackSection'
import LibrarySection from './settings/LibrarySection'
import SystemSection from './settings/SystemSection'
import ProfileSection from './settings/ProfileSection'
import PluginsSection from './settings/PluginsSection'
import BackupSection from './settings/BackupSection'
import AboutSection from './settings/AboutSection'
import { PALETTE_PATH, PUZZLE_PATH } from './settings/ExtensionShelf'
import LogsView from './LogsView'
import './SettingsView.css'
import './settings/SettingsExtras.css'

/*
 * Разделы настроек. 'logs' остался отдельным id (на него ведёт «Открыть журнал» из окна ошибки),
 * но своей вкладки в меню у него нет — это вкладка «Журнал» внутри «О программе».
 */
export type SettingsSection =
  | 'appearance'
  | 'themes'
  | 'playback'
  | 'library'
  | 'profile'
  | 'system'
  | 'plugins'
  | 'backup'
  | 'logs'
  | 'about'
type Section = SettingsSection

interface SettingsViewProps {
  /* Открытый раздел (управляется снаружи, чтобы можно было сразу открыть, например, «Профиль») */
  section?: SettingsSection
  onSectionChange?: (s: SettingsSection) => void
  currentNickname: string
  onSaveNickname: (nickname: string) => void
  /* Фон карточки, баннер и аватарка — для предпросмотра в разделе «Профиль» */
  profileLooks?: ProfileLooks
  theme?: ThemeMode
  onChangeTheme?: (theme: ThemeMode) => void
  crossfade?: number
  onChangeCrossfade?: (sec: number) => void
  manualCrossfade?: boolean
  onChangeManualCrossfade?: (v: boolean) => void
  crossfadeCurve?: CrossfadeCurve
  onChangeCrossfadeCurve?: (c: CrossfadeCurve) => void
  eqEnabled?: boolean
  eqPresetId?: string
  eqCustomPresets?: EqPreset[]
  onChangeEqEnabled?: (v: boolean) => void
  onChangeEqPreset?: (id: string) => void
  onSaveEqPreset?: (p: EqPreset) => void
  onDeleteEqPreset?: (id: string) => void
  onPreviewEq?: (gains: number[] | null) => void
  outputDevice?: string
  onChangeOutputDevice?: (id: string) => void
  libraryFolder?: string
  syncMode?: 'auto' | 'manual'
  isScanning?: boolean
  onSelectFolder?: () => void
  onChangeSyncMode?: (mode: 'auto' | 'manual') => void
  onRescan?: () => void
  onClearLibrary?: () => void
  onRelinkAll?: () => Promise<void>
  discordRpc?: boolean
  onChangeDiscordRpc?: (v: boolean) => void
  discordParts?: DiscordParts
  onChangeDiscordParts?: (parts: DiscordParts) => void
  getReferencedCovers?: () => Set<string>
  backdrop?: AppBackdrop
  onChangeBackdrop?: (b: AppBackdrop) => void
  backdropUrl?: string | null
  coverUrl?: string | null
  particles?: ParticleSettings
  onChangeParticles?: (p: ParticleSettings) => void
  tracks?: Track[]
}

type NavItem = { id: Section; icon: string; ic?: string }

/* Пункты меню. ic — имя для iconMotion, если своё правило анимации подходит лучше, чем nav-<id> */
const NAV: Record<Exclude<Section, 'logs'>, NavItem> = {
  appearance: {
    id: 'appearance',
    icon: 'M12 3v1m0 16v1m9-9h-1M4 12H3m15.364 6.364l-.707-.707M6.343 6.343l-.707-.707m12.728 0l-.707.707M6.343 17.657l-.707.707M16 12a4 4 0 11-8 0 4 4 0 018 0z',
  },
  themes: { id: 'themes', icon: PALETTE_PATH, ic: 'sparkles' },
  playback: {
    id: 'playback',
    icon: 'M14.752 11.168l-3.197-2.132A1 1 0 0010 9.87v4.263a1 1 0 001.555.832l3.197-2.132a1 1 0 000-1.664z M21 12a9 9 0 11-18 0 9 9 0 0118 0z',
  },
  library: {
    id: 'library',
    icon: 'M19 11H5m14 0a2 2 0 012 2v6a2 2 0 01-2 2H5a2 2 0 01-2-2v-6a2 2 0 012-2m14 0V9a2 2 0 00-2-2M5 11V9a2 2 0 012-2m0 0V5a2 2 0 012-2h6a2 2 0 012 2v2M7 7h10',
  },
  profile: {
    id: 'profile',
    icon: 'M16 7a4 4 0 11-8 0 4 4 0 018 0zM12 14a7 7 0 00-7 7h14a7 7 0 00-7-7z',
  },
  system: {
    id: 'system',
    icon: 'M3.055 11H5a2 2 0 012 2v1a2 2 0 002 2 2 2 0 012 2v2.945M8 3.935V5.5A2.5 2.5 0 0010.5 8h.5a2 2 0 012 2 2 2 0 104 0 2 2 0 012-2h1.064M15 20.488V18a2 2 0 012-2h3.064M21 12a9 9 0 11-18 0 9 9 0 0118 0z',
  },
  backup: {
    id: 'backup',
    icon: 'M4 7h16M5 7l1.5-3h11L19 7M5 7v11a2 2 0 002 2h10a2 2 0 002-2V7M12 10.5v6m-3-3l3 3 3-3',
    ic: 'download',
  },
  plugins: { id: 'plugins', icon: PUZZLE_PATH, ic: 'shape' },
  about: {
    id: 'about',
    icon: 'M13 16h-1v-4h-1m1-4h.01M21 12a9 9 0 11-18 0 9 9 0 0118 0z',
  },
}

/* Группы меню: 9 вкладок вместо 7 разрозненных + журнал ушёл внутрь «О программе» */
const NAV_GROUPS: Array<{ label: string; items: NavItem[] }> = [
  { label: 'settings.nav.main', items: [NAV.appearance, NAV.themes, NAV.playback, NAV.library] },
  { label: 'settings.nav.systemGroup', items: [NAV.profile, NAV.system, NAV.backup] },
  { label: 'settings.nav.other', items: [NAV.plugins, NAV.about] },
]

const NAV_LABEL_KEYS: Record<Section, string> = {
  appearance: 'settings.nav.appearance',
  themes: 'settings.nav.themes',
  playback: 'settings.nav.playback',
  library: 'settings.nav.library',
  profile: 'settings.nav.profile',
  system: 'settings.nav.system',
  backup: 'settings.nav.backup',
  plugins: 'settings.nav.plugins',
  logs: 'logs.nav',
  about: 'settings.nav.about',
}

/* Какой пункт меню подсвечивать: журнал живёт внутри «О программе» */
const navOwner = (s: Section): Section => (s === 'logs' ? (DEBUG_DIAGNOSTICS_SCREEN ? 'about' : 'logs') : s)

/* Стрелки вверх/вниз, Home/End — перемещение фокуса по пунктам меню */
function onNavKeyDown(e: KeyboardEvent<HTMLElement>) {
  const keys = ['ArrowDown', 'ArrowUp', 'ArrowRight', 'ArrowLeft', 'Home', 'End']
  if (!keys.includes(e.key)) return
  const items = Array.from(e.currentTarget.querySelectorAll<HTMLButtonElement>('.nav-item'))
  const i = items.indexOf(document.activeElement as HTMLButtonElement)
  if (i < 0) return
  e.preventDefault()
  const n = items.length
  const next =
    e.key === 'Home' ? 0 : e.key === 'End' ? n - 1 : e.key === 'ArrowDown' || e.key === 'ArrowRight' ? (i + 1) % n : (i - 1 + n) % n
  items[next].focus()
}

const LOGS_ITEM: NavItem = {
  id: 'logs',
  icon: 'M9 12h6m-6 4h6m2 5H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z',
}

export default function SettingsView({
  section,
  onSectionChange,
  currentNickname,
  onSaveNickname,
  profileLooks,
  theme,
  onChangeTheme,
  crossfade,
  onChangeCrossfade,
  manualCrossfade,
  onChangeManualCrossfade,
  crossfadeCurve,
  onChangeCrossfadeCurve,
  eqEnabled,
  eqPresetId,
  eqCustomPresets,
  onChangeEqEnabled,
  onChangeEqPreset,
  onSaveEqPreset,
  onDeleteEqPreset,
  onPreviewEq,
  outputDevice,
  onChangeOutputDevice,
  libraryFolder,
  syncMode,
  isScanning,
  onSelectFolder,
  onChangeSyncMode,
  onRescan,
  onClearLibrary,
  onRelinkAll,
  discordRpc,
  onChangeDiscordRpc,
  discordParts,
  onChangeDiscordParts,
  getReferencedCovers,
  backdrop,
  onChangeBackdrop,
  backdropUrl,
  coverUrl,
  particles,
  onChangeParticles,
  tracks,
}: SettingsViewProps) {
  const { t } = useI18n()
  const [localSection, setLocalSection] = useState<Section>('appearance')
  const activeSection = section ?? localSection
  const setActiveSection = (s: Section) => {
    setLocalSection(s)
    onSectionChange?.(s)
  }
  const activeNav = navOwner(activeSection)

  return (
    <div className="settings-content">

      <div className="settings-nav-sidebar">
        <nav className="settings-nav" aria-label={t('settings.nav.label')} onKeyDown={onNavKeyDown}>
          {NAV_GROUPS.map((group, gi) => (
            <div key={group.label} className="nav-group" role="group" aria-labelledby={`settings-nav-g${gi}`}>
              <div className="nav-section-label" id={`settings-nav-g${gi}`}>
                {t(group.label)}
              </div>
              {group.items.map((raw) => {
                /* Без экрана диагностики «О программе» скрыт — тогда журнал снова отдельный пункт */
                const item = raw.id === 'about' && !DEBUG_DIAGNOSTICS_SCREEN ? LOGS_ITEM : raw
                const active = activeNav === item.id
                return (
                  <button
                    key={item.id}
                    type="button"
                    className={`nav-item ${active ? 'active' : ''}`}
                    data-section={item.id}
                    aria-current={active ? 'page' : undefined}
                    title={t(NAV_LABEL_KEYS[item.id])}
                    onClick={() => setActiveSection(item.id)}
                  >
                    <svg data-ic={item.ic ?? `nav-${item.id}`}
                      viewBox="0 0 24 24"
                      fill="none"
                      stroke="currentColor"
                      strokeWidth="2"
                      strokeLinecap="round"
                      strokeLinejoin="round"
                      aria-hidden="true"
                    >
                      <path d={item.icon} />
                    </svg>
                    <span className="nav-item-label">{t(NAV_LABEL_KEYS[item.id])}</span>
                  </button>
                )
              })}
            </div>
          ))}
        </nav>
      </div>

      <div className="settings-main-content">
        <div key={activeNav} className="settings-page" data-page={activeNav}>
          {activeSection === 'appearance' && <AppearanceSection onOpenThemes={() => setActiveSection('themes')} />}
          {activeSection === 'themes' && (
            <ThemesSection
              theme={theme}
              onChangeTheme={onChangeTheme}
              backdrop={backdrop}
              onChangeBackdrop={onChangeBackdrop}
              backdropUrl={backdropUrl}
              coverUrl={coverUrl}
              particles={particles}
              onChangeParticles={onChangeParticles}
              tracks={tracks}
            />
          )}
          {activeSection === 'playback' && (
            <PlaybackSection
              crossfade={crossfade}
              onChangeCrossfade={onChangeCrossfade}
              manualCrossfade={manualCrossfade}
              onChangeManualCrossfade={onChangeManualCrossfade}
              crossfadeCurve={crossfadeCurve}
              onChangeCrossfadeCurve={onChangeCrossfadeCurve}
              eqEnabled={eqEnabled}
              eqPresetId={eqPresetId}
              eqCustomPresets={eqCustomPresets}
              onChangeEqEnabled={onChangeEqEnabled}
              onChangeEqPreset={onChangeEqPreset}
              onSaveEqPreset={onSaveEqPreset}
              onDeleteEqPreset={onDeleteEqPreset}
              onPreviewEq={onPreviewEq}
              outputDevice={outputDevice}
              onChangeOutputDevice={onChangeOutputDevice}
            />
          )}
          {activeSection === 'library' && (
            <LibrarySection
              libraryFolder={libraryFolder}
              syncMode={syncMode}
              isScanning={isScanning}
              onSelectFolder={onSelectFolder}
              onChangeSyncMode={onChangeSyncMode}
              onRescan={onRescan}
              onClearLibrary={onClearLibrary}
              onRelinkAll={onRelinkAll}
            />
          )}
          {activeSection === 'system' && (
            <SystemSection
              discordRpc={discordRpc}
              onChangeDiscordRpc={onChangeDiscordRpc}
              discordParts={discordParts}
              onChangeDiscordParts={onChangeDiscordParts}
              getReferencedCovers={getReferencedCovers}
            />
          )}
          {activeSection === 'profile' && (
            <ProfileSection currentNickname={currentNickname} onSaveNickname={onSaveNickname} looks={profileLooks} />
          )}
          {activeSection === 'plugins' && <PluginsSection />}
          {activeSection === 'backup' && <BackupSection />}
          {(activeSection === 'about' || activeSection === 'logs') &&
            (DEBUG_DIAGNOSTICS_SCREEN ? (
              <AboutPage tab={activeSection} onTab={setActiveSection} />
            ) : (
              <LogsView />
            ))}
        </div>
      </div>
    </div>
  )
}

/* «О программе» и «Журнал» — две вкладки одной страницы; id раздела 'logs' сохранён */
function AboutPage({ tab, onTab }: { tab: 'about' | 'logs'; onTab: (s: Section) => void }) {
  const { t } = useI18n()
  const tabs: Array<{ id: 'about' | 'logs'; label: string }> = [
    { id: 'about', label: t('settings.nav.about') },
    { id: 'logs', label: t('logs.nav') },
  ]
  return (
    <>
      <div className="appearance-tabs about-tabs" role="tablist" aria-label={t('settings.nav.about')}>
        {tabs.map((x) => (
          <button
            key={x.id}
            type="button"
            role="tab"
            id={`about-tab-${x.id}`}
            className="appearance-tab"
            aria-selected={tab === x.id}
            aria-controls="about-tabpanel"
            tabIndex={tab === x.id ? 0 : -1}
            onClick={() => onTab(x.id)}
            onKeyDown={(e) => {
              if (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight') return
              e.preventDefault()
              const other = x.id === 'about' ? 'logs' : 'about'
              onTab(other)
              document.getElementById(`about-tab-${other}`)?.focus()
            }}
          >
            {x.label}
          </button>
        ))}
      </div>
      <div id="about-tabpanel" role="tabpanel" aria-labelledby={`about-tab-${tab}`}>
        {tab === 'about' ? <AboutSection /> : <LogsView />}
      </div>
    </>
  )
}
