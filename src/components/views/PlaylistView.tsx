import SafeImage from '../SafeImage'
import { useMemo, useState, useEffect } from 'react'
import { createPortal } from 'react-dom'
import type { Track, Playlist } from '../../App'
import { BannerLayers } from '../PlaylistBanner'
import { bannerVisible } from '../../lib/banner'
import AddTracksModal from '../AddTracksModal'
import TrackEditModal from './TrackEditModal'
import TrackDetailsModal from './TrackDetailsModal'
import type { TrackEditSection, TrackUpdates } from './TrackEditModal'
import TrackEditMenuItems from '../TrackEditMenuItems'
import { useI18n } from '../../i18n'
import { requestPackExport } from '../../lib/pack'
import SortSelect from '../SortSelect'
import { sortIcons } from '../sortIcons'
import { cx, inlineButton, inlineInput, inlineRow, parseDuration, selectionRange, useContextMenu } from './shared'
import './LikedView.css'
import './PlaylistView.css'
import QueueAddButton, { QueueIcon } from './QueueAddButton'
import SelectionBar, { SelectionMenuItems, type SelectionActions } from '../SelectionBar'
import { askConfirm } from '../../lib/confirm'
import CoverPlaceholder from '../CoverPlaceholder'

type SortOption = 'default' | 'name-az' | 'name-za' | 'dur-desc' | 'dur-asc'

interface PlaylistViewProps {
  playlist: Playlist | null
  tracks: Track[]
  playlists: Playlist[]
  onSelectTrack: (track: Track, queue?: Track[]) => void
  playingTrackId?: number | null
  onToggleLike?: (trackId: number, liked: boolean) => void
  onRemoveFromPlaylist?: (playlistId: number, trackIds: number[]) => void
  onEditTrack?: (trackId: number, updates: TrackUpdates) => void
  onCopyTitle?: (trackId: number) => void
  onCopyArtist?: (trackId: number) => void
  onCopyTitleArtist?: (trackId: number) => void
  onCopyPath?: (trackId: number) => void
  onRevealInDir?: (trackId: number) => void
  onAddToPlaylist?: (trackIds: number[], playlistId: number) => void
  onCreatePlaylist?: (name: string) => number | void
  /* Импорт новых файлов в библиотеку; возвращает id добавленных треков */
  onImportTracks?: () => Promise<number[]>
  /* Добавить в ручную очередь (в порядке списка) */
  onAddToQueue?: (trackIds: number[]) => void
  /* Одна обложка на все выбранные треки; confirm — подтверждение после выбора картинки */
  onSetCovers?: (trackIds: number[], confirm?: (n: number) => Promise<boolean>) => Promise<void>
}

