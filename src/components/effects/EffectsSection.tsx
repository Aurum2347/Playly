/*
 * Раздел «Изменить трек › Эффекты». Черновик звучит сразу (предпросмотр поверх сохранённых
 * эффектов трека), «Применить к треку» запоминает его — дальше эффекты включаются сами,
 * когда трек играет. Ушли без применения — звучит снова сохранённое.
 */
import { useEffect, useState } from 'react'
import { useI18n } from '../../i18n'
import { useTrackClock } from '../../lib/lyricsClock'
import { playback } from '../../lib/playbackClock'
import { type EffectsSettings, defaultEffects, isActive, sameEffects } from '../../lib/effects/model'
import {
  loadEffectsStore, setPreviewEffects, setTrackEffects, storedEffects, useEffectsRevision, userPresets,
} from '../../lib/effects/store'
import { LyricsTransport } from '../LyricsSync'
import EffectsControls from './EffectsControls'
import EffectsExport from './EffectsExport'
import EffectsPresets from './EffectsPresets'
import { effectsLabel } from './labels'
import './EffectsSection.css'

export interface EffectsSectionProps {
  trackId: number
  path: string
  title: string
  onBack: () => void
  /* Есть несохранённые изменения — TrackEditModal спросит перед закрытием */
  onDirtyChange?: (dirty: boolean) => void
}

export default function EffectsSection({ trackId, path, title, onBack, onDirtyChange }: EffectsSectionProps) {
  const { t } = useI18n()
  useEffectsRevision()
  const [draft, setDraft] = useState<EffectsSettings | null>(null)
  const [applied, setApplied] = useState(false)
  const clock = useTrackClock(path, true)
  const stored = storedEffects(trackId)

  /* Черновик — с сохранённых эффектов трека (хранилище могло ещё не загрузиться) */
  useEffect(() => {
    let alive = true
    void loadEffectsStore().then(() => {
      if (alive) setDraft(storedEffects(trackId) ?? defaultEffects())
    })
    return () => { alive = false }
  }, [trackId])

  /* Предпросмотр: пока раздел открыт, у трека звучит черновик */
  useEffect(() => {
    if (draft) setPreviewEffects(trackId, draft)
  }, [trackId, draft])
  useEffect(() => () => setPreviewEffects(trackId, undefined), [trackId])

  const dirty = !!draft && !sameEffects(draft, stored)
  useEffect(() => { onDirtyChange?.(dirty) }, [dirty, onDirtyChange])
  useEffect(() => () => onDirtyChange?.(false), [onDirtyChange])

  const change = (next: EffectsSettings) => { setDraft(next); setApplied(false) }
  const apply = () => {
    if (!draft) return
    setTrackEffects(trackId, draft)
    setApplied(true)
  }
  const label = draft ? effectsLabel(draft, t, userPresets()) : ''
  const off = clock.pos === null

  return (
    <div className="fx-section" aria-busy={!draft}>
      <header className="fx-top">
        <button type="button" className="btn fx-back" onClick={onBack}>
          <svg data-ic="chevron-left" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="m15 6-6 6 6 6" /></svg>
          {t('effects.back')}
        </button>
        <div className="fx-top-title">
          <span>{t('effects.title')}</span>
          <small dir="auto">{isActive(draft) ? label : t('effects.card.none')}</small>
        </div>
        <button type="button" className="btn" disabled={!draft || !isActive(draft)} onClick={() => change(defaultEffects())}>
          {t('effects.resetAll')}
        </button>
        <button type="button" className="btn btn-primary fx-apply" disabled={!dirty} onClick={apply}>
          {t('effects.apply')}
        </button>
      </header>

      <div className="fx-status" role="status">
        {dirty ? t('effects.dirty') : applied ? t('effects.applied') : ''}
      </div>

      {off ? (
        <div className="lyrics-notice fx-notice">
          <span>{t('effects.notPlaying')}</span>
          {playback.canPlayFile() && (
            <button type="button" className="btn" onClick={() => playback.playFile(path)}>{t('effects.playThis')}</button>
          )}
        </div>
      ) : (
        <div className="fx-transport">
          <LyricsTransport clock={clock} />
          <span className="tem-hint">{t('effects.live')}</span>
        </div>
      )}

      {draft && (
        <>
          <EffectsPresets fx={draft} onApply={change} />
          <EffectsControls fx={draft} onChange={change} />
          <EffectsExport trackId={trackId} path={path} title={title} fx={draft} label={label} />
        </>
      )}
    </div>
  )
}
