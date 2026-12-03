import { invoke } from '@tauri-apps/api/core'

/*
 * Иконка приложения: стандартная, одна из готовых (те же, что в Android-версии) или своя по цветам.
 * В settings.json ключ appIcon: { preset: 'maxify' } для готовой, { background, foreground, round } для своей,
 * ключа нет — стандартная.
 */

/* ===== Своя иконка: цвет фона, цвет знака и форма ===== */

export interface IconStyle {
  background: string
  foreground: string
  round: boolean
}

export const DEFAULT_ICON: IconStyle = { background: '#171719', foreground: '#ffffff', round: false }

/* Готовые сочетания: [фон, знак] */
export const ICON_PRESETS: ReadonlyArray<readonly [string, string]> = [
  ['#000000', '#ffffff'],
  ['#ffffff', '#000000'],
  ['#242424', '#dedede'],
  ['#ededed', '#464646'],
  ['#000000', '#f49a13'],
  ['#075a37', '#ff7a08'],
  ['#11cc56', '#171719'],
  ['#332d29', '#ffddcc'],
  ['#ed2f35', '#ffd0c5'],
  ['#ff5105', '#ffffff'],
  ['#5557fc', '#f0f0f0'],
  ['#111610', '#73b67a'],
]

const isColor = (v: unknown): v is string => typeof v === 'string' && /^#[\da-f]{6}$/i.test(v)

export function normalizeIcon(raw: unknown): IconStyle {
  const r = (raw ?? {}) as Partial<IconStyle>
  return {
    background: isColor(r.background) ? r.background.toLowerCase() : DEFAULT_ICON.background,
    foreground: isColor(r.foreground) ? r.foreground.toLowerCase() : DEFAULT_ICON.foreground,
    round: r.round === true,
  }
}

export const sameIcon = (a: IconStyle, b: IconStyle) =>
  a.background.toLowerCase() === b.background.toLowerCase() &&
  a.foreground.toLowerCase() === b.foreground.toLowerCase() &&
  a.round === b.round

/* ===== Готовые иконки: ключи и названия как в Android (core/AppIcons.kt) ===== */

export const PRESET_ICONS = [
  ['maxify', 'Maxify'],
  ['spotly', 'Spotly'],
  ['coffeely', 'Coffeely'],
  ['bluetune', 'Bluetune'],
  ['nothub', 'NotHub'],
  ['forestune', 'Forestune'],
  ['darksteel', 'Darksteel'],
  ['exteraplay', 'Exteraplay'],
  ['playtochka', 'Playточка'],
  ['stream', 'Stream'],
  ['playlite', 'Playlite'],
  ['silverwave', 'Silverwave'],
  ['playddit', 'Playddit'],
  ['tiktune', 'TikTune'],
  ['teleplay', 'Teleplay'],
  ['oneplay', 'OnePlay'],
] as const

export type PresetIcon = (typeof PRESET_ICONS)[number][0]
const PRESET_KEYS: readonly string[] = PRESET_ICONS.map(([key]) => key)
export const isPresetIcon = (v: unknown): v is PresetIcon => typeof v === 'string' && PRESET_KEYS.includes(v)

/** Что выбрано: стандартная, готовая или своя по цветам */
export type AppIcon = { kind: 'standard' } | { kind: 'preset'; key: PresetIcon } | ({ kind: 'colors' } & IconStyle)

export const STANDARD_ICON: AppIcon = { kind: 'standard' }

/** Из settings.json. Неизвестная готовая иконка (например, из более новой версии) — стандартная */
export function normalizeAppIcon(raw: unknown): AppIcon {
  if (raw === null || typeof raw !== 'object') return STANDARD_ICON
  if ('preset' in raw) {
    const key = (raw as { preset?: unknown }).preset
    return isPresetIcon(key) ? { kind: 'preset', key } : STANDARD_ICON
  }
  const style = normalizeIcon(raw)
  return sameIcon(style, DEFAULT_ICON) ? STANDARD_ICON : { kind: 'colors', ...style }
}

/** Для settings.json; null — ключ удаляется (стандартная иконка) */
export function storedAppIcon(icon: AppIcon): Record<string, unknown> | null {
  if (icon.kind === 'preset') return { preset: icon.key }
  if (icon.kind === 'colors') return { background: icon.background, foreground: icon.foreground, round: icon.round }
  return null
}

export function sameAppIcon(a: AppIcon, b: AppIcon): boolean {
  if (a.kind === 'preset' && b.kind === 'preset') return a.key === b.key
  if (a.kind === 'colors' && b.kind === 'colors') return sameIcon(a, b)
  return a.kind === b.kind
}

/* ===== Отрисовка ===== */

/* Картинки в .ico ярлыка; окну достаётся 128, трею — 32 */
export const ICO_SIZES = [16, 24, 32, 48, 64, 128, 256] as const
const WINDOW_SIZE = 128
const TRAY_SIZE = 32

/** Своя иконка как SVG 128×128: плашка нужной формы и знак по центру */
export function colorIconSvg(style: IconStyle, logoPath: string, logoViewBox: string): string {
  const plate = style.round
    ? `<circle cx="64" cy="64" r="64" fill="${style.background}"/>`
    : `<rect width="128" height="128" rx="26" fill="${style.background}"/>`
  return (
    `<svg xmlns="http://www.w3.org/2000/svg" width="128" height="128" viewBox="0 0 128 128">${plate}` +
    `<svg x="13" y="19" width="102" height="90" viewBox="${logoViewBox}"><path d="${logoPath}" fill="${style.foreground}"/></svg></svg>`
  )
}

/** Тот же SVG с заданным размером: браузер растеризует вектор сразу в нём, а не сжимает готовую картинку */
export function sizedSvg(svg: string, size: number): string {
  return svg.replace(/<svg\b([^>]*)>/, (_tag, attrs: string) => {
    const rest = attrs.replace(/\s(width|height)="[^"]*"/g, '')
    return `<svg${rest} width="${size}" height="${size}">`
  })
}

/** Растеризация SVG в квадрат size×size */
export async function rasterizeSvg(svg: string, size: number) {
  const image = new Image(size, size)
  image.src = 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(sizedSvg(svg, size))
  await image.decode()
  const canvas = document.createElement('canvas')
  canvas.width = canvas.height = size
  const ctx = canvas.getContext('2d')
  if (!ctx) throw new Error('Canvas 2D недоступен')
  ctx.drawImage(image, 0, 0, size, size)
  return {
    rgba: Array.from(ctx.getImageData(0, 0, size, size).data),
    png: canvas.toDataURL('image/png').split(',')[1],
  }
}

/** Ставит иконку окнам и трею и сохраняет её файлами .ico/.png для ярлыка */
export async function applyIconSvg(svg: string) {
  const images = await Promise.all(ICO_SIZES.map((size) => rasterizeSvg(svg, size)))
  const at = (size: number) => images[ICO_SIZES.findIndex((s) => s === size)]
  await invoke('set_application_icon', {
    rgba: at(WINDOW_SIZE).rgba,
    trayRgba: at(TRAY_SIZE).rgba,
    pngs: images.map((i) => i.png),
  })
}

/** Возвращает стандартную иконку Playly */
export const resetIcon = () => invoke('reset_application_icon')

/** Ярлык на рабочем столе с последней применённой иконкой */
export const createIconShortcut = () => invoke('create_icon_shortcut')
