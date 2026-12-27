import { useMemo, useState } from 'react'
import { useI18n } from '../../../i18n'
import {
  FolderIcon,
  PUZZLE_PATH,
  PlusIcon,
  ReloadIcon,
  ShelfActions,
  ShelfEmpty,
  SoonBadge,
} from './ExtensionShelf'
import { openAppFolder, useShelfHint } from './shelf'
import { SORTS, SORT_KEYS, STATES, STATE_KEYS, filterPlugins, type PluginInfo, type Sort, type State } from './pluginList'

/*
 * ===== Задел под плагины =====
 * Плагин — папка в appData/playly/plugins/<id>/ с plugin.json
 * ({ id, name, author, version, description?, main: 'index.js', permissions: [...] }).
 * Пока загрузчика нет: список пуст, фильтры и поиск уже работают на нём.
 * Плагины и их настройки войдут в «Резервную копию».
 */

export default function PluginsSection() {
  const { t, locale } = useI18n()
  const [hint, showHint] = useShelfHint()
  const [query, setQuery] = useState('')
  const [sort, setSort] = useState<Sort>('new')
  const [state, setState] = useState<State>('all')
  /* Загрузчика ещё нет — список всегда пуст */
  const plugins: PluginInfo[] = useMemo(() => [], [])
  const shown = useMemo(() => filterPlugins(plugins, query, state, sort, locale), [plugins, query, state, sort, locale])

  const openFolder = () => {
    openAppFolder('plugins').catch((e) => {
      console.error('Не удалось открыть папку плагинов:', e)
      showHint(t('plugins.folderError'), true)
    })
  }
  const soon = () => showHint(t('plugins.soonHint'))
  const puzzle = (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <path d={PUZZLE_PATH} />
    </svg>
  )

  return (
    <>
      <h1 className="page-title">{t('plugins.title')}</h1>
      <p className="page-subtitle">{t('plugins.subtitle')}</p>

      <section className="settings-section">
        <div className="section-head">
          <div className="section-head-row">
            <div className="section-title">{t('plugins.listSection')}</div>
            <SoonBadge label={t('plugins.soon')} />
          </div>
          <p className="section-desc">{t('plugins.listDesc')}</p>
        </div>

        <div className="plugins-toolbar">
          <label className="plugins-search">
            <svg data-ic="search" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
              <circle cx="11" cy="11" r="7" />
              <path d="M21 21l-4.35-4.35" />
            </svg>
            <input
              type="search"
              className="input-field"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder={t('plugins.search')}
              aria-label={t('plugins.search')}
            />
          </label>
          <div className="plugins-filter">
            <span className="plugins-filter-label" id="plugins-sort-label">{t('plugins.sortLabel')}</span>
            <div className="player-segmented" role="group" aria-labelledby="plugins-sort-label">
              {SORTS.map((s) => (
                <button key={s} type="button" aria-pressed={sort === s} onClick={() => setSort(s)}>
                  {t(SORT_KEYS[s])}
                </button>
              ))}
            </div>
          </div>
          <div className="plugins-filter">
            <span className="plugins-filter-label" id="plugins-state-label">{t('plugins.stateLabel')}</span>
            <div className="player-segmented" role="group" aria-labelledby="plugins-state-label">
              {STATES.map((s) => (
                <button key={s} type="button" aria-pressed={state === s} onClick={() => setState(s)}>
                  {t(STATE_KEYS[s])}
                </button>
              ))}
            </div>
          </div>
        </div>

        {shown.length > 0 ? (
          <ul className="plugins-list">
            {shown.map((p) => (
              <li key={p.id} className="setting-row">
                <div className="setting-info">
                  <div className="setting-name">{p.name}</div>
                  <div className="setting-desc">{`${p.author} · ${p.version}`}</div>
                </div>
              </li>
            ))}
          </ul>
        ) : (
          <ShelfEmpty
            icon={puzzle}
            title={plugins.length ? t('plugins.noMatches') : t('plugins.emptyTitle')}
            text={t('plugins.emptyText')}
          >
            <ShelfActions
              hint={hint}
              actions={[
                { id: 'open', label: t('plugins.openFolder'), icon: <FolderIcon />, onClick: openFolder, primary: true },
                { id: 'install', label: t('plugins.install'), icon: <PlusIcon />, onClick: soon },
                { id: 'reload', label: t('plugins.reload'), icon: <ReloadIcon />, onClick: soon },
              ]}
            />
          </ShelfEmpty>
        )}
        <p className="plugins-note">{t('plugins.backupNote')}</p>
      </section>
    </>
  )
}