export default function PlaylistView({
  playlist, playlists, tracks, onSelectTrack, playingTrackId = null, onToggleLike, onRemoveFromPlaylist,
  onEditTrack, onCopyTitle, onCopyArtist, onCopyPath, onRevealInDir,
  onAddToPlaylist, onCreatePlaylist, onImportTracks, onAddToQueue, onSetCovers,
}: PlaylistViewProps) {
  const { t } = useI18n()
  const [isAddTracksOpen, setIsAddTracksOpen] = useState(false)
  const hasBanner = bannerVisible(playlist?.banner)
  const contextMenu = useContextMenu<number>()
  const [animatingLikeId, setAnimatingLikeId] = useState<number | null>(null)
  const [editingTrack, setEditingTrack] = useState<Track | null>(null)
  const [editSection, setEditSection] = useState<TrackEditSection>('track')
  const [detailsTrackId, setDetailsTrackId] = useState<number | null>(null)
  const [flashingTrackId, setFlashingTrackId] = useState<number | null>(null)
  const [selectionMode, setSelectionMode] = useState(false)
  const [selectedTrackIds, setSelectedTrackIds] = useState<Set<number>>(new Set())
  const [currentSort, setCurrentSort] = useState<SortOption>('default')

  const items = useMemo(() => {
    if (!playlist) return []
    const map = new Map(tracks.map((t) => [t.id, t]))
    const arr = playlist.trackIds.map((id) => map.get(id)).filter(Boolean) as Track[]
    switch (currentSort) {
      case 'name-az': arr.sort((a, b) => a.title.localeCompare(b.title)); break
      case 'name-za': arr.sort((a, b) => b.title.localeCompare(a.title)); break
      case 'dur-desc': arr.sort((a, b) => parseDuration(b.duration) - parseDuration(a.duration)); break
      case 'dur-asc': arr.sort((a, b) => parseDuration(a.duration) - parseDuration(b.duration)); break
    }
    return arr
  }, [playlist, tracks, currentSort])

  const handleSort = (sort: SortOption) => setCurrentSort(sort)

  const totalSec = useMemo(() => items.reduce((sum, t) => sum + parseDuration(t.duration), 0), [items])

  const formatTotal = (s: number) => {
    const h = Math.floor(s / 3600)
    const m = Math.floor((s % 3600) / 60)
    return h > 0 ? t('views.liked.durHMin', { h, m }) : t('views.liked.durM', { m })
  }

  const contextTrack = contextMenu.target !== null ? tracks.find((x) => x.id === contextMenu.target) ?? null : null
  const detailsTrack = detailsTrackId !== null ? tracks.find((x) => x.id === detailsTrackId) ?? null : null
  /* Добавлять трек в тот же плейлист, где он уже лежит, бессмысленно */
  const otherPlaylists = playlists.filter((pl) => pl.id !== playlist?.id)

  /* Правая кнопка на выделенной строке - меню всего выделения (решаем в момент открытия) */
  const [ctxOnSelection, setCtxOnSelection] = useState(false)
  const openContextMenu = (e: React.MouseEvent, trackId: number) => {
    setCtxOnSelection(selectedTrackIds.has(trackId))
    contextMenu.open(e, trackId)
  }
  const closeContextMenu = contextMenu.close

  const runContextAction = (action: (id: number) => void) => {
    const id = contextMenu.target
    closeContextMenu()
    if (id !== null) action(id)
  }
  /* «Изменить», «Эффекты…», «Текст песни…» — одно окно, разный стартовый раздел */
  const openEditAt = (section: TrackEditSection) => runContextAction((id) => {
    setEditSection(section)
    setEditingTrack(tracks.find((x) => x.id === id) ?? null)
  })

  const toggleLike = (trackId: number) => {
    const tr = tracks.find((x) => x.id === trackId)
    if (!tr) return
    setAnimatingLikeId(trackId)
    window.setTimeout(() => setAnimatingLikeId((cur) => (cur === trackId ? null : cur)), 320)
    onToggleLike?.(trackId, !tr.liked)
  }

  const [selectionAnchor, setSelectionAnchor] = useState<number | null>(null)
  const toggleSelection = (trackId: number, range = false) => {
    if (range) {
      const ids = items.map((tr) => tr.id)
      const span = selectionRange(ids, trackId, selectionAnchor, selectedTrackIds, playingTrackId)
      if (span) {
        setSelectionAnchor(span.anchor)
        setSelectedTrackIds(new Set(span.ids))
        setSelectionMode(true)
        return
      }
    }
    setSelectionAnchor(trackId)
    const next = new Set(selectedTrackIds)
    if (next.has(trackId)) next.delete(trackId)
    else next.add(trackId)
    setSelectedTrackIds(next)
    setSelectionMode(next.size > 0)
  }
  const enterSelectionMode = (trackId: number) => { setSelectionAnchor(trackId); setSelectionMode(true); setSelectedTrackIds(new Set([trackId])) }
  const exitSelectionMode = () => { setSelectionAnchor(null); setSelectionMode(false); setSelectedTrackIds(new Set()) }

  const handleEditSave = (trackId: number, updates: TrackUpdates) => {
    if (Object.keys(updates).length === 0) return
    onEditTrack?.(trackId, updates)
    setFlashingTrackId(trackId)
    window.setTimeout(() => setFlashingTrackId((cur) => (cur === trackId ? null : cur)), 750)
  }

  const [isPlaylistModalOpen, setIsPlaylistModalOpen] = useState(false)
  const [selectedPlaylistId, setSelectedPlaylistId] = useState<number | null>(null)
  const [playlistTargetIds, setPlaylistTargetIds] = useState<number[]>([])
  const [newPlaylistName, setNewPlaylistName] = useState('')
  const [playlistScrollPos, setPlaylistScrollPos] = useState<'top' | 'middle' | 'bottom'>('top')
  const handlePlaylistScroll = (e: React.UIEvent<HTMLDivElement>) => {
    const el = e.currentTarget
    const atTop = el.scrollTop <= 0
    const atBottom = el.scrollTop + el.clientHeight >= el.scrollHeight - 1
    setPlaylistScrollPos(atTop ? 'top' : atBottom ? 'bottom' : 'middle')
  }

  const openPlaylistModal = (ids: number[]) => {
    if (ids.length === 0) return
    setPlaylistTargetIds(ids)
    setSelectedPlaylistId(null)
    setNewPlaylistName('')
    setPlaylistScrollPos('top')
    setIsPlaylistModalOpen(true)
  }
  const closePlaylistModal = () => setIsPlaylistModalOpen(false)
  const createAndSelect = () => {
    const name = newPlaylistName.trim()
    if (!name || !onCreatePlaylist) return
    const id = onCreatePlaylist(name)
    if (typeof id === 'number') setSelectedPlaylistId(id)
    setNewPlaylistName('')
  }
  const handlePlaylistConfirm = () => {
    if (selectedPlaylistId === null) return
    onAddToPlaylist?.(playlistTargetIds, selectedPlaylistId)
    closePlaylistModal()
    if (selectionMode) exitSelectionMode()
  }

  const { ref: contextMenuRef, isOpen: isContextMenuOpen } = contextMenu
  const selectedCount = selectedTrackIds.size

  /* Выделенные - в порядке списка на экране */
  const selectedList = () => items.filter((tr) => selectedTrackIds.has(tr.id))
  const selectedInOrder = () => selectedList().map((tr) => tr.id)
  /* Действия панели выделения; опасное здесь - убрать из плейлиста (сам трек остаётся в библиотеке) */
  const selActions: SelectionActions = {
    count: selectedCount,
    total: items.length,
    clear: exitSelectionMode,
    selectAll: () => {
      setSelectionAnchor(null)
      setSelectedTrackIds(new Set(items.map((tr) => tr.id)))
      setSelectionMode(items.length > 0)
    },
    play: () => {
      const list = selectedList()
      if (list.length === 0) return
      onSelectTrack(list[0], list)
      exitSelectionMode()
    },
    queue: onAddToQueue ? () => { onAddToQueue(selectedInOrder()); exitSelectionMode() } : undefined,
    playlist: () => openPlaylistModal(selectedInOrder()),
    share: () => { requestPackExport(selectedInOrder(), playlist?.name); exitSelectionMode() },
    cover: onSetCovers
      ? () => { void onSetCovers(selectedInOrder(), (n) => askConfirm(t('views.tracks.confirmSetCovers', { n }))).then(() => exitSelectionMode()) }
      : undefined,
    like: onToggleLike
      ? {
          all: selectedCount > 0 && selectedList().every((tr) => tr.liked),
          set: (liked) => { for (const tr of selectedList()) if (tr.liked !== liked) onToggleLike(tr.id, liked) },
        }
      : undefined,
    danger: {
      label: t('selection.removeFromPlaylist'),
      confirm: t('selection.confirmRemove', { n: selectedCount }),
      icon: 'remove',
      run: () => { if (playlist) onRemoveFromPlaylist?.(playlist.id, selectedInOrder()); exitSelectionMode() },
    },
  }
  useEffect(() => {
    const onDown = (e: MouseEvent) => {
      const target = e.target as Node
      if (contextMenuRef.current && !contextMenuRef.current.contains(target)) closeContextMenu()
    }
    const onKey = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return
      if (isPlaylistModalOpen) setIsPlaylistModalOpen(false)
      else if (isContextMenuOpen) closeContextMenu()
      else if (selectionMode || selectedCount > 0) { setSelectionAnchor(null); setSelectionMode(false); setSelectedTrackIds(new Set()) }
    }
    document.addEventListener('mousedown', onDown)
    document.addEventListener('keydown', onKey)
    return () => { document.removeEventListener('mousedown', onDown); document.removeEventListener('keydown', onKey) }
  }, [isPlaylistModalOpen, isContextMenuOpen, selectionMode, selectedCount, closeContextMenu, contextMenuRef])

  const heartSVG = (filled: boolean) => filled ? (
    <svg data-ic="heart" data-ic-on="true" viewBox="0 0 24 24" fill="currentColor" stroke="currentColor" strokeWidth="1" strokeLinecap="round" strokeLinejoin="round"><path d="M20.84 4.61a5.5 5.5 0 00-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 00-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 000-7.78z" /></svg>
  ) : (
    <svg data-ic="heart" data-ic-on="false" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M20.84 4.61a5.5 5.5 0 00-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 00-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 000-7.78z" /></svg>
  )


  if (!playlist) {
    return (
      <div className="liked-view-container playlist-view">
        <div className="empty-state">
          <div className="empty-title">{t('views.playlist.notFound')}</div>
          <div className="empty-text">{t('views.playlist.notFoundText')}</div>
        </div>
      </div>
    )
  }

  return (
    <div className="liked-view-container playlist-view" onScroll={() => isContextMenuOpen && closeContextMenu()}>
      <div
        className={cx('hero', hasBanner && 'has-banner')}
        style={!hasBanner && playlist.color ? { background: `linear-gradient(135deg, ${playlist.color}66 0%, var(--panel) 60%)` } : undefined}
      >
        {hasBanner && playlist.banner && <BannerLayers banner={playlist.banner} />}
        <div className="hero-top">
          {playlist.cover ? <SafeImage className="hero-cover-img" src={playlist.cover} alt="" /> : <div className="hero-icon hero-icon-ph"><CoverPlaceholder playlist={playlist} /></div>}
          <div className="hero-info">
            <div className="hero-label">{t('views.playlist.label')}</div>
            <h1 className="hero-title">{playlist.name}</h1>
            <div className="hero-meta">
              <div className="hero-meta-item">
                <svg data-ic="note" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><path d="M9 18V5l12-2v13" /><circle cx="6" cy="18" r="3" /><circle cx="18" cy="16" r="3" /></svg>
                <span>{t('views.tracks.totalTracks', { n: items.length })}</span>
              </div>
              <div className="hero-meta-dot"></div>
              <div className="hero-meta-item">
                <svg data-ic="clock" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"><circle cx="12" cy="12" r="10" /><polyline points="12 6 12 12 16 14" /></svg>
                <span>{formatTotal(totalSec)}</span>
              </div>
            </div>
          </div>
        </div>
        <div className="hero-actions">
          <button className="btn-play-all" onClick={() => items.length > 0 && onSelectTrack(items[0], items)}>
            <svg data-ic="play" viewBox="0 0 24 24" fill="currentColor"><polygon points="6,3 20,12 6,21" /></svg>
            {t('views.playlist.playAll')}
          </button>
          <div className={cx('hero-right', selectedCount > 0 && 'selbar-host')}>
          <SelectionBar
            actions={selActions}
            blocked={isPlaylistModalOpen || isContextMenuOpen || isAddTracksOpen || editingTrack !== null || detailsTrackId !== null}
          />
          {/* Сортировка сверху, под ней — добавление треков; сортировка видна и с выделением */}
          <div className="hero-tools">
            <SortSelect
              label={t('views.liked.sort')}
              value={currentSort}
              onChange={handleSort}
              options={[
                { value: 'default', label: t('sort.playlistOrder'), icon: sortIcons.order },
                { value: 'name-az', label: t('sort.nameAz'), icon: sortIcons.nameAsc, group: t('sort.groupName') },
                { value: 'name-za', label: t('sort.nameZa'), icon: sortIcons.nameDesc, group: t('sort.groupName') },
                { value: 'dur-desc', label: t('sort.durDesc'), icon: sortIcons.durDesc, group: t('sort.groupDuration') },
                { value: 'dur-asc', label: t('sort.durAsc'), icon: sortIcons.durAsc, group: t('sort.groupDuration') },
              ]}
            />
            {selectedCount === 0 && onAddToPlaylist && (
              <button className="btn btn-primary hero-add-tracks" onClick={() => setIsAddTracksOpen(true)}>
                <svg data-ic="plus" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round">
                  <line x1="12" y1="5" x2="12" y2="19" /><line x1="5" y1="12" x2="19" y2="12" />
                </svg>
                {t('views.playlist.addTracks')}
              </button>
            )}
          </div>
          </div>
        </div>
      </div>
      <div className={`track-list-container ${selectionMode ? 'selecting' : ''}`}>
        {items.length === 0 ? (
          <div className="empty-state">
            <div className="empty-title">{t('views.playlist.emptyTitle')}</div>
            <div className="empty-text">{t('views.playlist.emptyText')}</div>
          </div>
        ) : (
          items.map((track, idx) => {
            const speed = track.playbackRate ?? 1
            return (
              <div
                key={track.id}
                className={cx('track-row', selectedTrackIds.has(track.id) && 'selected', playingTrackId === track.id && 'playing', flashingTrackId === track.id && 'flash')}
                style={{ animationDelay: `${Math.min(idx * 25, 400)}ms` }}
                onClick={(e) => { if (e.shiftKey || selectionMode) toggleSelection(track.id, e.shiftKey); else { setSelectionAnchor(track.id); onSelectTrack(track, items) } }}
                onContextMenu={(e) => openContextMenu(e, track.id)}
              >
                <span className={`tr-playing-bar ${playingTrackId === track.id ? 'active' : ''}`} aria-hidden="true" />
                <span className="tr-num">{idx + 1}</span>
                <div className={`tr-checkbox ${selectedTrackIds.has(track.id) ? 'checked' : ''}`} onClick={(e) => { e.stopPropagation(); toggleSelection(track.id, e.shiftKey) }}>
                  <svg data-ic="check" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="3" strokeLinecap="round" strokeLinejoin="round"><polyline points="20 6 9 17 4 12" /></svg>
                </div>
                <div className="tr-info">
                  <div className="tr-cover">{track.cover ? <SafeImage src={track.cover} alt="" /> : <CoverPlaceholder track={track} />}</div>
                  <div className="tr-text">
                    <div className="tr-title">{track.title}</div>
                    <div className="tr-artist">{track.artist || t('views.nowPlaying.unknownArtist')}</div>
                  </div>
                </div>
                <span className="tr-dur">
                  {onAddToQueue && <QueueAddButton onAdd={() => onAddToQueue([track.id])} />}
                  {speed !== 1 && <span className="speed-badge">{String(Math.round(speed * 100) / 100)}×</span>}
                  {track.duration}
                </span>
                <button
                  className={cx('tr-like-btn', track.liked && 'liked', animatingLikeId === track.id && 'pop')}
                  onClick={(e) => { e.stopPropagation(); toggleLike(track.id) }}
                  title={track.liked ? t('views.tracks.likeRemove') : t('views.tracks.likeAdd')}
                >
                  {heartSVG(!!track.liked)}
                </button>
                <button className="tr-menu-btn" onClick={(e) => openContextMenu(e, track.id)} title={t('common.more')}>
                  <svg data-ic="more-v" viewBox="0 0 24 24" fill="currentColor"><circle cx="12" cy="5" r="1.5" /><circle cx="12" cy="12" r="1.5" /><circle cx="12" cy="19" r="1.5" /></svg>
                </button>
              </div>
            )
          })
        )}
      </div>
      {createPortal(
        <div ref={contextMenuRef} className={cx('context-menu', isContextMenuOpen && 'open', contextMenu.isMeasuring && 'measuring')} style={{ left: contextMenu.pos.x, top: contextMenu.pos.y }}>
          {ctxOnSelection ? (
            <SelectionMenuItems a={selActions} full itemClass="context-item" dividerClass="dropdown-divider"
              dangerClass="danger" onPick={closeContextMenu} />
          ) : (<>
          <button className="context-item" onClick={() => runContextAction(enterSelectionMode)}>
            <svg data-ic="check-square" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round"><polyline points="9 11 12 14 22 4" /><path d="M21 12v7a2 2 0 01-2 2H5a2 2 0 01-2-2V5a2 2 0 012-2h11" /></svg>
            {t('views.tracks.ctxSelect')}
          </button>
          <button className="context-item" onClick={() => openEditAt('track')}>
            <svg data-ic="edit" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M12 20h9" /><path d="M16.5 3.5a2.121 2.121 0 013 3L7 19l-4 1 1-4L16.5 3.5z" /></svg>
            {t('common.edit')}
          </button>
          <TrackEditMenuItems itemClass="context-item" onPick={openEditAt} />
          <button className="context-item" onClick={() => runContextAction((id) => openPlaylistModal([id]))}>
            <svg data-ic="folder" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round"><path d="M22 19a2 2 0 01-2 2H4a2 2 0 01-2-2V5a2 2 0 012-2h5l2 3h9a2 2 0 012 2z" /></svg>
            {t('views.tracks.addToPlaylist')}
          </button>
          {onAddToQueue && (
            <button className="context-item" onClick={() => runContextAction((id) => onAddToQueue([id]))}>
              <QueueIcon />
              {t('queue.add')}
            </button>
          )}
          <div className="dropdown-divider"></div>
          
          {/* ЕДИНСТВЕННАЯ КНОПКА "ПОДРОБНЕЕ" */}
          <button className="context-item" onClick={() => runContextAction(setDetailsTrackId)}>
            <svg data-ic="info" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round"><circle cx="12" cy="12" r="10" /><line x1="12" y1="16" x2="12" y2="12" /><line x1="12" y1="8" x2="12.01" y2="8" /></svg>
            {t('common.details')}
          </button>
          
          <div className="dropdown-divider"></div>
          <button className="context-item" onClick={() => runContextAction(toggleLike)}>
            {heartSVG(!!contextTrack?.liked)}
            {contextTrack?.liked ? t('views.tracks.likeRemove') : t('views.tracks.likeAdd')}
          </button>
          <div className="dropdown-divider"></div>
          <button className="context-item danger" onClick={() => runContextAction((id) => onRemoveFromPlaylist?.(playlist.id, [id]))}>
            <svg data-ic="trash" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round"><polyline points="3 6 5 6 21 6" /><path d="M19 6v14a2 2 0 01-2 2H7a2 2 0 01-2-2V6m3 0V4a2 2 0 012-2h4a2 2 0 012 2v2" /><line x1="10" y1="11" x2="10" y2="17" /><line x1="14" y1="11" x2="14" y2="17" /></svg>
            {t('views.playlist.remove')}
          </button>
          </>)}
        </div>,
        document.body
      )}

      {isPlaylistModalOpen && createPortal(
        <div className="modal-overlay open" onClick={(e) => e.target === e.currentTarget && closePlaylistModal()}>
          <div className="modal" onClick={(e) => e.stopPropagation()}>
            <div className="modal-title">{t('views.tracks.playlistModalTitle')}</div>
            <div className="modal-subtitle">{t('views.tracks.playlistModalSubtitle')}</div>
            <div className={`playlist-list-wrapper ${playlistScrollPos === 'top' ? 'scrolled-top' : ''} ${playlistScrollPos === 'bottom' ? 'scrolled-bottom' : ''}`}>
              <div className="playlist-list-fade-top" />
              <div className="playlist-list" style={{ position: 'relative' }} onScroll={handlePlaylistScroll}>
                {otherPlaylists.length === 0 ? (
                  <div className="empty-state">{t('views.tracks.noPlaylists')}</div>
                ) : (
                  otherPlaylists.map((pl) => (
                    <div key={pl.id} className={`playlist-item ${selectedPlaylistId === pl.id ? 'selected' : ''}`} onClick={() => setSelectedPlaylistId(pl.id)}>
                      <div className="playlist-cover">{pl.cover ? <SafeImage src={pl.cover} alt="" /> : <CoverPlaceholder playlist={pl} />}</div>
                      <div className="playlist-info">
                        <div className="playlist-name">{pl.name}</div>
                        <div className="playlist-count">{t('views.tracks.totalTracks', { n: pl.trackIds.length })}</div>
                      </div>
                    </div>
                  ))
                )}
              </div>
              <div className="playlist-list-fade-bottom" />
            </div>
            {onCreatePlaylist && (
              <div style={inlineRow}>
                <input
                  style={inlineInput}
                  placeholder={t('views.tracks.newPlaylist')}
                  value={newPlaylistName}
                  onChange={(e) => setNewPlaylistName(e.target.value)}
                  onKeyDown={(e) => { if (e.key === 'Enter') { e.preventDefault(); createAndSelect() } }}
                />
                <button
                  style={inlineButton}
                  onClick={createAndSelect}
                  disabled={!newPlaylistName.trim()}
                >
                  {t('common.create')}
                </button>
              </div>
            )}
            <div className="modal-actions">
              <button className="btn" onClick={closePlaylistModal}>{t('common.cancel')}</button>
              <button
                className="btn btn-primary"
                onClick={handlePlaylistConfirm}
                disabled={selectedPlaylistId === null}
              >
                {t('common.add')}
              </button>
            </div>
          </div>
        </div>,
        document.body
      )}
      
      <TrackEditModal track={editingTrack} initialSection={editSection} onClose={() => setEditingTrack(null)} onSave={handleEditSave} tracks={tracks} />

      {onAddToPlaylist && (
        <AddTracksModal
          open={isAddTracksOpen}
          playlist={playlist}
          tracks={tracks}
          onClose={() => setIsAddTracksOpen(false)}
          onAdd={(ids) => onAddToPlaylist(ids, playlist.id)}
          onImport={onImportTracks}
        />
      )}      
      <TrackDetailsModal 
        track={detailsTrack} 
        onClose={() => setDetailsTrackId(null)}
        onCopyTitle={onCopyTitle}
        onCopyArtist={onCopyArtist}
        onCopyPath={onCopyPath}
        onRevealInDir={onRevealInDir}
      />
    </div>
  )
}