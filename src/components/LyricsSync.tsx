/* Разметка текста по ходу песни: полоса трека с паузой и список строк с метками */
import { useEffect, useRef, type PointerEvent as ReactPointerEvent } from 'react'
import { playback } from '../lib/playbackClock'
import { scrollBehavior, type TrackClock } from '../lib/lyricsClock'
import { label, shownText, type DraftLine } from '../lib/lyricsDraft'
import { useI18n } from '../i18n'

const clockText = (s: number) => {
  const total = Math.max(0, Math.floor(s))
  return `${Math.floor(total / 60)}:${String(total % 60).padStart(2, '0')}`
}

/** Пауза, время и полоса трека (клик и перетаскивание — перемотка) */
export function LyricsTransport({ clock }: { clock: TrackClock }) {
  const { t } = useI18n()
  const off = clock.pos === null
  const duration = Math.max(0, clock.duration)
  const share = duration > 0 && clock.pos !== null ? Math.min(1, Math.max(0, clock.pos / duration)) : 0

  const seekAt = (e: ReactPointerEvent<HTMLDivElement>) => {
    const box = e.currentTarget.getBoundingClientRect()
    if (!box.width || !duration) return
    playback.seek(Math.min(1, Math.max(0, (e.clientX - box.left) / box.width)) * duration)
  }
  const onDown = (e: ReactPointerEvent<HTMLDivElement>) => {
    if (off || e.button !== 0) return
    e.currentTarget.setPointerCapture(e.pointerId)
    seekAt(e)
  }
  const onMove = (e: ReactPointerEvent<HTMLDivElement>) => {
    if (e.currentTarget.hasPointerCapture(e.pointerId)) seekAt(e)
  }

  return (
    <div className="lyrics-transport" dir="ltr">
      <button type="button" className="lyrics-tplay" disabled={off} aria-label={t(clock.playing ? 'layout.playerbar.pause' : 'layout.playerbar.play')} title={t(clock.playing ? 'layout.playerbar.pause' : 'layout.playerbar.play')} onClick={() => playback.togglePlay()}>
        {clock.playing
          ? <svg data-ic="pause" data-ic-pop="swap" viewBox="0 0 24 24" fill="currentColor"><rect x="6" y="4" width="4" height="16" rx="1" /><rect x="14" y="4" width="4" height="16" rx="1" /></svg>
          : <svg data-ic="play" data-ic-pop="swap" viewBox="0 0 24 24" fill="currentColor"><polygon points="7 4 20 12 7 20" /></svg>}
      </button>
      <span className="lyrics-ttime">{clockText(clock.pos ?? 0)}</span>
      <div
        className={`lyrics-tbar${off ? ' off' : ''}`}
        role="slider"
        aria-label={t('lyricsEditor.seek')}
        aria-valuemin={0}
        aria-valuemax={Math.round(duration)}
        aria-valuenow={Math.round(clock.pos ?? 0)}
        aria-disabled={off}
        onPointerDown={onDown}
        onPointerMove={onMove}
      >
        <span className="lyrics-tbar-fill" style={{ width: `${share * 100}%` }} />
      </div>
      <span className="lyrics-ttime">{clockText(duration)}</span>
    </div>
  )
}

export interface SyncListProps {
  lines: DraftLine[]
  offset: number
  cursor: number
  /** Строка, которая звучит сейчас (по меткам), -1 — нет */
  playing: number
  /** Только что размеченная строка: вспышка метки */
  flash: { index: number; n: number }
  onSelect: (index: number) => void
  onSeekLine: (index: number) => void
  onClear: (index: number) => void
}

/** Список строк — главная часть редактора: время (клик — перемотка), слова, «убрать метку» */
export function LyricsSyncList({ lines, offset, cursor, playing, flash, onSelect, onSeekLine, onClear }: SyncListProps) {
  const { t } = useI18n()
  const list = useRef<HTMLOListElement>(null)

  /* Выбранная строка держится в средней части списка; прокручивается только сам список */
  useEffect(() => {
    const box = list.current
    const row = box?.children[cursor] as HTMLElement | undefined
    if (!box || !row) return
    const top = row.offsetTop - box.scrollTop
    const band = box.clientHeight
    if (top >= band * 0.2 && top + row.offsetHeight <= band * 0.8) return
    box.scrollTo({ top: Math.max(0, row.offsetTop - band * 0.4 + row.offsetHeight / 2), behavior: scrollBehavior() })
  }, [cursor, lines.length])

  return (
    <ol className="lyrics-sync-list" ref={list} aria-label={t('lyricsEditor.stageSync')}>
      {lines.map((line, i) => {
        const text = shownText(line.text)
        const time = line.time === null ? null : Math.max(0, line.time - offset)
        const cls = `lyrics-row${i === cursor ? ' current' : ''}${i === playing ? ' playing' : ''}${time === null ? ' unmarked' : ''}${text ? '' : ' blank'}`
        return (
          <li key={i} className={cls} aria-current={i === cursor ? 'true' : undefined} onClick={() => onSelect(i)}>
            <button
              type="button"
              tabIndex={-1}
              className={`lyrics-row-time${flash.index === i && flash.n ? ' flash' : ''}`}
              key={flash.index === i ? flash.n : 0}
              dir="ltr"
              title={time === null ? undefined : t('lyricsEditor.seekTo', { time: label(time) })}
              onClick={(e) => {
                e.stopPropagation()
                onSelect(i)
                if (time !== null) onSeekLine(i)
              }}
            >
              {time === null ? '—:—' : label(time)}
            </button>
            <span className="lyrics-row-text" dir="auto">
              {text || <span className="lyrics-row-gap">{t('lyricsEditor.instrumental')}</span>}
            </span>
            {time !== null && (
              <button
                type="button"
                tabIndex={-1}
                className="lyrics-row-clear"
                aria-label={t('lyricsEditor.clearStamp')}
                title={t('lyricsEditor.clearStamp')}
                onClick={(e) => {
                  e.stopPropagation()
                  onClear(i)
                }}
              >
                <svg data-ic="close" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round"><path d="M6 6l12 12M18 6L6 18" /></svg>
              </button>
            )}
          </li>
        )
      })}
    </ol>
  )
}
