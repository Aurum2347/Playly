/* «Сохранить с эффектами»: в файл WAV или отдельным треком библиотеки. Прогресс и отмена */
import { useEffect, useRef, useState } from 'react'
import { save } from '@tauri-apps/plugin-dialog'
import { useI18n } from '../../i18n'
import { type EffectsSettings, isActive, safeFileName } from '../../lib/effects/model'
import { MAX_RENDER_SECONDS, RenderCancelled, type RenderStage, RenderTooLong } from '../../lib/effects/render'
import { effectsLibrary, saveEffectsAs, saveEffectsVersion } from '../../lib/effects/library'

interface Props {
  trackId: number
  path: string
  title: string
  fx: EffectsSettings
  /* «Slowed + Reverb» */
  label: string
}

type Job = { kind: 'file' | 'version'; fraction: number; stage: RenderStage }
type Message = { kind: 'ok' | 'error'; text: string }

const baseName = (p: string) => p.split(/[\\/]/).pop() ?? p

export default function EffectsExport({ trackId, path, title, fx, label }: Props) {
  const { t } = useI18n()
  const [job, setJob] = useState<Job | null>(null)
  const [message, setMessage] = useState<Message | null>(null)
  const abortRef = useRef<AbortController | null>(null)
  /* Ушли из раздела посреди сохранения — отменяем, временный файл удалится */
  useEffect(() => () => abortRef.current?.abort(), [])
  const ready = isActive(fx)

  const describe = (e: unknown): Message => {
    if (e instanceof RenderCancelled) return { kind: 'ok', text: t('effects.export.cancelled') }
    if (e instanceof RenderTooLong) return { kind: 'error', text: t('effects.export.tooLong', { min: MAX_RENDER_SECONDS / 60 }) }
    const text = e instanceof Error ? e.message : String(e)
    return { kind: 'error', text: t('effects.export.failed', { error: text }) }
  }

  const run = async (kind: Job['kind']) => {
    if (job) return
    if (!ready) { setMessage({ kind: 'error', text: t('effects.export.nothing') }); return }
    /* Имя файла — по названию трека в библиотеке, без исполнителя */
    const name = safeFileName(`${effectsLibrary()?.getTrack(trackId)?.title || title} (${label})`)
    let target: string | null = null
    if (kind === 'file') {
      const picked = await save({ defaultPath: `${name}.wav`, filters: [{ name: t('effects.export.filter'), extensions: ['wav'] }] })
      if (!picked) return
      /* Диалог GTK не дописывает расширение сам */
      target = /\.wav$/i.test(picked) ? picked : `${picked}.wav`
    } else if (!effectsLibrary()) {
      setMessage({ kind: 'error', text: t('effects.export.noLibrary') })
      return
    }
    const abort = new AbortController()
    abortRef.current = abort
    setMessage(null)
    setJob({ kind, fraction: 0, stage: 'decode' })
    const common = {
      trackId, path, title, fx, label, signal: abort.signal,
      onProgress: (fraction: number, stage: RenderStage) => {
        if (!abort.signal.aborted) setJob({ kind, fraction, stage })
      },
    }
    try {
      if (target) {
        const done = await saveEffectsAs({ ...common, target })
        if (abort.signal.aborted) return
        setMessage({ kind: 'ok', text: t(done.tagged ? 'effects.export.saved' : 'effects.export.savedNoTags', { name: baseName(done.path) }) })
      } else {
        const done = await saveEffectsVersion(common)
        setMessage({ kind: 'ok', text: t('effects.export.versionAdded', { name: baseName(done.path).replace(/\.wav$/i, '') }) })
      }
    } catch (e) {
      setMessage(describe(e))
    } finally {
      if (abortRef.current === abort) abortRef.current = null
      setJob(null)
    }
  }

  const pct = job ? Math.round(Math.min(1, Math.max(0, job.fraction)) * 100) : 0
  return (
    <section className="tew-card fx-export" aria-labelledby="fxExportTitle" aria-busy={!!job}>
      <h3 id="fxExportTitle" className="tew-card-title">{t('effects.export.title')}</h3>
      <p className="tem-hint fx-export-hint">{t('effects.export.hint')}</p>
      <div className="fx-export-actions">
        <button type="button" className="btn btn-primary" disabled={!!job || !ready} onClick={() => void run('file')}>
          {t('effects.export.saveAs')}
        </button>
        <button type="button" className="btn" disabled={!!job || !ready} onClick={() => void run('version')}>
          {t('effects.export.saveVersion')}
        </button>
      </div>
      <p className="tem-hint">{ready ? t('effects.export.versionHint') : t('effects.export.nothing')}</p>
      {job && (
        <div className="fx-progress-row">
          <div className="fx-progress" role="progressbar" aria-valuemin={0} aria-valuemax={100} aria-valuenow={pct} aria-label={t(`effects.export.${job.stage}`)}>
            <span className="fx-progress-fill" style={{ width: `${pct}%` }} />
          </div>
          <span className="fx-progress-text">{t(`effects.export.${job.stage}`)} {pct}%</span>
          <button type="button" className="btn" onClick={() => abortRef.current?.abort()}>{t('effects.export.cancel')}</button>
        </div>
      )}
      {message && (
        <div className={`fx-message ${message.kind === 'error' ? 'is-error' : ''}`} role={message.kind === 'error' ? 'alert' : 'status'} dir="auto">
          {message.text}
        </div>
      )}
    </section>
  )
}
