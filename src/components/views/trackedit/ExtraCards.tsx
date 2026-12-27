import { forwardRef, useEffect, useState, type ReactNode } from 'react'
import { useI18n } from '../../../i18n'
import { invoke } from '@tauri-apps/api/core'
import { lrcPathFor, onLyricsUpdated } from '../../../lib/lyrics'
import { marked, parseDraft, worded } from '../../../lib/lyricsDraft'

/* Сводка по тексту: нет / обычный / размечен весь / размечен частично (null — ещё читаем).
   Считается как в редакторе: строки с текстом, у строки с несколькими метками — одна. */
type Summary = { kind: 'none' } | { kind: 'plain' | 'synced'; n: number } | { kind: 'partial'; n: number; total: number }

function useLyricsSummary(path: string, version: number): Summary | null {
  const [state, setState] = useState<{ key: string; value: Summary } | null>(null)
  const [bump, setBump] = useState(0)
  const key = `${path}|${version}|${bump}`
  useEffect(() => onLyricsUpdated((p) => { if (p === path) setBump((b) => b + 1) }), [path])
  useEffect(() => {
    let alive = true
    invoke<string | null>('get_track_lyrics', { path, lrcPath: lrcPathFor(path) })
      .catch(() => null)
      .then((raw) => {
        if (!alive) return
        const lines = raw ? parseDraft(raw).lines : []
        const total = worded(lines)
        const done = marked(lines)
        const value: Summary = total === 0
          ? { kind: 'none' }
          : done === 0
            ? { kind: 'plain', n: total }
            : done === total ? { kind: 'synced', n: total } : { kind: 'partial', n: done, total }
        setState({ key, value })
      })
    return () => { alive = false }
  }, [path, key])
  return state?.key === key ? state.value : null
}

interface ExtraCardsProps {
  path: string
  /* Растёт после сохранения текста — сводка перечитывается */
  lyricsVersion: number
  onOpenLyrics: () => void
  eqCustom: boolean
  onOpenEq: () => void
  onResetEq: () => void
  /* Карточка эффектов (компонент агента effects); может ничего не рисовать */
  effects?: ReactNode
}

/** «Дополнительно»: карточка текста песни (переход в раздел редактора) и эквалайзер трека */
const ExtraCards = forwardRef<HTMLButtonElement, ExtraCardsProps>(function ExtraCards(p, lyricsRef) {
  const { t } = useI18n()
  const sum = useLyricsSummary(p.path, p.lyricsVersion)
  const status = !sum
    ? t('views.trackEdit.lyricsHint')
    : sum.kind === 'none'
      ? t('views.trackEdit.noLyrics')
      : sum.kind === 'partial'
        ? t('lyricsEditor.progress', { n: sum.n, total: sum.total })
        : t(sum.kind === 'synced' ? 'views.trackEdit.lyricsSynced' : 'views.trackEdit.lyricsPlain', { n: sum.n, count: sum.n })
  return (
    <section className="tew-card tew-area-extra" aria-labelledby="tewExtraTitle">
      <h3 id="tewExtraTitle" className="tew-card-title">{t('views.trackEdit.extraTitle')}</h3>
      <div className="tew-tiles">
        <button ref={lyricsRef} type="button" className="tem-tile tew-lyrics-card" data-lyrics={sum?.kind ?? 'loading'} onClick={p.onOpenLyrics}>
          <span className="tem-tile-icon" aria-hidden="true">
            <svg data-ic="lyrics" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round"><path d="M4 6h16M4 12h10M4 18h7" /><path d="M17 14v6" /><circle cx="15.5" cy="20" r="1.5" /><path d="M17 14l3 -1" /></svg>
          </span>
          <span className="tem-tile-text">
            <span className="tem-tile-title">
              {t('views.trackEdit.lyricsEdit')}
              {(sum?.kind === 'synced' || sum?.kind === 'partial') && <span className="tem-tile-dot" aria-hidden="true" />}
            </span>
            <span className="tem-tile-sub tew-lyrics-status">{status}</span>
            <span className="tew-lyrics-open">{t('views.trackEdit.lyricsOpen')}</span>
          </span>
          <svg data-ic="chevron-right" className="tem-tile-arrow" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true"><path d="m9 6 6 6-6 6" /></svg>
        </button>

        <div className={`tem-tile tem-tile-eq ${p.eqCustom ? 'is-custom' : ''}`}>
          <button type="button" className="tem-tile-main" onClick={p.onOpenEq}>
            <span className="tem-tile-icon" aria-hidden="true">
              <svg data-ic="equalizer" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round"><path d="M6 4v16M12 4v16M18 4v16" /><circle cx="6" cy="14" r="2" fill="currentColor" /><circle cx="12" cy="8" r="2" fill="currentColor" /><circle cx="18" cy="16" r="2" fill="currentColor" /></svg>
            </span>
            <span className="tem-tile-text">
              <span className="tem-tile-title">
                {t('views.trackEdit.trackEq')}
                {p.eqCustom && <span className="tem-tile-dot" aria-hidden="true" />}
              </span>
              <span className="tem-tile-sub">{t(p.eqCustom ? 'views.trackEdit.eqCustom' : 'views.trackEdit.eqGlobal')}</span>
            </span>
            {!p.eqCustom && (
              <svg data-ic="chevron-right" className="tem-tile-arrow" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true"><path d="m9 6 6 6-6 6" /></svg>
            )}
          </button>
          {p.eqCustom && (
            <button type="button" className="tem-tile-reset" onClick={p.onResetEq} title={t('views.trackEdit.globalEq')}>
              {t('views.trackEdit.eqReset')}
            </button>
          )}
        </div>
        {/* display: contents — плитка эффектов встаёт в ту же сетку; пустая обёртка места не занимает */}
        <div className="tew-effects-slot">{p.effects}</div>
      </div>
    </section>
  )
})

export default ExtraCards
