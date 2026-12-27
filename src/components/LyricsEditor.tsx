import { useEffect, useMemo, useRef, useState, type MouseEvent as ReactMouseEvent } from 'react'
import { invoke } from '@tauri-apps/api/core'
import { lrcPathFor, lyricsUpdated } from '../lib/lyrics'
import { notify, reportError } from '../lib/feedback'
import { playback, positionOf } from '../lib/playbackClock'
import { SKIP_SECONDS, useTrackClock } from '../lib/lyricsClock'
import {
  clearAt, draftOffset, draftText, emptyHistory, marked, parseDraft, playingIndex, pushHistory, redoHistory,
  saveText, stampAt, undoHistory, worded, type DraftLine, type History, type Snapshot,
} from '../lib/lyricsDraft'
import { useI18n } from '../i18n'
import { LyricsSyncList, LyricsTransport } from './LyricsSync'
import './LyricsEditor.css'

type Stage = 'text' | 'sync'
/* Подсветка строки чуть заранее, как в обычном окне текста */
const LOOKAHEAD_MS = 150
/* Поля ввода: в них клавиши редактора не перехватываются */
const FIELD = 'textarea, input, select, [contenteditable=""], [contenteditable="true"]'

/** С первой строки со словами без метки удобно продолжать разметку */
const firstOpen = (lines: DraftLine[]) => Math.max(0, lines.findIndex((l) => l.time === null && !!l.text))

export interface LyricsEditorProps {
  /** Путь файла трека */
  path: string
  /** Название и исполнитель для заголовка */
  title?: string
  /** Назад к карточке трека (несохранённые правки уже подтверждены здесь) */
  onBack: () => void
  onSaved?: () => void
  onDirtyChange?: (dirty: boolean) => void
}

/**
 * Редактор текста песни внутри окна трека: «Текст» — вставить или поправить текст/LRC,
 * «Разметка» — метки строк по ходу песни. Файл .lrc рядом с треком: размеченные строки
 * «[мм:сс.сс]слова», неразмеченные — просто слова на своём месте.
 * Клавиши ловятся на window в фазе захвата и дальше не идут: глобальные клавиши плеера
 * и окна трека, пока открыт редактор, не срабатывают (кроме набора в полях ввода).
 */
