import { useEffect, useRef, useState } from 'react'
import { useI18n } from '../../../i18n'
import {
  COVER_ANGLES, COVER_GLYPHS, COVER_SWATCHES, ICON_SCALE_MAX, ICON_SCALE_MIN, coverSymbol, normalizeHex, randomCoverColor,
  type CoverArtLook, type CoverGlyph, type CoverIcon,
} from '../../../lib/coverArt'
import { drawCover } from '../../../lib/coverRender'
import './CoverGenerator.css'

/* Что выбрано в генераторе: автоматический цвет трека или свой, значок и его размер, подпись */
export interface CoverGenState {
  mode: 'auto' | 'color'
  color: string
  angle: number
  withText: boolean
  icon: CoverIcon
  scale: number
}

/** Живое превью: тот же рисунок, что уйдёт в файл, только меньше */
export function CoverGenPreview({ look, title, artist }: { look: CoverArtLook; title?: string; artist?: string }) {
  const ref = useRef<HTMLCanvasElement>(null)
  useEffect(() => {
    if (ref.current) drawCover(ref.current, look, { size: 480, title, artist })
  }, [look, title, artist])
  return <canvas ref={ref} className="cgen-preview" aria-hidden="true" />
}

/** Значок из тех же данных, что рисует холст (coverRender) — в выборе он выглядит как на обложке */
export function GlyphSvg({ glyph }: { glyph: CoverGlyph }) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      {glyph.parts.length
        ? glyph.parts.map((part, i) => <path key={i} d={part.d} fill={part.fill ? 'currentColor' : 'none'} />)
        : <path d="M5 5l14 14" opacity="0.6" />}
    </svg>
  )
}

interface CoverGeneratorProps {
  state: CoverGenState
  autoColor: string
  busy: boolean
  canReset: boolean
  onChange: (next: CoverGenState) => void
  onApply: () => void
  onCancel: () => void
  onReset: () => void
}

const DiceIcon = () => (
  <svg data-ic="dice" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
    <rect x="3" y="3" width="18" height="18" rx="4" />
    <circle cx="8.5" cy="8.5" r="1.2" fill="currentColor" /><circle cx="15.5" cy="15.5" r="1.2" fill="currentColor" />
    <circle cx="15.5" cy="8.5" r="1.2" fill="currentColor" /><circle cx="8.5" cy="15.5" r="1.2" fill="currentColor" />
  </svg>
)

