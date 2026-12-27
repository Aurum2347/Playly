/*
 * «Сейчас играет» в системе и медиаклавиши на Linux — через MPRIS (src-tauri/src/mpris.rs).
 * WebKitGTK для Playly MPRIS не публикует: звук идёт через граф Web Audio, а не через <audio> напрямую.
 * На Windows этим занимается сам WebView2 (navigator.mediaSession в App.tsx) — там хук ничего не делает.
 *
 * Состояние уходит командой mpris_update: при смене трека, паузе, перемотке и раз в несколько секунд
 * (сверка: апплет ведёт позицию сам по часам и скорости, Rust пошлёт Seeked, только если она уехала).
 * Кнопки апплета приходят событием "playly://media-control".
 */

import { useEffect, useRef, useState } from 'react'
import { invoke } from '@tauri-apps/api/core'
import { listen } from '@tauri-apps/api/event'
import { join } from '@tauri-apps/api/path'
import { isLinux } from './platform'
import { ensureCoversDir } from './trackLoader'

export type SystemMediaAction = 'play' | 'pause' | 'toggle' | 'next' | 'previous' | 'stop' | 'seek'

export const MEDIA_CONTROL_EVENT = 'playly://media-control'

/** Системный плеер ведём сами (MPRIS): тогда navigator.mediaSession не нужен */
export const NATIVE_SYSTEM_MEDIA = isLinux

export interface SystemMediaTrack {
  id: number
  title: string
  artist: string
  album: string
  cover?: string | null
  coverFile?: string | null
  /* Трек скрыт в Discord — и в системе вместо названия «Слушает музыку» */
  discordHidden?: boolean
}

export interface SystemMediaOptions {
  /* false — пока приложение не загрузилось: ничего не отправляем */
  enabled: boolean
  track: SystemMediaTrack | null
  /* Название вместо скрытого трека (то же, что в Discord) */
  privateTitle: string
  isPlaying: boolean
  duration: number
  /* Скорость воспроизведения: по ней апплет ведёт позицию */
  rate: number
  /* Меняется при перемотке — позицию надо отправить заново */
  seekTick: number
  getPosition: () => number
  onAction: (action: SystemMediaAction, positionSec?: number) => void
}

/* Чаще не отправляем (перетаскивание полосы перемотки) */
const THROTTLE_MS = 250
/* Сверка позиции, пока играет */
const RESYNC_MS = 5000

interface MediaControlPayload {
  action: SystemMediaAction
  positionSec?: number | null
}

/** Обложка для MPRIS: путь к файлу в covers, data:-URL или asset-URL; blob: переводим в data:-URL */
async function resolveArt(track: SystemMediaTrack): Promise<string | null> {
  if (track.coverFile) {
    try {
      return await join(await ensureCoversDir(), track.coverFile)
    } catch {
      /* ниже попробуем cover */
    }
  }
  const cover = track.cover
  if (!cover) return null
  if (!cover.startsWith('blob:')) return cover
  try {
    const blob = await (await fetch(cover)).blob()
    return await new Promise<string | null>((resolve) => {
      const reader = new FileReader()
      reader.onload = () => resolve(typeof reader.result === 'string' ? reader.result : null)
      reader.onerror = () => resolve(null)
      reader.readAsDataURL(blob)
    })
  } catch {
    return null
  }
}

export function useSystemMedia(opts: SystemMediaOptions): void {
  const { enabled, track, privateTitle, isPlaying, duration, rate, seekTick } = opts
  const active = NATIVE_SYSTEM_MEDIA && enabled
  const hidden = track?.discordHidden === true

  /* Колбэки — через ref: App пересоздаёт их, а подписку и таймеры трогать незачем */
  const getPositionRef = useRef(opts.getPosition)
  const onActionRef = useRef(opts.onAction)
  useEffect(() => {
    getPositionRef.current = opts.getPosition
    onActionRef.current = opts.onAction
  })

  /* Обложка считается асинхронно; ключ — чтобы не показать обложку прошлого трека */
  const coverKey = track && !hidden ? `${track.id}|${track.coverFile ?? ''}|${track.cover ?? ''}` : ''
  const [art, setArt] = useState<{ key: string; url: string | null }>({ key: '', url: null })
  useEffect(() => {
    if (!active || !track || !coverKey) return
    let alive = true
    void resolveArt(track).then((url) => {
      if (alive) setArt({ key: coverKey, url })
    })
    return () => {
      alive = false
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps -- трек целиком не нужен: coverKey покрывает обложку
  }, [active, coverKey])
  const artUrl = art.key === coverKey ? art.url : null

  const title = track ? (hidden ? privateTitle : track.title) : ''
  const artist = track && !hidden ? track.artist : ''
  const album = track && !hidden ? track.album : ''
  const trackId = track?.id ?? null

  /* Отправка с ограничением частоты: последнее состояние уйдёт не позже чем через THROTTLE_MS */
  const lastSentRef = useRef(0)
  const timerRef = useRef<ReturnType<typeof setTimeout> | null>(null)
  useEffect(() => {
    if (!active) return
    const send = () => {
      timerRef.current = null
      lastSentRef.current = Date.now()
      const meta =
        trackId === null
          ? null
          : { id: trackId, title, artist, album, artUrl, durationSec: Number.isFinite(duration) ? Math.max(0, duration) : 0 }
      let positionSec = 0
      try {
        positionSec = Math.max(0, getPositionRef.current() || 0)
      } catch {
        /* позиция неизвестна — с начала */
      }
      invoke('mpris_update', { meta, playing: isPlaying && trackId !== null, positionSec, rate: rate > 0 ? rate : 1 }).catch(
        () => {}
      )
    }
    const wait = THROTTLE_MS - (Date.now() - lastSentRef.current)
    if (timerRef.current) clearTimeout(timerRef.current)
    if (wait <= 0) send()
    else timerRef.current = setTimeout(send, wait)
    const resync = isPlaying ? setInterval(send, RESYNC_MS) : null
    return () => {
      if (resync) clearInterval(resync)
      if (timerRef.current) {
        clearTimeout(timerRef.current)
        timerRef.current = null
      }
    }
  }, [active, trackId, title, artist, album, artUrl, isPlaying, duration, rate, seekTick])

  /* Кнопки апплета и медиаклавиши */
  useEffect(() => {
    if (!active) return
    let unlisten: (() => void) | null = null
    let alive = true
    listen<MediaControlPayload>(MEDIA_CONTROL_EVENT, (e) => {
      const { action, positionSec } = e.payload ?? {}
      if (!action) return
      onActionRef.current(action, typeof positionSec === 'number' ? positionSec : undefined)
    })
      .then((f) => {
        if (alive) unlisten = f
        else f()
      })
      .catch(() => {})
    return () => {
      alive = false
      unlisten?.()
    }
  }, [active])
}
