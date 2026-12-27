/*
 * Плитка «Эффекты» в карточке «Дополнительно» окна «Изменить трек».
 * Показывает, что включено у трека, открывает раздел эффектов и сбрасывает их одним нажатием.
 */
import { useEffect } from 'react'
import { useI18n } from '../../i18n'
import { isActive } from '../../lib/effects/model'
import { loadEffectsStore, setTrackEffects, storedEffects, useEffectsRevision, userPresets, versionInfo } from '../../lib/effects/store'
import { effectsLabel } from './labels'
import './EffectsSection.css'

export interface EffectsCardProps {
  trackId: number
  path: string
  /* Открыть раздел «Эффекты» внутри «Изменить трек» */
  onOpen: () => void
}

export default function EffectsCard({ trackId, onOpen }: EffectsCardProps) {
  const { t } = useI18n()
  useEffectsRevision()
  useEffect(() => { void loadEffectsStore() }, [])
  const fx = storedEffects(trackId)
  const on = isActive(fx)
  const version = versionInfo(trackId)
  const sub = on
    ? effectsLabel(fx, t, userPresets())
    : version
      ? t('effects.card.version', { label: version.label })
      : t('effects.card.none')

  return (
    <div className={`tem-tile tem-tile-eq fx-card ${on ? 'is-custom' : ''}`} data-effects={on ? 'on' : 'off'}>
      <button type="button" className="tem-tile-main" onClick={onOpen}>
        <span className="tem-tile-icon" aria-hidden="true">
          <svg data-ic="effects" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
            <path d="M3 12h2l2-6 3 12 3-9 2 5 2-2h4" />
          </svg>
        </span>
        <span className="tem-tile-text">
          <span className="tem-tile-title">
            {t('effects.card.title')}
            {on && <span className="tem-tile-dot" aria-hidden="true" />}
          </span>
          <span className="tem-tile-sub fx-card-sub" dir="auto">{sub}</span>
        </span>
        {!on && (
          <svg data-ic="chevron-right" className="tem-tile-arrow" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true"><path d="m9 6 6 6-6 6" /></svg>
        )}
      </button>
      {on && (
        <button type="button" className="tem-tile-reset" onClick={() => setTrackEffects(trackId, null)}>
          {t('effects.card.reset')}
        </button>
      )}
    </div>
  )
}
