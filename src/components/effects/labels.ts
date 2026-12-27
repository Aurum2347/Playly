/* Подписи эффектов: «Slowed + Reverb» для карточки и имени файла, значения ползунков */
import { type EffectsSettings, type ParamSpec, type UserPreset, activeIds, matchPreset } from '../../lib/effects/model'

type T = (key: string, vars?: Record<string, unknown>) => string

/** Название набора эффектов: пресет, если совпадает, иначе включённые эффекты через «+» */
export function effectsLabel(fx: EffectsSettings | null | undefined, t: T, presets: UserPreset[]): string {
  if (!fx) return ''
  const m = matchPreset(fx, presets)
  if (m?.user) {
    const p = presets.find((x) => x.id === m.user)
    if (p) return p.name
  }
  if (m?.builtin) return t(`effects.preset.${m.builtin}`)
  const parts = activeIds(fx).map((id) =>
    id === 'speed' ? t(fx.speed.rate < 1 ? 'effects.short.slowed' : 'effects.short.spedUp') : t(`effects.short.${id}`),
  )
  return parts.length > 3 ? `${parts.slice(0, 3).join(' + ')} + …` : parts.join(' + ')
}

/** Значение параметра для подписи у ползунка */
export function formatParam(spec: ParamSpec, v: number, t: T): string {
  switch (spec.unit) {
    case 'x': return `${v.toFixed(2)}×`
    case '%': return `${Math.round(v * 100)}%`
    case 'db': return `${v > 0 ? '+' : v < 0 ? '−' : ''}${Math.abs(v).toFixed(1)} ${t('effects.units.db')}`
    case 's': return `${v.toFixed(1)} ${t('effects.units.s')}`
    case 'ms': return `${Math.round(v * 1000)} ${t('effects.units.ms')}`
    case 'hz': return `${v.toFixed(2)} ${t('effects.units.hz')}`
  }
}

/** Заливка ползунка до текущего значения, как у ползунка скорости */
export function sliderFill(spec: ParamSpec, v: number): string {
  const pct = ((v - spec.min) / (spec.max - spec.min)) * 100
  return `linear-gradient(to right, var(--accent) ${pct}%, var(--element-strong) ${pct}%)`
}
