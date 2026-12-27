import { memo, type CSSProperties } from 'react'
import { presetCss, type CoverLook } from '../lib/coverArt'
import { playlistLook, trackLook, type PlaylistLike, type TrackLike } from '../lib/coverLooks'
import './CoverPlaceholder.css'

/* Правила для видов из палитры — один <style> на окно (основное, мини-плеер, трей) */
if (typeof document !== 'undefined' && !document.getElementById('cover-ph-presets')) {
  const el = document.createElement('style')
  el.id = 'cover-ph-presets'
  el.textContent = presetCss()
  document.head.append(el)
}

interface CoverPlaceholderProps {
  /* Один из трёх источников вида: готовый look, трек или плейлист */
  look?: CoverLook
  track?: TrackLike | null
  playlist?: PlaylistLike | null
  className?: string
}

/**
 * Обложка-заглушка: градиент и нотка, только CSS — дёшево даже в списке из тысяч строк.
 * Заполняет контейнер обложки целиком (100% × 100%), размеры задаёт он.
 */
function CoverPlaceholder({ look, track, playlist, className }: CoverPlaceholderProps) {
  const l = look ?? (playlist ? playlistLook(playlist) : trackLook(track ?? {}))
  const p = l.preset
  const style = p ? undefined : ({ '--ph-a': l.a, '--ph-b': l.b, '--ph-angle': `${l.angle}deg`, '--ph-fg': l.fg } as CSSProperties)
  return (
    <span className={className ? `cover-ph ${className}` : 'cover-ph'} style={style} data-ph={p?.pair} data-pa={p?.angle} aria-hidden="true">
      <svg className="cover-ph-glyph" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round">
        <path d="M9 17.5V5.2l11-2v12.3" />
        <circle cx="6.5" cy="17.5" r="2.6" fill="currentColor" />
        <circle cx="17.5" cy="15.5" r="2.6" fill="currentColor" />
      </svg>
    </span>
  )
}

export default memo(CoverPlaceholder)