export default function LyricsEditor({ path, title, onBack, onSaved, onDirtyChange }: LyricsEditorProps) {
  const { t } = useI18n()
  const root = useRef<HTMLDivElement>(null)
  const backRef = useRef(onBack)
  const dirtyRef = useRef(onDirtyChange)
  useEffect(() => {
    backRef.current = onBack
    dirtyRef.current = onDirtyChange
  }, [onBack, onDirtyChange])

  const [text, setText] = useState('')
  const [original, setOriginal] = useState('')
  const [loadedPath, setLoadedPath] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [stage, setStage] = useState<Stage>('sync')
  const [cursor, setCursor] = useState(0)
  const [history, setHistory] = useState<History>(emptyHistory)
  const [flash, setFlash] = useState({ index: -1, n: 0 })
  const [confirm, setConfirm] = useState(false)

  useEffect(() => {
    let active = true
    invoke<string | null>('get_track_lyrics', { path, lrcPath: lrcPathFor(path) })
      .then((raw) => {
        if (!active) return
        const value = raw ?? ''
        const lines = parseDraft(value).lines
        setText(value)
        setOriginal(value)
        setCursor(firstOpen(lines))
        setHistory(emptyHistory())
        setConfirm(false)
        setStage(lines.some((l) => l.text) ? 'sync' : 'text')
        setLoadedPath(path)
      })
      .catch((error) => {
        if (!active) return
        reportError('lyricsRead', error)
        backRef.current()
      })
    return () => {
      active = false
    }
  }, [path])

  const ready = loadedPath === path
  const draft = useMemo(() => parseDraft(text), [text])
  const lines = draft.lines
  const offset = draftOffset(draft)
  const at = Math.min(cursor, Math.max(0, lines.length - 1))
  const clock = useTrackClock(path, ready)
  const playingLine = clock.pos === null ? -1 : playingIndex(lines, clock.pos * 1000 + offset + LOOKAHEAD_MS)
  const total = worded(lines)
  const done = marked(lines)
  const dirty = ready && text !== original

  useEffect(() => {
    dirtyRef.current?.(dirty)
  }, [dirty])
  useEffect(() => () => dirtyRef.current?.(false), [])

  /* Каждое действие разметки — шаг отмены: текст и курсор до него */
  const here = (): Snapshot => ({ text, cursor: at })
  const apply = (next: DraftLine[], nextCursor: number) => {
    setHistory((h) => pushHistory(h, here()))
    setText(draftText({ head: draft.head, lines: next }))
    setCursor(nextCursor)
  }
  const travel = (step: { to: Snapshot; history: History } | null) => {
    if (!step) return
    setHistory(step.history)
    setText(step.to.text)
    setCursor(step.to.cursor)
  }
  const undo = () => travel(undoHistory(history, here()))
  const redo = () => travel(redoHistory(history, here()))

  const now = () => positionOf(path)
  /* Метка — в момент, который звучит прямо сейчас (с учётом [offset:]) */
  const mark = () => {
    const pos = now()
    if (pos === null || !lines.length) return
    const result = stampAt(lines, at, pos * 1000 + offset)
    apply(result.lines, result.next)
    setFlash((f) => ({ index: at, n: f.n + 1 }))
  }
  const clear = (index: number) => {
    if (lines[index]?.time == null) return
    apply(clearAt(lines, index), index)
  }
  const seekLine = (index: number) => {
    const time = lines[index]?.time
    if (time == null || now() === null) return
    playback.seek(Math.max(0, time - offset) / 1000)
  }
  const skip = (seconds: number) => {
    const pos = now()
    if (pos !== null) playback.seek(pos + seconds)
  }
  const togglePlay = () => {
    if (now() !== null) playback.togglePlay()
  }
  const move = (dir: number) => setCursor(Math.max(0, Math.min(lines.length - 1, at + dir)))

  const save = async () => {
    if (!ready || busy) return
    setBusy(true)
    try {
      await invoke('save_track_lyrics', { path, text: saveText(text, original) })
      lyricsUpdated(path)
      notify('lyricsSaved')
      setOriginal(text)
      setConfirm(false)
      onSaved?.()
    } catch (error) {
      reportError('lyricsSave', error)
    } finally {
      setBusy(false)
    }
  }

  /* Несохранённая разметка не теряется от случайного Escape: сначала спросим */
  const requestBack = () => {
    if (busy) return
    if (confirm) setConfirm(false)
    else if (dirty) setConfirm(true)
    else onBack()
  }

  /* Клавиши по e.code — работают в любой раскладке */
  const onKey = (e: KeyboardEvent) => {
    if (!ready || e.altKey || e.key === 'Tab') return
    /* Диалог поверх редактора (ошибка и т. п.) — клавиши его; окно трека, в котором мы сидим, не в счёт */
    const self = root.current
    if ([...document.querySelectorAll('.player-dialog-overlay:not(.closing)')].some((o) => !self || !o.contains(self))) return
    const target = e.target as HTMLElement | null
    const ctrl = e.ctrlKey || e.metaKey
    const inField = !!target?.closest?.(FIELD)
    const stop = () => {
      e.preventDefault()
      e.stopPropagation()
    }
    if (e.key === 'Escape') {
      stop()
      requestBack()
      return
    }
    if (ctrl && e.code === 'KeyS') {
      stop()
      void save()
      return
    }
    /* Набор текста не трогаем; глобальные клавиши App поля ввода и так пропускают */
    if (inField) return
    /* Дальше событие не идёт: ни плеер, ни окно трека его не получат */
    e.stopPropagation()
    if (busy || confirm) return
    const once = !e.repeat
    const ownButton = !!target?.closest('button') && !!root.current?.contains(target) && target !== root.current
    let handled = true
    switch (e.code) {
      case 'Space':
        if (ctrl) handled = false
        else if (once) togglePlay()
        break
      case 'Enter':
      case 'NumpadEnter':
        /* Кнопка, выбранная Tab'ом, нажимается как обычно */
        if (ctrl || ownButton) handled = false
        else if (once && stage === 'sync') mark()
        break
      case 'ArrowLeft':
      case 'ArrowRight':
        if (ctrl) handled = false
        else skip(e.code === 'ArrowLeft' ? -SKIP_SECONDS : SKIP_SECONDS)
        break
      case 'ArrowUp':
      case 'ArrowDown':
        if (ctrl || stage !== 'sync') handled = false
        else move(e.code === 'ArrowUp' ? -1 : 1)
        break
      case 'KeyZ':
        if (!ctrl || stage !== 'sync') handled = false
        else if (e.shiftKey) redo()
        else undo()
        break
      case 'KeyY':
        if (!ctrl || stage !== 'sync') handled = false
        else redo()
        break
      default:
        handled = false
    }
    if (handled) e.preventDefault()
  }
  const keyRef = useRef(onKey)
  useEffect(() => {
    keyRef.current = onKey
  })
  useEffect(() => {
    const listener = (e: KeyboardEvent) => keyRef.current(e)
    window.addEventListener('keydown', listener, true)
    return () => window.removeEventListener('keydown', listener, true)
  }, [])

  /* Фокус — на корне редактора: при открытии, смене вкладки и после кликов по своим кнопкам */
  const focusRoot = () => {
    const el = root.current
    if (el && document.activeElement !== el) el.focus({ preventScroll: true })
  }
  useEffect(() => {
    if (ready && stage === 'sync') focusRoot()
  }, [ready, stage])
  const onMouseDown = (e: ReactMouseEvent<HTMLDivElement>) => {
    if ((e.target as HTMLElement).closest(FIELD)) return
    e.preventDefault()
    focusRoot()
  }

  const off = clock.pos === null
  const name = title || path.split(/[\\/]/).pop()
  const counter = t('lyricsEditor.progress', { n: done, total })

  return (
    <div className="lyrics-editor" ref={root} tabIndex={-1} onMouseDown={onMouseDown} aria-busy={busy || !ready}>
      <header className="lyrics-top">
        <button type="button" className="btn lyrics-back" onClick={requestBack}>
          <svg data-ic="chevron-left" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="m15 6-6 6 6 6" /></svg>
          {t('lyricsEditor.backToTrack')}
        </button>
        <div className="lyrics-top-title">
          <span>{t('lyricsEditor.title')}</span>
          {name && <small dir="auto">{name}</small>}
        </div>
        <div className="player-segmented lyrics-stages" role="group" aria-label={t('lyricsEditor.title')}>
          {(['text', 'sync'] as const).map((s) => (
            <button key={s} type="button" aria-pressed={stage === s} disabled={!ready || busy} onClick={() => setStage(s)}>
              {t(s === 'text' ? 'lyricsEditor.stageText' : 'lyricsEditor.stageSync')}
            </button>
          ))}
        </div>
        <button type="button" className="btn btn-primary lyrics-save" disabled={busy || !ready || !dirty} onClick={() => void save()}>
          {busy ? t('lyricsEditor.saving') : t('common.save')}
        </button>
      </header>

      {stage === 'text' ? (
        <div className="lyrics-stage" key="text">
          <p className="lyrics-editor-hint">{t('lyricsEditor.hint')}</p>
          <textarea
            className="lyrics-text-field"
            aria-label={t('lyricsEditor.field')}
            value={ready ? text : ''}
            disabled={busy || !ready}
            placeholder={t('lyricsEditor.placeholder')}
            onChange={(event) => {
              setText(event.target.value)
              setHistory(emptyHistory())
            }}
            spellCheck={false}
          />
          <span className="lyrics-editor-status" role="status">
            {!text.trim() ? t('lyricsEditor.empty') : done ? counter : t('lyricsEditor.plain')}
          </span>
        </div>
      ) : (
        <div className="lyrics-stage" key="sync">
          {!total ? (
            <p className="lyrics-empty-note">{t('lyricsEditor.needText')}</p>
          ) : (
            <>
              {off && (
                <div className="lyrics-notice" role="status">
                  <span>{t('lyricsEditor.notPlaying')}</span>
                  {playback.canPlayFile() && (
                    <button type="button" className="btn" onClick={() => playback.playFile(path)}>
                      <svg data-ic="play" viewBox="0 0 24 24" fill="currentColor"><polygon points="7 4 20 12 7 20" /></svg>
                      {t('lyricsEditor.playThis')}
                    </button>
                  )}
                </div>
              )}
              <LyricsTransport clock={clock} />
              <LyricsSyncList lines={lines} offset={offset} cursor={at} playing={playingLine} flash={flash} onSelect={setCursor} onSeekLine={seekLine} onClear={clear} />
              <div className="lyrics-mark-row">
                <span className="lyrics-keys" title={t('lyricsEditor.keys')}>{t('lyricsEditor.keys')}</span>
                <span className={`lyrics-progress${done === total ? ' done' : ''}`} role="status">{counter}</span>
                <button type="button" className="btn lyrics-undo" disabled={!history.past.length} title="Ctrl+Z" onClick={undo}>
                  <svg data-ic="reset" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M3 12a9 9 0 1 0 3-6.7" /><polyline points="3 3 3 9 9 9" /></svg>
                  {t('lyricsEditor.undo')}
                </button>
                <button type="button" className="btn btn-primary lyrics-mark" disabled={off || busy} title="Enter" onClick={mark}>
                  <svg data-ic="check" data-ic-pop="tap" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round"><polyline points="20 6 9 17 4 12" /></svg>
                  {t('lyricsEditor.mark')}
                </button>
              </div>
            </>
          )}
        </div>
      )}

      {confirm && (
        <div className="lyrics-confirm" role="alert">
          <span>{t('lyricsEditor.unsaved')}</span>
          <button type="button" className="btn" onClick={onBack}>{t('lyricsEditor.discard')}</button>
          <button type="button" className="btn" onClick={() => setConfirm(false)}>{t('lyricsEditor.keepEditing')}</button>
          <button type="button" className="btn btn-primary" disabled={busy} onClick={() => void save().then(() => backRef.current())}>{t('common.save')}</button>
        </div>
      )}
    </div>
  )
}