/** Панель «Создать обложку»: цвет (случайный, трека или свой), значок, его размер и подпись */
export default function CoverGenerator(p: CoverGeneratorProps) {
  const { t } = useI18n()
  const { state } = p
  const set = (patch: Partial<CoverGenState>) => p.onChange({ ...state, ...patch })
  const current = state.mode === 'color' ? state.color : null
  const pick = (color: string) => set({ mode: 'color', color })
  const roll = () => set({ mode: 'color', color: randomCoverColor(), angle: COVER_ANGLES[Math.floor(Math.random() * COVER_ANGLES.length)] })
  /* Поле своего символа хранит ввод как есть, на обложку идёт очищенный (не больше двух знаков) */
  const [symbol, setSymbol] = useState(state.icon.kind === 'text' ? state.icon.text : '')
  const typeSymbol = (raw: string) => {
    setSymbol(raw)
    const text = coverSymbol(raw)
    if (text) set({ icon: { kind: 'text', text } })
  }
  const glyphOn = (id: string) => state.icon.kind === 'glyph' && state.icon.id === id
  const pct = Math.round(state.scale * 100)
  const fill = ((state.scale - ICON_SCALE_MIN) / (ICON_SCALE_MAX - ICON_SCALE_MIN)) * 100

  return (
    <div className="cgen" role="group" aria-label={t('coverGen.title')}>
      <div className="cgen-title">{t('coverGen.title')}</div>
      <div className="cgen-row">
        <button type="button" className="tem-btn cgen-dice" onClick={roll}>
          <DiceIcon />
          <span className="tem-btn-text">{t('coverGen.random')}</span>
        </button>
        <button type="button" className="tem-btn" aria-pressed={state.mode === 'auto'} onClick={() => set({ mode: 'auto' })}>
          <span className="tem-btn-text">{t('coverGen.auto')}</span>
        </button>
      </div>
      <div className="cgen-swatches">
        {COVER_SWATCHES.map((c) => (
          <button key={c} type="button" className="cgen-swatch" style={{ background: c }}
            aria-label={t('coverGen.swatch', { color: c })} aria-pressed={current === c} onClick={() => pick(c)} />
        ))}
        <label className={`cgen-swatch cgen-custom${current && !COVER_SWATCHES.includes(current) ? ' is-on' : ''}`} title={t('coverGen.custom')}>
          <input type="color" aria-label={t('coverGen.custom')} value={current ?? p.autoColor}
            onChange={(e) => { const v = normalizeHex(e.target.value); if (v) pick(v) }} />
        </label>
      </div>

      <div className="cgen-label" id="cgenIconLabel">{t('coverGen.icon')}</div>
      <div className="cgen-icons" role="group" aria-labelledby="cgenIconLabel">
        {COVER_GLYPHS.map((g) => (
          <button key={g.id} type="button" className="cgen-icon" aria-pressed={glyphOn(g.id)} title={t(`coverGen.glyphs.${g.id}`)}
            aria-label={t(`coverGen.glyphs.${g.id}`)} onClick={() => set({ icon: { kind: 'glyph', id: g.id } })}>
            <GlyphSvg glyph={g} />
          </button>
        ))}
        <input type="text" className={`cgen-icon cgen-symbol${state.icon.kind === 'text' ? ' is-on' : ''}`} value={symbol} maxLength={16}
          placeholder={t('coverGen.symbolPlaceholder')} aria-label={t('coverGen.symbol')} title={t('coverGen.symbol')}
          spellCheck={false} autoComplete="off"
          onChange={(e) => typeSymbol(e.target.value)} onFocus={() => { if (coverSymbol(symbol)) typeSymbol(symbol) }} />
      </div>
      <div className="cgen-size">
        <div className="cgen-size-head">
          <span className="cgen-label">{t('coverGen.iconSize')}</span>
          <span className="cgen-size-value">{pct}%</span>
        </div>
        <input type="range" className="tem-slider cgen-slider" min={ICON_SCALE_MIN * 100} max={ICON_SCALE_MAX * 100} step={5} value={pct}
          aria-label={t('coverGen.iconSize')} aria-valuetext={`${pct}%`} disabled={state.icon.kind === 'glyph' && state.icon.id === 'none'}
          style={{ background: `linear-gradient(to right, var(--accent) ${fill}%, var(--element-strong) ${fill}%)` }}
          onChange={(e) => set({ scale: Number(e.target.value) / 100 })} />
      </div>

      <label className="tem-switch cgen-switch">
        <span className="tem-switch-text"><span className="tem-label">{t('coverGen.withText')}</span></span>
        <span className="toggle">
          <input type="checkbox" checked={state.withText} onChange={(e) => set({ withText: e.target.checked })} />
          <span className="toggle-slider"></span>
        </span>
      </label>
      <div className="cgen-actions">
        <button type="button" className="tem-btn tem-btn-primary cgen-apply" onClick={p.onApply} disabled={p.busy}>
          <span className="tem-btn-text">{t('coverGen.apply')}</span>
        </button>
        <button type="button" className="tem-btn" onClick={p.onCancel} disabled={p.busy}>
          <span className="tem-btn-text">{t('common.cancel')}</span>
        </button>
      </div>
      <button type="button" className="cgen-reset" onClick={p.onReset} disabled={!p.canReset || p.busy}>
        {t('coverGen.reset')}
      </button>
      <div className="tem-hint">{t('coverGen.hint')}</div>
    </div>
  )
}
