/* ===== Окна набора треков .playly: экспорт, просмотр, импорт и отмена ===== */
import { useCallback, useEffect, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import { invoke } from '@tauri-apps/api/core'
import { listen } from '@tauri-apps/api/event'
import { audioDir, join } from '@tauri-apps/api/path'
import { save } from '@tauri-apps/plugin-dialog'
import { useI18n } from '../i18n'
import type { Track } from '../App'
import { notify, reportError } from '../lib/feedback'
import { ensureCoversDir } from '../lib/trackLoader'
import {
  PACK_EXPORT_EVENT, PACK_EXT, PACK_OPEN_EVENT, PACK_UNDO_EVENT, exportItems, loadLastImport, packApi,
  safeFileName, saveLastImport, splitPack, type PackManifest, type PackTrack,
} from '../lib/pack'

interface Props {
  tracks: Track[]
  libraryFolder: string
  addTracksFromPaths: (paths: string[]) => Promise<number[]>
  createPlaylist: (name: string) => number
  addToPlaylist: (trackIds: number[], playlistId: number) => void
  deleteTracks: (ids: number[]) => void
  deletePlaylist: (id: number) => void
}

interface Preview {
  path: string
  manifest: PackManifest
  fresh: PackTrack[]
  present: PackTrack[]
}

function errKey(e: unknown, fallback: string) {
  const s = String(e)
  if (s.includes('notPack')) return 'packNotPack'
  if (s.includes('newerPack')) return 'packNewer'
  return fallback
}

export default function PackHost({ tracks, libraryFolder, addTracksFromPaths, createPlaylist, addToPlaylist, deleteTracks, deletePlaylist }: Props) {
  const { t } = useI18n()
  const tracksRef = useRef(tracks)
  useEffect(() => { tracksRef.current = tracks }, [tracks])
  const [busy, setBusy] = useState<string | null>(null)
  const [progress, setProgress] = useState(0)
  const [preview, setPreview] = useState<Preview | null>(null)
  const [toPlaylist, setToPlaylist] = useState(true)
  const [playlistName, setPlaylistName] = useState('')
  const [result, setResult] = useState<{ n: number; dir: string } | null>(null)

  useEffect(() => {
    const un = listen<{ done: number; total: number }>('pack-progress', (e) => {
      const { done, total } = e.payload
      setProgress(total > 0 ? Math.min(100, Math.round((done / total) * 100)) : 0)
    })
    return () => { void un.then((f) => f()) }
  }, [])

  const doExport = useCallback(async (trackIds: number[], name?: string) => {
    const set = new Set(trackIds)
    const list = tracksRef.current.filter((tr) => set.has(tr.id))
    if (list.length === 0) return
    const title = name || (list.length === 1 ? `${list[0].artist ? list[0].artist + ' - ' : ''}${list[0].title}` : t('pack.defaultName'))
    const picked = await save({ defaultPath: safeFileName(title) + '.' + PACK_EXT, filters: [{ name: t('pack.filter'), extensions: [PACK_EXT] }] })
    if (!picked) return
    /* Диалог GTK не дописывает расширение из фильтра сам */
    const dest = picked.toLowerCase().endsWith('.' + PACK_EXT) ? picked : picked + '.' + PACK_EXT
    setBusy(t('pack.exporting'))
    setProgress(0)
    try {
      const n = await packApi.exportPack(dest, exportItems(list, await ensureCoversDir()), name || null, name || null)
      notify('packExported', { n, name: dest.split(/[\\/]/).pop() })
    } catch (e) {
      reportError('packExportFailed', e)
    } finally {
      setBusy(null)
    }
  }, [t])

  const doOpen = useCallback(async (path: string) => {
    try {
      const manifest = await packApi.peek(path)
      const { fresh, present } = splitPack(manifest.tracks, tracksRef.current)
      setPreview({ path, manifest, fresh, present })
      setToPlaylist(true)
      setPlaylistName(manifest.playlist || manifest.title || t('pack.defaultName'))
      setResult(null)
    } catch (e) {
      reportError(errKey(e, 'packImportFailed'), e)
    }
  }, [t])

  const doUndo = useCallback(async () => {
    const last = loadLastImport()
    if (!last) return
    deleteTracks(last.trackIds)
    if (last.playlistId !== null) deletePlaylist(last.playlistId)
    await packApi.removeFiles(last.files).catch(() => 0)
    saveLastImport(null)
    setResult(null)
    setPreview(null)
    notify('packUndone')
  }, [deleteTracks, deletePlaylist])

  useEffect(() => {
    const onExport = (e: Event) => {
      const d = (e as CustomEvent<{ trackIds: number[]; name?: string }>).detail
      void doExport(d.trackIds, d.name)
    }
    const onOpen = (e: Event) => void doOpen((e as CustomEvent<{ path: string }>).detail.path)
    const onUndo = () => void doUndo()
    window.addEventListener(PACK_EXPORT_EVENT, onExport)
    window.addEventListener(PACK_OPEN_EVENT, onOpen)
    window.addEventListener(PACK_UNDO_EVENT, onUndo)
    return () => {
      window.removeEventListener(PACK_EXPORT_EVENT, onExport)
      window.removeEventListener(PACK_OPEN_EVENT, onOpen)
      window.removeEventListener(PACK_UNDO_EVENT, onUndo)
    }
  }, [doExport, doOpen, doUndo])

  /* Двойной клик по .playly: файл приходит аргументом запуска или из второго экземпляра */
  useEffect(() => {
    void invoke<string | null>('pack_launch_file').then((p) => { if (p) void doOpen(p) }).catch(() => {})
    const un = listen<string>('pack-open', (e) => void doOpen(e.payload))
    return () => { void un.then((f) => f()) }
  }, [doOpen])

  const doImport = async () => {
    if (!preview || preview.fresh.length === 0) return
    setBusy(t('pack.importing'))
    setProgress(0)
    try {
      const root = libraryFolder || (await join(await audioDir(), 'Playly'))
      const dir = await join(root, safeFileName(preview.manifest.title || preview.manifest.playlist || t('pack.defaultName')))
      const files = await packApi.importPack(preview.path, dir, preview.fresh.map((p) => p.path))
      const ids = await addTracksFromPaths(files)
      let playlistId: number | null = null
      if (toPlaylist && ids.length > 0) {
        playlistId = createPlaylist(playlistName.trim() || t('pack.defaultName'))
        addToPlaylist(ids, playlistId)
      }
      saveLastImport({ files, trackIds: ids, playlistId })
      setResult({ n: ids.length, dir })
    } catch (e) {
      reportError(errKey(e, 'packImportFailed'), e)
      setPreview(null)
    } finally {
      setBusy(null)
    }
  }

  return (
    <>
      {busy && createPortal(
        <div className="modal-overlay open">
          <div className="modal">
            <div className="modal-title">{busy}</div>
            <div className="modal-text">{progress}%</div>
            <div style={{ height: 6, borderRadius: 3, background: 'rgba(255,255,255,0.12)', overflow: 'hidden' }}>
              <div style={{ width: `${progress}%`, height: '100%', background: 'var(--accent, #8b5cf6)', transition: 'width .2s' }} />
            </div>
          </div>
        </div>,
        document.body
      )}
      {preview && !busy && createPortal(
        <div className="modal-overlay open" onClick={(e) => e.target === e.currentTarget && setPreview(null)}>
          <div className="modal" onClick={(e) => e.stopPropagation()}>
            <div className="modal-title">{preview.manifest.title || t('pack.title')}</div>
            {result ? (
              <>
                <div className="modal-text">{t('pack.done', { n: result.n })}</div>
                <div className="modal-text" style={{ wordBreak: 'break-all', opacity: 0.7 }}>{t('pack.folder', { dir: result.dir })}</div>
                <div className="modal-actions">
                  <button className="btn" onClick={() => void doUndo()}>{t('pack.undo')}</button>
                  <button className="btn btn-primary" onClick={() => { setPreview(null); setResult(null) }}>{t('pack.close')}</button>
                </div>
              </>
            ) : (
              <>
                {preview.manifest.app && <div className="modal-subtitle">{t('pack.from', { app: preview.manifest.app })}</div>}
                <div className="modal-text">
                  {t('pack.summary', { total: preview.manifest.tracks.length, fresh: preview.fresh.length, present: preview.present.length })}
                </div>
                <div style={{ maxHeight: 220, overflowY: 'auto', margin: '8px 0', fontSize: 13 }}>
                  {preview.manifest.tracks.map((tr) => (
                    <div key={tr.path} style={{ padding: '3px 0', opacity: preview.fresh.includes(tr) ? 1 : 0.45 }}>
                      {tr.artist ? `${tr.artist} — ` : ''}{tr.title}
                    </div>
                  ))}
                </div>
                {preview.fresh.length === 0 ? (
                  <div className="modal-text">{t('pack.nothingNew')}</div>
                ) : (
                  <>
                    <label style={{ display: 'flex', gap: 8, alignItems: 'center', margin: '6px 0' }}>
                      <input type="checkbox" checked={toPlaylist} onChange={(e) => setToPlaylist(e.target.checked)} />
                      {t('pack.toPlaylist')}
                    </label>
                    {toPlaylist && (
                      <input className="input-field" value={playlistName} placeholder={t('pack.playlistName')} maxLength={100}
                        onChange={(e) => setPlaylistName(e.target.value)} style={{ width: '100%' }} />
                    )}
                  </>
                )}
                <div className="modal-actions">
                  <button className="btn" onClick={() => setPreview(null)}>{t('pack.cancel')}</button>
                  {preview.fresh.length > 0 && (
                    <button className="btn btn-primary" onClick={() => void doImport()}>{t('pack.add')}</button>
                  )}
                </div>
              </>
            )}
          </div>
        </div>,
        document.body
      )}
    </>
  )
}
