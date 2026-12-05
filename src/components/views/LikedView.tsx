import SafeImage from '../SafeImage'
import { useState, useEffect, useMemo } from 'react'
import { createPortal } from 'react-dom'
import type { Track, Playlist } from '../../App'
import TrackEditModal from './TrackEditModal'
import TrackDetailsModal from './TrackDetailsModal'
import type { TrackUpdates } from './TrackEditModal'
import { useI18n } from '../../i18n'
import { requestPackExport } from '../../lib/pack'
import SortSelect from '../SortSelect'
import { sortIcons } from '../sortIcons'
import { cx, inlineButton, inlineInput, inlineRow, parseDuration, selectionRange, shuffled, useContextMenu } from './shared'
import './LikedView.css'
import QueueAddButton, { CoverIcon, QueueIcon } from './QueueAddButton'

interface LikedViewProps {
  tracks: Track[]
  playlists: Playlist[]
  onSelectTrack: (track: Track, queue?: Track[]) => void
  playingTrackId?: number | null
  onToggleLike?: (trackId: number, liked: boolean) => void
  onDeleteTracks?: (trackIds: number[]) => void
  onAddToPlaylist?: (trackIds: number[], playlistId: number) => void
  onCreatePlaylist?: (name: string) => number | void
  onEditTrack?: (trackId: number, updates: TrackUpdates) => void
  onCopyTitle?: (trackId: number) => void
  onCopyArtist?: (trackId: number) => void
  onCopyPath?: (trackId: number) => void
  onRevealInDir?: (trackId: number) => void
  /* Добавить в ручную очередь (в порядке списка) */
  onAddToQueue?: (trackIds: number[]) => void
  /* Одна обложка на все выбранные треки; confirm — подтверждение после выбора картинки */
  onSetCovers?: (trackIds: number[], confirm?: (n: number) => boolean) => Promise<void>
}

type SortOption = 'name-az' | 'name-za' | 'dur-desc' | 'dur-asc' | 'date-new' | 'date-old'

