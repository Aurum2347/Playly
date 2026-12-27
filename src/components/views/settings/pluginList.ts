/* Список плагинов: типы и чистая функция поиска/фильтра/сортировки */

export interface PluginInfo {
  id: string
  name: string
  author: string
  version: string
  enabled: boolean
  /* Когда установлен, мс — для сортировки «Новые / Старые» */
  installedAt: number
}

export const SORTS = ['new', 'old', 'az', 'za'] as const
export const STATES = ['all', 'on', 'off'] as const
export type Sort = (typeof SORTS)[number]
export type State = (typeof STATES)[number]

export const SORT_KEYS: Record<Sort, string> = { new: 'plugins.sortNew', old: 'plugins.sortOld', az: 'plugins.sortAz', za: 'plugins.sortZa' }
export const STATE_KEYS: Record<State, string> = { all: 'plugins.stateAll', on: 'plugins.stateOn', off: 'plugins.stateOff' }

/** Поиск, фильтр по состоянию и сортировка — чистая функция, чтобы проверить её без интерфейса */
export function filterPlugins(list: PluginInfo[], query: string, state: State, sort: Sort, locale?: string): PluginInfo[] {
  const q = query.trim().toLocaleLowerCase(locale)
  const picked = list.filter(
    (p) =>
      (state === 'all' || p.enabled === (state === 'on')) &&
      (!q || `${p.name} ${p.author}`.toLocaleLowerCase(locale).includes(q))
  )
  const byName = (a: PluginInfo, b: PluginInfo) => a.name.localeCompare(b.name, locale, { sensitivity: 'base' })
  return picked.sort((a, b) =>
    sort === 'new' ? b.installedAt - a.installedAt : sort === 'old' ? a.installedAt - b.installedAt : sort === 'az' ? byName(a, b) : byName(b, a)
  )
}
