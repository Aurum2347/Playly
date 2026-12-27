import { useMemo, useState } from 'react'
import SafeImage from '../../SafeImage'
import CoverPlaceholder from '../../CoverPlaceholder'
import CoverGenerator, { CoverGenPreview, type CoverGenState } from './CoverGenerator'
import { lookFromColor, parseCoverGenPrefs, type CoverArtLook, type CoverLook } from '../../../lib/coverArt'
import { useI18n } from '../../../i18n'

interface CoverCardProps {
  cover: string | null
  animUrl: string | null
  animFile: string | null
  canBorrow: boolean
  isVideo: boolean
  isPickingCover: boolean
  isMakingGif: boolean
  onPick: () => void
  onBorrow: () => void
  onFromVideo: () => void
  onRemoveAnim: () => void
  onRemoveCover: () => void
  /* Автоматический вид обложки по текущим названию и исполнителю; подпись для созданной обложки */
  autoLook: CoverLook
  title: string
  artist: string
  isGenerating: boolean
  onGenerate: (look: CoverArtLook, withText: boolean) => Promise<boolean>
}

/* Последние выбранные в генераторе цвет, значок и размер — следующая обложка начинается с них */
const PREFS_KEY = 'playly.coverGen.last'
function initialGen(autoLook: CoverLook): CoverGenState {
  let raw: string | null = null
  try { raw = localStorage.getItem(PREFS_KEY) } catch { /* без памяти */ }
  const p = parseCoverGenPrefs(raw)
  return { mode: p.color ? 'color' : 'auto', color: p.color ?? autoLook.a, angle: p.angle, withText: true, icon: p.icon, scale: p.scale }
}
function saveGen(g: CoverGenState) {
  try {
    localStorage.setItem(PREFS_KEY, JSON.stringify({ icon: g.icon, scale: g.scale, color: g.mode === 'color' ? g.color : null, angle: g.angle }))
  } catch { /* без памяти */ }
}

/** Колонка «Обложка»: большое превью и действия с картинкой */
export default function CoverCard(p: CoverCardProps) {
  const { t } = useI18n()
  /* Открыт ли генератор и что в нём выбрано; пока открыт — в превью его рисунок */
  const [gen, setGen] = useState<CoverGenState | null>(null)
  const { autoLook } = p
  /* useMemo: новый объект на каждый рендер перерисовывал бы превью-холст */
  const look = useMemo<CoverArtLook | null>(() => {
    if (!gen) return null
    const base = gen.mode === 'auto' ? autoLook : lookFromColor(gen.color, gen.angle)
    return { ...base, icon: gen.icon, iconScale: gen.scale }
  }, [gen, autoLook])
  const change = (next: CoverGenState) => { setGen(next); saveGen(next) }
  const apply = async () => {
    if (!gen || !look) return
    if (await p.onGenerate(look, gen.withText)) setGen(null)
  }
  const reset = () => { p.onRemoveCover(); setGen(null) }
  return (
    <section className="tew-card tew-area-cover" aria-labelledby="tewCoverTitle">
      <h3 id="tewCoverTitle" className="tew-card-title">{t('views.trackEdit.coverTitle')}</h3>
      <div className="tew-cover-wrap">
        <div className="tem-cover" key={look ? 'gen' : (p.animUrl ?? p.cover) ?? 'none'}>
          {look
            ? <CoverGenPreview look={look} title={gen?.withText ? p.title : undefined} artist={gen?.withText ? p.artist : undefined} />
            : p.animUrl ? <SafeImage src={p.animUrl} alt="" /> : p.cover ? <SafeImage src={p.cover} alt="" /> : <CoverPlaceholder look={p.autoLook} />}
          {p.animFile && !look && <span className="tem-gif-badge">GIF</span>}
        </div>
        <div className="tem-cover-actions">
          <button type="button" className="tem-btn" onClick={p.onPick} disabled={p.isPickingCover}>
            <svg data-ic="image" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><rect x="3" y="3" width="18" height="18" rx="2" /><circle cx="8.5" cy="8.5" r="1.5" /><polyline points="21 15 16 10 5 21" /></svg>
            <span className="tem-btn-text">{t('views.trackEdit.chooseCover')}</span>
          </button>
          {p.canBorrow && (
            <button type="button" className="tem-btn" onClick={p.onBorrow}>
              <svg data-ic="note" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M9 18V5l12-2v13" /><circle cx="6" cy="18" r="3" /><circle cx="18" cy="16" r="3" /></svg>
              <span className="tem-btn-text">{t('coverPicker.fromTrack')}</span>
            </button>
          )}
          <button type="button" className="tem-btn" aria-expanded={!!gen} disabled={p.isGenerating}
            onClick={() => setGen(gen ? null : initialGen(autoLook))}>
            <svg data-ic="sparkles" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M12 3l1.8 4.9L19 9.7l-4.9 1.8L12 16.4l-1.8-4.9L5 9.7l5.2-1.8z" /><path d="M19 15l.8 2.2L22 18l-2.2.8L19 21l-.8-2.2L16 18l2.2-.8z" /></svg>
            <span className="tem-btn-text">{t('coverGen.open')}</span>
          </button>
          {p.isVideo && (
            <button type="button" className="tem-btn" onClick={p.onFromVideo} disabled={p.isMakingGif}>
              <svg data-ic="video" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><rect x="2" y="5" width="15" height="14" rx="2" /><polygon points="22 7 17 11 17 13 22 17 22 7" /></svg>
              <span className="tem-btn-text">{t('views.trackEdit.fromVideo')}</span>
            </button>
          )}
          {p.animFile && (
            <button type="button" className="tem-btn" onClick={p.onRemoveAnim}>
              <span className="tem-btn-text">{t('views.trackEdit.removeAnim')}</span>
            </button>
          )}
          <button type="button" className="tem-btn" onClick={p.onRemoveCover} disabled={!p.cover && !p.animFile}>
            <span className="tem-btn-text">{t('views.trackEdit.removeCover')}</span>
          </button>
        </div>
      </div>
      {gen && (
        <CoverGenerator state={gen} autoColor={p.autoLook.a} busy={p.isGenerating} canReset={!!p.cover || !!p.animFile}
          onChange={change} onApply={apply} onCancel={() => setGen(null)} onReset={reset} />
      )}
      <div className="tem-hint">{t(p.animFile ? 'views.trackEdit.animHint' : 'views.trackEdit.hint')}</div>
    </section>
  )
}
