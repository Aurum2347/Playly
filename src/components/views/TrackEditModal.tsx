import LyricsEditor from '../LyricsEditor'
import { useEffect, useRef, useState, type KeyboardEvent as ReactKeyboardEvent } from 'react'
import { createPortal } from 'react-dom'
import { copyCover, loadCoverUrl, saveCoverFromBytes } from '../../lib/trackLoader'
import { isVideoPath, pickVisual, requestVideoGif } from '../../lib/media'
import CoverPicker from '../CoverPicker'
import type { Track } from '../../App'
import { useI18n } from '../../i18n'
import { invoke } from '@tauri-apps/api/core'
import { reportError } from '../../lib/feedback'
import EqEditorModal from '../EqEditorModal'
import { FLAT_GAINS, normalizeGains } from '../../lib/equalizer'
import type { ChannelMode } from '../../lib/audioEngine'
import { usePresence } from './shared'
import CoverCard from './trackedit/CoverCard'
import PlaybackCard from './trackedit/PlaybackCard'
import ExtraCards from './trackedit/ExtraCards'
import EffectsCard from '../effects/EffectsCard'
import EffectsSection from '../effects/EffectsSection'
import { lookForSeed } from '../../lib/coverLooks'
import { coverSeed, type CoverLook } from '../../lib/coverArt'
import { renderCoverImage } from '../../lib/coverRender'
import './TrackEditModal.css'

export interface TrackUpdates {
  album?: string
  genre?: string
  eqGains?: number[] | null
  title?: string
  artist?: string
  cover?: string | null
  coverFile?: string | null
  playbackRate?: number
  animCoverFile?: string | null
  discordHidden?: boolean
  /* Моно/стерео для этого трека; null — как в общих настройках */
  channelMode?: ChannelMode | null
  /* Длительность, когда её не удалось прочитать из тегов (например, у видео) */
  duration?: string
}

interface TrackEditModalProps {
  track: Track | null
  onClose: () => void
  onSave: (trackId: number, updates: TrackUpdates) => void
  /* Библиотека — чтобы можно было взять обложку у другого трека */
  tracks?: Track[]
  /* С какого раздела открыть: «Эффекты…» и «Текст песни…» в меню трека ведут сразу туда; «Назад» и Esc — к треку */
  initialSection?: TrackEditSection
}

export type TrackEditSection = 'track' | 'lyrics' | 'effects'
type Section = TrackEditSection
/* Что подтверждаем: закрыть всё окно или уйти из раздела (текст, эффекты) назад к треку */
type Confirm = 'close' | 'back' | null

const FOCUSABLE = 'button:not(:disabled), input:not(:disabled), textarea:not(:disabled), select:not(:disabled), a[href], [tabindex="0"]'
const CLOSE_MS = 220

/**
 * «Изменить трек» — рабочая область во всё окно (под шапкой): обложка, метаданные и настройки
 * в колонках; текст песни — отдельный раздел той же области, а не второе окно поверх.
 */
export default function TrackEditModal({ track, onClose, onSave, tracks, initialSection }: TrackEditModalProps) {
  /* Последний открытый трек живёт, пока играет анимация закрытия */
  const [shown, setShown] = useState(track)
  if (track && track !== shown) setShown(track)
  const presence = usePresence(!!track, CLOSE_MS)
  if (!presence.mounted || !shown) return null
  /* key сбрасывает форму при открытии другого трека — состояние инициализируется сразу, без мигания */
  return <TrackEditForm key={shown.id} track={shown} closing={presence.closing} onClose={onClose} onSave={onSave} tracks={tracks} initialSection={initialSection} />
}

