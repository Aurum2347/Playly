import { useEffect, useState } from 'react'
import { createPortal } from 'react-dom'
import { useI18n } from '../i18n'
import DiceIcon from './DiceIcon'
import GreetingNick from './GreetingNick'
import { RangeField } from './ProfileLookEditor'
import { randomGradient } from '../lib/gradients'
import { notifyProfileUpdated, patchProfileFile } from '../lib/profile'
import {
  GREETING_MAX_STOPS,
  GREETING_MIN_STOPS,
  GREETING_PRESETS,
  weakThemes,
  type GreetingGradient,
} from '../lib/greetingGradient'
import './views/HomeView.css'
import './PlaylistBanner.css'
import './ProfileLookEditor.css'
import './GreetingGradientEditor.css'

interface GreetingGradientEditorProps {
  open: boolean
  /* Сохранённый градиент; null — стандартный вид */
  value: GreetingGradient | null
  nickname: string
  onClose: () => void
}

/* С чего начинается правка стандартного вида: те же цвета, что в HomeView.css (с цветом текста темы) */
function defaultStart(): GreetingGradient {
  const light = document.documentElement.dataset.theme === 'light'
  return light
    ? { stops: ['#17171a', '#5b5bd6', '#8a4fd6'], angle: 120, shimmer: false }
    : { stops: ['#f0f0f0', '#a0a0ff', '#c8a0ff'], angle: 120, shimmer: false }
}

const sameStops = (a: string[], b: string[]) => a.length === b.length && a.every((c, i) => c === b[i])