export default function LikedView({
  tracks, playlists, onSelectTrack, playingTrackId = null,
  onToggleLike, onDeleteTracks, onAddToPlaylist, onCreatePlaylist, onEditTrack,
  onCopyTitle, onCopyArtist, onCopyPath, onRevealInDir,
  onAddToQueue, onSetCovers,
}: LikedViewProps) {
  const { t, locale } = useI18n()

  const [removingIds, setRemovingIds] = useState<Set<number>>(new Set())
  const [selectedTrackIds, setSelectedTrackIds] = useState<Set<number>>(new Set())
  const [selectionMode, setSelectionMode] = useState(false)
  const [currentSort, setCurrentSort] = useState<SortOption>('date-new')
  /* Порядок id при перемешивании. Фиксируется в момент нажатия кнопки, а не пересчитывается на каждом рендере */
  const [shuffleOrder, setShuffleOrder] = useState<number[] | null>(null)
  const shuffleActive = shuffleOrder !== null
  const [searchQuery, setSearchQuery] = useState('')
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

  const [animatingLikeId, setAnimatingLikeId] = useState<number | null>(null)
  const [editingTrack, setEditingTrack] = useState<Track | null>(null)
  const [detailsTrackId, setDetailsTrackId] = useState<number | null>(null)
  const [flashingTrackId, setFlashingTrackId] = useState<number | null>(null)

  const contextMenu = useContextMenu<number>()

  const formatTotalDuration = (seconds: number) => {
    const h = Math.floor(seconds / 3600)
    const m = Math.floor((seconds % 3600) / 60)
    if (h > 0) return t('views.liked.durHMin', { h, m })
    return t('views.liked.durM', { m })
  }

  const formatDate = (ts: number) => {
    const d = new Date(ts)
    const now = new Date()
    const diff = now.getTime() - d.getTime()
    if (diff < 60000) return t('views.liked.justNow')
    if (diff < 3600000) return t('views.liked.minAgo', { n: Math.floor(diff / 60000) })
    if (diff < 86400000) return t('views.liked.hAgo', { n: Math.floor(diff / 3600000) })
    if (diff < 604800000) return t('views.liked.dAgo', { n: Math.floor(diff / 86400000) })
    return d.toLocaleDateString(locale, { day: 'numeric', month: 'short' })
  }

  const likedTracks = tracks
  const totalSec = useMemo(() => likedTracks.reduce((sum, t) => sum + parseDuration(t.duration), 0), [likedTracks])
  const latest = useMemo(
    () => (likedTracks.length ? likedTracks.reduce((max, t) => ((t.likedAt || 0) > (max.likedAt || 0) ? t : max)) : null),
    [likedTracks]
  )

  const sortedTracks = useMemo(() => {
    if (shuffleOrder) {
      const rank = new Map(shuffleOrder.map((id, i) => [id, i]))
      /* Треки, лайкнутые уже после перемешивания, идут в конец */
      return [...likedTracks].sort((a, b) => (rank.get(a.id) ?? Infinity) - (rank.get(b.id) ?? Infinity))
    }
    const arr = [...likedTracks]
    switch (currentSort) {
      case 'name-az': arr.sort((a, b) => a.title.localeCompare(b.title)); break
      case 'name-za': arr.sort((a, b) => b.title.localeCompare(a.title)); break
      case 'dur-desc': arr.sort((a, b) => parseDuration(b.duration) - parseDuration(a.duration)); break
      case 'dur-asc': arr.sort((a, b) => parseDuration(a.duration) - parseDuration(b.duration)); break
      case 'date-new': arr.sort((a, b) => (b.likedAt || 0) - (a.likedAt || 0)); break
      case 'date-old': arr.sort((a, b) => (a.likedAt || 0) - (b.likedAt || 0)); break
    }
    return arr
  }, [likedTracks, shuffleOrder, currentSort])

  const q = searchQuery.trim().toLowerCase()
  const filteredTracks = useMemo(
    () => (q ? sortedTracks.filter((t) => t.title.toLowerCase().includes(q) || t.artist.toLowerCase().includes(q)) : sortedTracks),
    [sortedTracks, q]
  )

  const detailsTrack = detailsTrackId !== null ? tracks.find((t) => t.id === detailsTrackId) ?? null : null

  const applyLike = (trackId: number, next: boolean) => {
    setAnimatingLikeId(trackId)
    window.setTimeout(() => setAnimatingLikeId((cur) => (cur === trackId ? null : cur)), 320)
    onToggleLike?.(trackId, next)
  }

  const unlikeAnimated = (trackId: number) => {
    if (removingIds.has(trackId)) return
    setRemovingIds((prev) => new Set(prev).add(trackId))
    window.setTimeout(() => {
      applyLike(trackId, false)
      setRemovingIds((prev) => { const n = new Set(prev); n.delete(trackId); return n })
    }, 220)
  }

  const [selectionAnchor, setSelectionAnchor] = useState<number | null>(null)
  const toggleSelection = (trackId: number, range = false) => {
    if (range) {
      const ids = filteredTracks.map((tr) => tr.id)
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

  const handleUnlikeSelected = () => {
    if (selectedTrackIds.size === 0) return
    Array.from(selectedTrackIds).forEach((id) => unlikeAnimated(id))
    exitSelectionMode()
  }

  const deleteTracks = (ids: number[]) => {
    if (ids.length === 0) return
    const idSet = new Set(ids)
    const rest = new Set([...selectedTrackIds].filter((id) => !idSet.has(id)))
    setSelectedTrackIds(rest)
    if (rest.size === 0) setSelectionMode(false)
    setRemovingIds((prev) => new Set([...prev, ...ids]))
    window.setTimeout(() => {
      onDeleteTracks?.(ids)
      setRemovingIds((prev) => new Set([...prev].filter((id) => !idSet.has(id))))
    }, 220)
  }

  const handleSort = (sort: SortOption) => { setCurrentSort(sort); setShuffleOrder(null) }
  const handleShuffle = () => {
    if (shuffleActive) {
      setShuffleOrder(null)
      setCurrentSort('date-new')
    } else {
      setShuffleOrder(shuffled(likedTracks.map((t) => t.id)))
    }
  }

  const openContextMenu = (e: React.MouseEvent, trackId: number) => contextMenu.open(e, trackId)
  const closeContextMenu = contextMenu.close

  const runContextAction = (action: (id: number) => void) => {
    const id = contextMenu.target
    closeContextMenu()
    if (id !== null) action(id)
  }

  const handleEditSave = (trackId: number, updates: TrackUpdates) => {
    if (Object.keys(updates).length === 0) return
    onEditTrack?.(trackId, updates)
    setFlashingTrackId(trackId)
    window.setTimeout(() => setFlashingTrackId((cur) => (cur === trackId ? null : cur)), 750)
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
  useEffect(() => {
    const onMouseDown = (e: MouseEvent) => {
      const target = e.target as Node
      if (contextMenuRef.current && !contextMenuRef.current.contains(target)) closeContextMenu()
    }
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return
      if (isPlaylistModalOpen) setIsPlaylistModalOpen(false)
      else if (isContextMenuOpen) closeContextMenu()
      else if (selectionMode || selectedCount > 0) { setSelectionAnchor(null); setSelectionMode(false); setSelectedTrackIds(new Set()) }
    }
    document.addEventListener('mousedown', onMouseDown)
    document.addEventListener('keydown', onKeyDown)
    return () => {
      document.removeEventListener('mousedown', onMouseDown)
      document.removeEventListener('keydown', onKeyDown)
    }
  }, [isPlaylistModalOpen, isContextMenuOpen, selectionMode, selectedCount, closeContextMenu, contextMenuRef])

  const heartFilledSVG = (
    <svg data-ic="heart" data-ic-on="true" viewBox="0 0 24 24" fill="currentColor" stroke="currentColor" strokeWidth="1" strokeLinecap="round" strokeLinejoin="round">
      <path d="M20.84 4.61a5.5 5.5 0 00-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 00-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 000-7.78z" />
    </svg>
  )

  const musicIconSVG = (
    <svg data-ic="note" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5">
      <path d="M9 18V5l12-2v13" /> <circle cx="6" cy="18" r="3" /> <circle cx="18" cy="16" r="3" />
    </svg>
  )

  return (
    <div className="liked-view-container" onScroll={() => isContextMenuOpen && closeContextMenu()}>
      <div className="hero">
        <div className="hero-top">
          <div className="hero-icon">
            <svg data-ic="heart" data-ic-on="true" viewBox="0 0 24 24" fill="currentColor" stroke="currentColor" strokeWidth="1" strokeLinecap="round" strokeLinejoin="round">
              <path d="M20.84 4.61a5.5 5.5 0 00-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 00-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 000-7.78z" />
            </svg>
          </div>
          <div className="hero-info">
            <div className="hero-label">{t('views.liked.collection')}</div>
            <h1 className="hero-title">{t('views.liked.title')}</h1>
            <div className="hero-meta">
              <div className="hero-meta-item">
                <svg data-ic="note" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">  <path d="M9 18V5l12-2v13" />  <circle cx="6" cy="18" r="3" />  <circle cx="18" cy="16" r="3" />  </svg>
                <span key={`c${likedTracks.length}`} className="meta-anim">{t('views.tracks.totalTracks', { n: likedTracks.length })}</span>
              </div>
              <div className="hero-meta-dot"></div>
              <div className="hero-meta-item">
                <svg data-ic="clock" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">  <circle cx="12" cy="12" r="10" />  <polyline points="12 6 12 12 16 14" />  </svg>
                <span key={`d${totalSec}`} className="meta-anim">{formatTotalDuration(totalSec)}</span>
              </div>
              <div className="hero-meta-dot"></div>
              <div className="hero-meta-item">
                <svg data-ic="calendar" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">  <rect x="3" y="4" width="18" height="18" rx="2" />  <line x1="16" y1="2" x2="16" y2="6" />  <line x1="8" y1="2" x2="8" y2="6" />  <line x1="3" y1="10" x2="21" y2="10" />  </svg>
                <span key={`u${latest?.likedAt || 0}`} className="meta-anim">{latest ? formatDate(latest.likedAt || 0) : t('views.liked.notAdded')}</span>
              </div>
            </div>
          </div>
        </div>
        <div className="hero-actions">
          <button className="btn-play-all" onClick={() => sortedTracks.length > 0 && onSelectTrack(sortedTracks[0], sortedTracks)}>
            <svg data-ic="play" viewBox="0 0 24 24" fill="currentColor">  <polygon points="6,3 20,12 6,21" />  </svg>
            {t('views.liked.playAll')}
          </button>
          <button className={`btn-shuffle ${shuffleActive ? 'active' : ''}`} onClick={handleShuffle} title={t('views.liked.shuffle')}>
            <svg data-ic="shuffle" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round">
              <polyline points="16 3 21 3 21 8" />  <line x1="4" y1="20" x2="21" y2="3" />  <polyline points="21 16 21 21 16 21" />  <line x1="15" y1="15" x2="21" y2="21" />  <line x1="4" y1="4" x2="9" y2="9" />
            </svg>
          </button>
        </div>
      </div>

      <div className="view-header">
        <div className="header-actions">
            <div className={`selection-actions ${selectedTrackIds.size > 0 ? 'visible' : ''}`}>
              <button title={t('views.liked.unlikeSelected', { n: selectedTrackIds.size })} className="btn btn-danger" onClick={handleUnlikeSelected}>
                <svg data-ic="heart" data-ic-on="false" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                  <path d="M20.84 4.61a5.5 5.5 0 00-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 00-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 000-7.78z" />
                </svg>
                <span className="sel-label">{t('views.liked.unlikeSelected', { n: selectedTrackIds.size })}</span>
              </button>
              <button title={t('views.liked.toPlaylist')} className="btn" onClick={() => openPlaylistModal(Array.from(selectedTrackIds))}>
                <svg data-ic="folder-plus" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round">
                  <path d="M22 19a2 2 0 01-2 2H4a2 2 0 01-2-2V5a2 2 0 012-2h5l2 3h9a2 2 0 012 2z" /><line x1="12" y1="11" x2="12" y2="17" /><line x1="9" y1="14" x2="15" y2="14" />
                </svg>
                <span className="sel-label">{t('views.liked.toPlaylist')}</span>
              </button>
            {onAddToQueue && (
              <button title={t('queue.addSelected')} className="btn" onClick={() => { onAddToQueue(filteredTracks.map((tr) => tr.id).filter((id) => selectedTrackIds.has(id))); exitSelectionMode() }}>
                <QueueIcon />
                <span className="sel-label">{t('queue.addSelected')}</span>
              </button>
            )}
            <button title={t('pack.share')} className="btn" onClick={() => { requestPackExport(filteredTracks.map((tr) => tr.id).filter((id) => selectedTrackIds.has(id)), undefined); exitSelectionMode() }}>
              <svg data-ic="share" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M4 12v8a2 2 0 002 2h12a2 2 0 002-2v-8" /><polyline points="16 6 12 2 8 6" /><line x1="12" y1="2" x2="12" y2="15" /></svg>
              <span className="sel-label">{t('pack.share')}</span>
            </button>
            {onSetCovers && (
              <button title={t('views.tracks.setCover')} className="btn" onClick={() => { void onSetCovers(filteredTracks.map((tr) => tr.id).filter((id) => selectedTrackIds.has(id)), (n) => window.confirm(t('views.tracks.confirmSetCovers', { n }))).then(() => exitSelectionMode()) }}>
                <CoverIcon />
                <span className="sel-label">{t('views.tracks.setCover')}</span>
              </button>
            )}
            </div>
          {/* С выделением сортировки нет, как и в «Все треки»: место шапки - панели выделения */}
          {selectedTrackIds.size === 0 && (
            <SortSelect
              label={t('views.liked.sort')}
              value={shuffleActive ? null : currentSort}
              placeholder={t('sort.shuffled')}
              onChange={handleSort}
              options={[
                { value: 'date-new', label: t('sort.addedNew'), icon: sortIcons.dateNew, group: t('sort.groupAdded') },
                { value: 'date-old', label: t('sort.addedOld'), icon: sortIcons.dateOld, group: t('sort.groupAdded') },
                { value: 'name-az', label: t('sort.nameAz'), icon: sortIcons.nameAsc, group: t('sort.groupName') },
                { value: 'name-za', label: t('sort.nameZa'), icon: sortIcons.nameDesc, group: t('sort.groupName') },
                { value: 'dur-desc', label: t('sort.durDesc'), icon: sortIcons.durDesc, group: t('sort.groupDuration') },
                { value: 'dur-asc', label: t('sort.durAsc'), icon: sortIcons.durAsc, group: t('sort.groupDuration') },
              ]}
            />
          )}
        </div>
      </div>

      <div className={`search-wrap ${searchQuery ? 'active' : ''}`}>
        <svg data-ic="search" className="search-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
          <circle cx="11" cy="11" r="8" /><line x1="21" y1="21" x2="16.65" y2="16.65" />
        </svg>
        <input
          className="search-input"
          type="text"
          placeholder={t('views.liked.searchPlaceholder')}
          value={searchQuery}
          onChange={(e) => setSearchQuery(e.target.value)}
        />
        {searchQuery && (
          <>
            <span key={filteredTracks.length} className="search-count">{filteredTracks.length}</span>
            <button className="search-clear" onClick={() => setSearchQuery('')} title={t('common.clear')}>
              <svg data-ic="close" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round"><line x1="18" y1="6" x2="6" y2="18" /><line x1="6" y1="6" x2="18" y2="18" /></svg>
            </button>
          </>
        )}
      </div>

      <div className={`track-list-container ${selectionMode ? 'selecting' : ''}`}>
        {sortedTracks.length === 0 ? (
          <div className="empty-state">
            <div className="empty-icon">
              <svg data-ic="heart" data-ic-on="false" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round">
                <path d="M20.84 4.61a5.5 5.5 0 00-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 00-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 000-7.78z" />
              </svg>
            </div>
            <div className="empty-title">{t('views.liked.emptyTitle')}</div>
            <div className="empty-text">{t('views.liked.emptyText')}</div>
          </div>
        ) : filteredTracks.length === 0 ? (
          <div className="empty-state">
            <div className="empty-title">{t('views.liked.notFound')}</div>
            <div className="empty-text">{t('views.liked.notFoundQuery', { q: searchQuery })}</div>
          </div>
        ) : (
          filteredTracks.map((track, idx) => {
            const speed = track.playbackRate ?? 1
            return (
              <div
                key={track.id}
                className={cx(
                  'track-row',
                  selectedTrackIds.has(track.id) && 'selected',
                  playingTrackId === track.id && 'playing',
                  removingIds.has(track.id) && 'removing',
                  flashingTrackId === track.id && 'flash'
                )}
                style={{ animationDelay: `${Math.min(idx * 25, 400)}ms` }}
                onClick={(e) => { if (e.shiftKey || selectionMode) toggleSelection(track.id, e.shiftKey); else { setSelectionAnchor(track.id); onSelectTrack(track, sortedTracks) } }}
                onContextMenu={(e) => openContextMenu(e, track.id)}
              >
                <span className={`tr-playing-bar ${playingTrackId === track.id ? 'active' : ''}`} aria-hidden="true" />
                <span className="tr-num">{idx + 1}</span>
                <div className={`tr-checkbox ${selectedTrackIds.has(track.id) ? 'checked' : ''}`} onClick={(e) => { e.stopPropagation(); toggleSelection(track.id, e.shiftKey) }}>
                  <svg data-ic="check" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="3" strokeLinecap="round" strokeLinejoin="round"><polyline points="20 6 9 17 4 12" /></svg>
                </div>
                <div className="tr-info">
                  <div className="tr-cover">{track.cover ? <SafeImage src={track.cover} alt="" /> : musicIconSVG}</div>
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
                <button className={cx('tr-like-btn', 'liked', animatingLikeId === track.id && 'pop')} onClick={(e) => { e.stopPropagation(); unlikeAnimated(track.id) }} title={t('views.liked.ctxUnlike')}>
                  {heartFilledSVG}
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
        <div 
          ref={contextMenuRef} 
          className={cx('context-menu', isContextMenuOpen && 'open', contextMenu.isMeasuring && 'measuring')} 
          style={{ left: contextMenu.pos.x, top: contextMenu.pos.y }}
        >
          <button className="context-item" onClick={() => runContextAction(enterSelectionMode)}>
            <svg data-ic="check-square" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round"><polyline points="9 11 12 14 22 4" /><path d="M21 12v7a2 2 0 01-2 2H5a2 2 0 01-2-2V5a2 2 0 012-2h11" /></svg>
            {t('views.liked.ctxSelect')}
          </button>
          <button className="context-item" onClick={() => runContextAction((id) => setEditingTrack(tracks.find((t) => t.id === id) ?? null))}>
            <svg data-ic="edit" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M12 20h9" /><path d="M16.5 3.5a2.121 2.121 0 013 3L7 19l-4 1 1-4L16.5 3.5z" /></svg>
            {t('common.edit')}
          </button>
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
          <button className="context-item" onClick={() => runContextAction(unlikeAnimated)}>
            <svg data-ic="heart" data-ic-on="true" viewBox="0 0 24 24" fill="currentColor" stroke="currentColor" strokeWidth="1" strokeLinecap="round" strokeLinejoin="round" style={{ color: 'var(--danger)' }}>
              <path d="M20.84 4.61a5.5 5.5 0 00-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 00-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 000-7.78z" />
            </svg>
            {t('views.liked.ctxUnlike')}
          </button>
          <div className="dropdown-divider"></div>
          <button className="context-item danger" onClick={() => runContextAction((id) => { if (window.confirm(t('views.tracks.confirmDeleteOne'))) deleteTracks([id]) })}>
            <svg data-ic="trash" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round"><polyline points="3 6 5 6 21 6" /><path d="M19 6v14a2 2 0 01-2 2H7a2 2 0 01-2-2V6m3 0V4a2 2 0 012-2h4a2 2 0 012 2v2" /><line x1="10" y1="11" x2="10" y2="17" /><line x1="14" y1="11" x2="14" y2="17" /></svg>
            {t('common.delete')}
          </button>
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
                {playlists.length === 0 ? (
                  <div className="empty-state">{t('views.tracks.noPlaylists')}</div>
                ) : (
                  playlists.map((pl) => (
                    <div key={pl.id} className={`playlist-item ${selectedPlaylistId === pl.id ? 'selected' : ''}`} onClick={() => setSelectedPlaylistId(pl.id)}>
                      <div className="playlist-cover">{pl.cover ? <SafeImage src={pl.cover} alt="" /> : musicIconSVG}</div>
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
                disabled={playlists.length === 0 || selectedPlaylistId === null}
              >
                {t('common.add')}
              </button>
            </div>
          </div>
        </div>,
        document.body
      )}

      <TrackEditModal track={editingTrack} onClose={() => setEditingTrack(null)} onSave={handleEditSave} tracks={tracks} />
      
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