function TrackEditForm({ track, closing, onClose, onSave, tracks, initialSection }: TrackEditModalProps & { track: Track; closing: boolean }) {
  const { t } = useI18n()
  const [title, setTitle] = useState(track.title)
  const [artist, setArtist] = useState(track.artist)
  const [album, setAlbum] = useState(track.album)
  const [genre, setGenre] = useState(track.genre)
  const [saving, setSaving] = useState(false)
  const [eqGains, setEqGains] = useState(track.eqGains ?? null)
  const [eqOpen, setEqOpen] = useState(false)
  const [cover, setCover] = useState<string | null>(track.cover ?? null)
  const [coverFile, setCoverFile] = useState<string | null>(track.coverFile ?? null)
  const [speed, setSpeed] = useState(track.playbackRate ?? 1)
  /* Анимированная обложка: видна, пока трек играет; в списках — статичная cover */
  const [animFile, setAnimFile] = useState<string | null>(track.animCoverFile ?? null)
  const [animUrl, setAnimUrl] = useState<string | null>(null)
  const [discordHidden, setDiscordHidden] = useState(track.discordHidden === true)
  const [channelMode, setChannelMode] = useState<ChannelMode | null>(track.channelMode ?? null)
  const [isMakingGif, setIsMakingGif] = useState(false)
  const [isPickingCover, setIsPickingCover] = useState(false)
  const [isBorrowOpen, setIsBorrowOpen] = useState(false)
  const [isGenerating, setIsGenerating] = useState(false)
  /* Раздел рабочей области; форма трека при этом остаётся смонтированной (скрыта) и ничего не теряет */
  const [section, setSection] = useState<Section>(initialSection ?? 'track')
  const [lyricsDirty, setLyricsDirty] = useState(false)
  const [effectsDirty, setEffectsDirty] = useState(false)
  const [lyricsVersion, setLyricsVersion] = useState(0)
  const [confirm, setConfirm] = useState<Confirm>(null)
  const mountedRef = useRef(true)
  const rootRef = useRef<HTMLDivElement>(null)
  const lyricsCardRef = useRef<HTMLButtonElement>(null)
  const titleRef = useRef<HTMLInputElement>(null)

  useEffect(() => {
    mountedRef.current = true
    return () => { mountedRef.current = false }
  }, [])

  /* Превью анимации: файл уже лежит в covers, читаем его как blob */
  useEffect(() => {
    let alive = true
    let url: string | null = null
    loadCoverUrl(animFile).then((u) => {
      if (!alive) {
        if (u) URL.revokeObjectURL(u)
        return
      }
      url = u
      setAnimUrl(u)
    })
    return () => {
      alive = false
      if (url) URL.revokeObjectURL(url)
    }
  }, [animFile])

  const sameGains = JSON.stringify(eqGains) === JSON.stringify(track.eqGains ?? null)
  const formDirty =
    title !== track.title || artist !== track.artist || album !== track.album || genre !== track.genre ||
    cover !== (track.cover ?? null) || speed !== (track.playbackRate ?? 1) || animFile !== (track.animCoverFile ?? null) ||
    discordHidden !== (track.discordHidden === true) || channelMode !== (track.channelMode ?? null) || !sameGains
  const subDirty = (section === 'lyrics' && lyricsDirty) || (section === 'effects' && effectsDirty)
  const dirty = formDirty || subDirty

  /* GIF и заставка из него сохраняются как пара: анимация + статичная обложка */
  const applyVisual = async (bytes: Uint8Array, ext: string, poster?: Uint8Array): Promise<boolean> => {
    const stamp = Date.now()
    if (ext === 'gif' && poster) {
      const [gif, still] = await Promise.all([
        saveCoverFromBytes(`tra-${track.id}-${stamp}`, bytes, 'gif'),
        saveCoverFromBytes(`tr-${track.id}-${stamp}`, poster, 'jpg'),
      ])
      if (!gif || !still || !mountedRef.current) return false
      setCover(still.coverUrl)
      setCoverFile(still.coverFile)
      setAnimFile(gif.coverFile)
      return true
    } else {
      const saved = await saveCoverFromBytes(`tr-${track.id}-${stamp}`, bytes, ext)
      if (!saved || !mountedRef.current) return false
      setCover(saved.coverUrl)
      setCoverFile(saved.coverFile)
      setAnimFile(null)
      return true
    }
  }

  /* «Создать обложку»: рисуем JPEG 1000×1000 и сохраняем как обычную картинку-обложку (в папку обложек,
     аудиофайл не трогаем) — так она видна везде, включая медиа-панель Windows */
  const autoLook = lookForSeed(coverSeed({ title, artist, filePath: track.filePath }))
  const generateCover = async (look: CoverLook, withText: boolean): Promise<boolean> => {
    setIsGenerating(true)
    try {
      const img = await renderCoverImage(look, withText ? { title: title.trim(), artist: artist.trim() } : {})
      if (!img || !mountedRef.current) return false
      if (await applyVisual(img, 'jpg')) return true
      if (mountedRef.current) reportError('coverGenFailed', null)
      return false
    } catch (e) {
      reportError('coverGenFailed', e)
      return false
    } finally {
      if (mountedRef.current) setIsGenerating(false)
    }
  }

  const makeFromTrackVideo = async () => {
    if (isMakingGif) return
    setIsMakingGif(true)
    try {
      const result = await requestVideoGif(track.filePath, 'track')
      if (result) await applyVisual(result.gif, 'gif', result.poster)
    } finally {
      if (mountedRef.current) setIsMakingGif(false)
    }
  }

  const pickCover = async () => {
    if (isPickingCover) return
    setIsPickingCover(true)
    try {
      /* Видео сразу открывает окно «Анимация из видео», GIF становится анимацией с заставкой */
      const picked = await pickVisual({ filterName: t('settings.profile.imagesFilter'), purpose: 'track', maxBytes: 5 * 1024 * 1024 })
      if (picked) await applyVisual(picked.bytes, picked.ext, picked.poster)
    } catch (e) {
      console.error('Ошибка выбора обложки:', e)
    } finally {
      if (mountedRef.current) setIsPickingCover(false)
    }
  }

  const borrowCover = async (source: Track) => {
    setIsBorrowOpen(false)
    if (!source.coverFile) return
    const copied = await copyCover(`tr-${track.id}`, source.coverFile)
    if (copied && mountedRef.current) { setCover(copied.coverUrl); setCoverFile(copied.coverFile); setAnimFile(null) }
  }

  const handleSave = async () => {
    if (saving || closing) return
    const t2 = title.trim()
    if (!t2) return
    const updates: TrackUpdates = { eqGains }
    if (t2 !== track.title) updates.title = t2
    const a = artist.trim()
    if (a !== track.artist) updates.artist = a
    if (album.trim() !== track.album) updates.album = album.trim()
    if (genre.trim() !== track.genre) updates.genre = genre.trim()
    if (cover !== (track.cover ?? null)) { updates.cover = cover; updates.coverFile = coverFile }
    if (speed !== (track.playbackRate ?? 1)) updates.playbackRate = speed
    if (animFile !== (track.animCoverFile ?? null)) updates.animCoverFile = animFile
    if (discordHidden !== (track.discordHidden === true)) updates.discordHidden = discordHidden
    if (channelMode !== (track.channelMode ?? null)) updates.channelMode = channelMode
    setSaving(true)
    try {
      if (updates.title !== undefined || updates.artist !== undefined || updates.album !== undefined || updates.genre !== undefined) {
        await invoke('write_track_tags', { path: track.filePath, title: t2, artist: a, album: album.trim(), genre: genre.trim() })
      }
      onSave(track.id, updates)
      onClose()
    } catch (error) {
      reportError('tagsSave', error)
    } finally {
      if (mountedRef.current) setSaving(false)
    }
  }

  /* Закрыть всё окно: несохранённые правки (трека или текста) сначала подтверждаем */
  const requestClose = () => {
    if (saving || closing) return
    if (dirty) setConfirm('close')
    else onClose()
  }
  const goTrack = () => {
    setConfirm(null)
    setLyricsDirty(false)
    setEffectsDirty(false)
    setSection('track')
  }
  /* «Изменить трек» в хлебных крошках: из раздела назад, с вопросом о несохранённых правках раздела */
  const requestBack = () => {
    if (subDirty) setConfirm('back')
    else goTrack()
  }
  const discard = () => {
    if (confirm === 'back') goTrack()
    else onClose()
  }

  /* Подтверждение убрали — фокус не пропадает: на «Сохранить» или в редактор текста */
  const hadConfirm = useRef(false)
  useEffect(() => {
    if (confirm) { hadConfirm.current = true; return }
    if (!hadConfirm.current) return
    hadConfirm.current = false
    rootRef.current?.querySelector<HTMLElement>(section === 'lyrics' ? '.lyrics-editor' : section === 'effects' ? '.tew-pane-sub, .tew-panel' : '.tew-save')?.focus({ preventScroll: true })
  }, [confirm, section])

  /* Фокус: в разделе текста — редактору (он сам ставит), при возврате — на карточку текста */
  const firstSection = useRef(true)
  const prevSection = useRef<Section>(section)
  useEffect(() => {
    const prev = prevSection.current
    prevSection.current = section
    if (firstSection.current) {
      firstSection.current = false
      /* Открыли сразу эффекты или текст — фокус в этот раздел, чтобы Escape и Tab работали сразу.
         Редактор текста может поставить фокус сам — тогда не трогаем */
      if (section === 'effects') rootRef.current?.querySelector<HTMLElement>('.tew-pane-effects')?.focus({ preventScroll: true })
      if (section === 'lyrics') {
        /* Без отмены: после закрытия rootRef пуст, и вызов ничего не делает */
        requestAnimationFrame(() => {
          const pane = rootRef.current?.querySelector<HTMLElement>('.tew-pane-lyrics')
          if (pane && !pane.contains(document.activeElement)) pane.focus({ preventScroll: true })
        })
      }
      return
    }
    if (section !== 'track') return
    /* Из эффектов — на их карточку (если она есть), иначе на карточку текста */
    const fx = prev === 'effects' ? rootRef.current?.querySelector<HTMLElement>('.tew-effects-slot :is(button, [tabindex="0"])') : null
    ;(fx ?? lyricsCardRef.current)?.focus({ preventScroll: false })
  }, [section])

  /* Свежие значения для обработчика клавиш: он вешается один раз и стоит первым в очереди
     capture-обработчиков окна, раньше редактора текста и вложенных окон */
  const keyState = useRef({ requestClose, requestBack, section, confirm, closing, blocked: false })
  useEffect(() => {
    keyState.current = { requestClose, requestBack, section, confirm, closing, blocked: saving || eqOpen || isBorrowOpen || isMakingGif || isPickingCover }
  })

  useEffect(() => {
    const previous = document.activeElement as HTMLElement | null
    const onKey = (e: KeyboardEvent) => {
      const s = keyState.current
      if (s.closing || s.blocked) return
      /* Поверх открыто другое окно (ошибка, «Анимация из видео»…) — клавиатура его */
      if (document.querySelector('.player-dialog-overlay:not(.closing):not(.tew-overlay)')) return
      if (e.key === 'Escape') {
        if (s.confirm) {
          e.preventDefault()
          e.stopImmediatePropagation()
          setConfirm(null)
          return
        }
        /* В разделе Escape сначала его: редактор текста сам вернёт к треку, эффекты — ниже */
        if (s.section !== 'track' || e.defaultPrevented) return
        e.preventDefault()
        e.stopPropagation()
        s.requestClose()
        return
      }
      if (e.key !== 'Tab') return
      const root = rootRef.current
      const active = document.activeElement
      if (!root || (active && active !== document.body && !root.contains(active))) return
      const nodes = [...root.querySelectorAll<HTMLElement>(FOCUSABLE)].filter((n) => n.offsetParent !== null || n === active)
      if (!nodes.length) return
      const first = nodes[0]
      const last = nodes[nodes.length - 1]
      if (e.shiftKey && (active === first || !root.contains(active))) { e.preventDefault(); last.focus() }
      else if (!e.shiftKey && (active === last || !root.contains(active))) { e.preventDefault(); first.focus() }
    }
    window.addEventListener('keydown', onKey, true)
    return () => {
      window.removeEventListener('keydown', onKey, true)
      if (previous?.isConnected) previous.focus({ preventScroll: true })
    }
  }, [])

  /* Escape в разделе эффектов: всплытие, после обработчиков самого раздела — если он не забрал
     клавишу (preventDefault), возвращаемся к треку с вопросом о несохранённом */
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const s = keyState.current
      if (e.key !== 'Escape' || s.section !== 'effects' || e.defaultPrevented || s.confirm || s.closing || s.blocked) return
      if (document.querySelector('.player-dialog-overlay:not(.closing):not(.tew-overlay)')) return
      e.preventDefault()
      s.requestBack()
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [])

  const onEnterSave = (e: ReactKeyboardEvent) => { if (e.key === 'Enter') { e.preventDefault(); handleSave() } }
  const shownTitle = title.trim() || track.title
  const shownArtist = artist.trim()
  const inSub = section !== 'track'
  const subTitle = shownArtist ? `${shownTitle} — ${shownArtist}` : shownTitle

  return createPortal(
    <div
      className={`tew-overlay player-dialog-overlay ${closing ? 'closing' : ''}`}
      onMouseDown={(e) => { if (e.target === e.currentTarget) requestClose() }}
    >
      <div ref={rootRef} className="tew-panel" role="dialog" aria-modal="true" aria-labelledby="tewHeadTitle" data-section={section}>
        <header className="tew-head">
          <button type="button" className="tem-close tew-close" disabled={saving} onClick={requestClose} aria-label={t('common.close')} title={t('common.close')}>
            <svg data-ic="close" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round"><line x1="18" y1="6" x2="6" y2="18" /><line x1="6" y1="6" x2="18" y2="18" /></svg>
          </button>
          <div className="tew-head-text">
            <nav className="tew-crumbs" aria-label={t('views.trackEdit.title')}>
              {inSub ? (
                <>
                  <button type="button" className="tew-crumb" onClick={requestBack}>
                    <svg data-ic="chevron-left" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true"><path d="m15 6-6 6 6 6" /></svg>
                    <span className="tew-ellipsis">{t('views.trackEdit.title')}</span>
                  </button>
                  <span className="tew-crumb-sep" aria-hidden="true">›</span>
                  <span className="tew-crumb-current tew-ellipsis" aria-current="page">{t(section === 'effects' ? 'views.trackEdit.effectsSection' : 'views.trackEdit.lyricsEdit')}</span>
                </>
              ) : (
                <span className="tew-crumb-current tew-ellipsis" aria-current="page">{t('views.trackEdit.title')}</span>
              )}
            </nav>
            <h2 id="tewHeadTitle" className="tew-head-title" title={shownArtist ? `${shownTitle} — ${shownArtist}` : shownTitle}>
              <span className="tew-head-name">{shownTitle}</span>
              {shownArtist && <span className="tew-head-artist">{shownArtist}</span>}
            </h2>
          </div>
          {confirm ? (
            <div className="tew-confirm" role="alert">
              <span className="tew-confirm-text">{t(confirm === 'back' || !formDirty ? (section === 'effects' ? 'views.trackEdit.unsavedEffects' : 'views.trackEdit.unsavedLyrics') : 'views.trackEdit.unsaved')}</span>
              <div className="tew-head-actions">
                <button type="button" className="tem-btn" onClick={discard}>{t('views.trackEdit.discard')}</button>
                <button type="button" className="tem-btn tem-btn-primary" onClick={() => setConfirm(null)} autoFocus>{t('views.trackEdit.keepEditing')}</button>
              </div>
            </div>
          ) : !inSub && (
            <div className="tew-head-actions">
              <button type="button" className="tem-btn tew-cancel" disabled={saving} onClick={requestClose}>{t('common.cancel')}</button>
              <button type="button" className="tem-btn tem-btn-primary tew-save" onClick={handleSave} disabled={saving || !title.trim()}>{t('common.save')}</button>
            </div>
          )}
        </header>

        <div className="tew-body">
          <div className="tew-pane tew-pane-track" hidden={inSub}>
            <div className="tew-grid">
              <CoverCard
                cover={cover} animUrl={animUrl} animFile={animFile} canBorrow={!!tracks} isVideo={isVideoPath(track.filePath)}
                isPickingCover={isPickingCover} isMakingGif={isMakingGif}
                onPick={pickCover} onBorrow={() => setIsBorrowOpen(true)} onFromVideo={makeFromTrackVideo}
                onRemoveAnim={() => setAnimFile(null)}
                onRemoveCover={() => { setCover(null); setCoverFile(null); setAnimFile(null) }}
                autoLook={autoLook} title={title} artist={artist} isGenerating={isGenerating} onGenerate={generateCover}
              />
              <section className="tew-card tew-area-meta" aria-labelledby="tewMetaTitle">
                <h3 id="tewMetaTitle" className="tew-card-title">{t('views.trackEdit.metaTitle')}</h3>
                <div className="tew-fields">
                  <div className="tew-field tew-field-wide">
                    <label className="tem-label" htmlFor="temTitle">{t('views.trackEdit.nameLabel')}</label>
                    <input ref={titleRef} id="temTitle" className="tem-input" type="text" placeholder={t('views.trackEdit.namePlaceholder')}
                      value={title} onChange={(e) => setTitle(e.target.value)} onKeyDown={onEnterSave} autoFocus />
                  </div>
                  <div className="tew-field tew-field-wide">
                    <label className="tem-label" htmlFor="temArtist">{t('views.trackEdit.artistLabel')}</label>
                    <input id="temArtist" className="tem-input" type="text" placeholder={t('views.trackEdit.artistPlaceholder')}
                      value={artist} onChange={(e) => setArtist(e.target.value)} onKeyDown={onEnterSave} />
                  </div>
                  <div className="tew-field">
                    <label className="tem-label" htmlFor="temAlbum">{t('views.trackEdit.albumLabel')}</label>
                    <input id="temAlbum" className="tem-input" value={album} onChange={(e) => setAlbum(e.target.value)} onKeyDown={onEnterSave} />
                  </div>
                  <div className="tew-field">
                    <label className="tem-label" htmlFor="temGenre">{t('views.trackEdit.genreLabel')}</label>
                    <input id="temGenre" className="tem-input" value={genre} onChange={(e) => setGenre(e.target.value)} onKeyDown={onEnterSave} />
                  </div>
                </div>
              </section>
              <ExtraCards
                ref={lyricsCardRef} path={track.filePath} lyricsVersion={lyricsVersion}
                onOpenLyrics={() => { setConfirm(null); setSection('lyrics') }}
                effects={<EffectsCard trackId={track.id} path={track.filePath} onOpen={() => { setConfirm(null); setSection('effects') }} />}
                eqCustom={!!eqGains} onOpenEq={() => setEqOpen(true)} onResetEq={() => setEqGains(null)}
              />
              <PlaybackCard
                speed={speed} onSpeed={setSpeed} channelMode={channelMode} onChannelMode={setChannelMode}
                discordHidden={discordHidden} onDiscordHidden={setDiscordHidden}
              />
            </div>
          </div>
          {section === 'lyrics' && (
            <div className="tew-pane tew-pane-sub tew-pane-lyrics" tabIndex={-1}>
              <LyricsEditor
                path={track.filePath}
                title={subTitle}
                onBack={goTrack}
                onSaved={() => setLyricsVersion((v) => v + 1)}
                onDirtyChange={setLyricsDirty}
              />
            </div>
          )}
          {section === 'effects' && (
            <div className="tew-pane tew-pane-sub tew-pane-effects" tabIndex={-1}>
              <EffectsSection trackId={track.id} path={track.filePath} title={subTitle} onBack={requestBack} onDirtyChange={setEffectsDirty} />
            </div>
          )}
        </div>
      </div>
      <EqEditorModal
        target={eqOpen ? { id: 'track', name: title, gains: eqGains ? normalizeGains(eqGains) : FLAT_GAINS } : null}
        onCancel={() => setEqOpen(false)}
        onSave={(preset) => {
          setEqGains(preset.gains)
          setEqOpen(false)
        }}
        onPreview={() => {}}
      />
      {tracks && (
        <CoverPicker open={isBorrowOpen} tracks={tracks} excludeId={track.id} onPick={borrowCover} onClose={() => setIsBorrowOpen(false)} />
      )}
    </div>,
    document.body
  )
}