/** Окно «Градиент приветствия»: цвета ника в «Добрый вечер, …» на главной */
export default function GreetingGradientEditor({ open, value, nickname, onClose }: GreetingGradientEditorProps) {
  const { t } = useI18n()
  const [draft, setDraft] = useState<GreetingGradient | null>(value)
  const [wasOpen, setWasOpen] = useState(false)
  const [saving, setSaving] = useState(false)

  /* Каждое открытие начинается с сохранённого значения */
  if (open !== wasOpen) {
    setWasOpen(open)
    if (open) setDraft(value)
  }

  useEffect(() => {
    if (!open) return
    const onKey = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return
      e.stopPropagation()
      onClose()
    }
    window.addEventListener('keydown', onKey, true)
    return () => window.removeEventListener('keydown', onKey, true)
  }, [open, onClose])

  if (!open) return null

  const edit = draft ?? defaultStart()
  const patch = (p: Partial<GreetingGradient>) => setDraft({ ...edit, ...p })
  const setStop = (i: number, color: string) => patch({ stops: edit.stops.map((c, j) => (j === i ? color : c)) })
  const removeStop = (i: number) => patch({ stops: edit.stops.filter((_, j) => j !== i) })
  const addStop = () => patch({ stops: [...edit.stops, edit.stops[edit.stops.length - 1]] })
  const randomize = () => {
    const g = randomGradient()
    patch({ stops: [g.from, g.to], angle: g.angle })
  }

  const weak = draft ? weakThemes(draft) : []
  const weakKey = weak.length === 2 ? 'greetingWeakBoth' : weak[0] === 'light' ? 'greetingWeakLight' : 'greetingWeakDark'

  const handleSave = async () => {
    if (saving) return
    setSaving(true)
    try {
      await patchProfileFile({ greeting: draft })
      notifyProfileUpdated()
      onClose()
    } catch (e) {
      console.error('Не удалось сохранить градиент приветствия:', e)
    } finally {
      setSaving(false)
    }
  }

  const hour = new Date().getHours()
  const greetKey = hour >= 5 && hour < 12 ? 'morning' : hour < 18 && hour >= 12 ? 'afternoon' : hour >= 18 && hour < 23 ? 'evening' : 'night'

  return createPortal(
    <div className="frame-modal-overlay" onMouseDown={(e) => e.target === e.currentTarget && onClose()}>
      <div className="frame-modal greet-editor">
        <div className="frame-modal-head">
          <div className="frame-modal-title">{t('profileLook.greetingTitle')}</div>
          <div className="frame-modal-sub">{t('profileLook.greetingSub')}</div>
        </div>

        <div className="greet-editor-stage">
          <div className="home-greeting">
            <div className="home-greeting-sub">{t(`views.home.${greetKey}`)}</div>
            <h1 className="home-greeting-title">
              <GreetingNick nickname={nickname || 'Playly'} gradient={draft} />
            </h1>
          </div>
        </div>
        {!nickname && <div className="frame-modal-sub look-editor-hint">{t('profileLook.greetingNoNick')}</div>}
        {!draft && <div className="frame-modal-sub look-editor-hint">{t('profileLook.greetingDefault')}</div>}
        {weak.length > 0 && <div className="greet-editor-warn" role="status">{t(`profileLook.${weakKey}`)}</div>}

        <div className="banner-editor-grid">
          <div className="banner-editor-field full">
            <div className="banner-editor-label"><span>{t('profileLook.greetingPresets')}</span></div>
            <div className="greet-editor-presets">
              {GREETING_PRESETS.map((p) => (
                <button
                  key={p.id}
                  className={`greet-preset ${draft && sameStops(draft.stops, p.stops) ? 'active' : ''}`}
                  onClick={() => patch({ stops: p.stops, angle: p.angle })}
                  title={t(`profileLook.greetingPreset_${p.id}`)}
                >
                  <span className="greet-preset-swatch" style={{ background: `linear-gradient(${p.angle}deg, ${p.stops.join(', ')})` }} />
                  <span className="greet-preset-name">{t(`profileLook.greetingPreset_${p.id}`)}</span>
                </button>
              ))}
            </div>
          </div>

          <div className="banner-editor-field full">
            <div className="banner-editor-label"><span>{t('profileLook.greetingColors')}</span></div>
            <div className="look-editor-gradient">
              {edit.stops.map((color, i) => (
                <span key={i} className="greet-stop">
                  <label className="look-editor-color" title={t('profileLook.greetingColor', { n: i + 1 })}>
                    <span className="look-editor-swatch" style={{ background: color }}>
                      <input type="color" value={color} aria-label={t('profileLook.greetingColor', { n: i + 1 })} onChange={(e) => setStop(i, e.target.value)} />
                    </span>
                  </label>
                  {edit.stops.length > GREETING_MIN_STOPS && (
                    <button className="greet-stop-remove" onClick={() => removeStop(i)} title={t('profileLook.greetingRemove')} aria-label={t('profileLook.greetingRemove')}>×</button>
                  )}
                </span>
              ))}
              {edit.stops.length < GREETING_MAX_STOPS && (
                <button className="greet-stop-add" onClick={addStop} title={t('profileLook.greetingAdd')} aria-label={t('profileLook.greetingAdd')}>+</button>
              )}
              <button className="btn look-editor-random" onClick={randomize} title={t('look.randomDesc')}>
                <DiceIcon />
                {t('look.random')}
              </button>
            </div>
          </div>

          <div className="banner-editor-field full look-editor-angle">
            <RangeField label={t('look.angle')} value={edit.angle} display={`${edit.angle}°`} min={0} max={360} onChange={(angle) => patch({ angle })} />
          </div>

          <div className="banner-editor-field full greet-editor-shimmer">
            <div className="greet-editor-shimmer-text">
              <span className="greet-editor-shimmer-name">{t('profileLook.greetingShimmer')}</span>
              <span className="greet-editor-shimmer-desc">{t('profileLook.greetingShimmerDesc')}</span>
            </div>
            <label className="toggle">
              <input type="checkbox" checked={edit.shimmer} onChange={(e) => patch({ shimmer: e.target.checked })} />
              <span className="toggle-slider"></span>
            </label>
          </div>
        </div>

        <div className="frame-modal-actions">
          <button className="btn btn-ghost greet-editor-reset" onClick={() => setDraft(null)} disabled={!draft} title={t('profileLook.greetingResetDesc')}>
            {t('profileLook.greetingReset')}
          </button>
          <button className="btn" onClick={onClose}>{t('common.cancel')}</button>
          <button className="btn btn-primary" onClick={handleSave} disabled={saving}>{t('common.save')}</button>
        </div>
      </div>
    </div>,
    document.body
  )
}
