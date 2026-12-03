import { colorIconSvg, type AppIcon, type PresetIcon } from './appIcon'
import { LOGO_PATH, LOGO_VIEWBOX } from './logoPath'

/* Исходники готовых иконок (590×590, из PlaylyIcons); фильтры OnePlay и TikTune сохранены */
const files = import.meta.glob<string>('../assets/appIcons/*.svg', { eager: true, query: '?raw', import: 'default' })
const SOURCES = Object.fromEntries(
  Object.entries(files).map(([path, svg]) => [path.replace(/^.*\/(\w+)\.svg$/, '$1'), svg]),
) as Record<PresetIcon, string>

export const presetSvg = (key: PresetIcon): string => SOURCES[key]

/** SVG выбранной иконки; null — стандартная (её ставит сама система из ресурсов приложения) */
export function appIconSvg(icon: AppIcon): string | null {
  if (icon.kind === 'preset') return presetSvg(icon.key)
  if (icon.kind === 'colors') return colorIconSvg(icon, LOGO_PATH, LOGO_VIEWBOX)
  return null
}

/** Картинка для превью в настройках */
export const presetPreviewUrl = (key: PresetIcon): string =>
  'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(presetSvg(key))
