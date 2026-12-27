/* Часы трека для редактора меток текста: позиция, пауза, длительность, скорость */
import { useEffect, useState } from 'react'
import { playback, positionOf } from './playbackClock'

/** Шаг кнопок «−3 с / +3 с», как на Android */
export const SKIP_SECONDS = 3

export interface TrackClock {
  /** Позиция в секундах, null — звучит не этот трек */
  pos: number | null
  playing: boolean
  duration: number
  speed: number
}

const IDLE: TrackClock = { pos: null, playing: false, duration: 0, speed: 1 }

/** Часы трека: перерисовка только при смене десятой доли секунды или состояния */
export function useTrackClock(path: string | null, active: boolean): TrackClock {
  const [clock, setClock] = useState<TrackClock>(IDLE)
  useEffect(() => {
    if (!path || !active) return
    let last = ''
    const tick = () => {
      const pos = positionOf(path)
      const next: TrackClock = pos === null ? { ...IDLE, speed: playback.speed() } : { pos, playing: playback.playing(), duration: playback.duration(), speed: playback.speed() }
      const key = `${pos === null ? '-' : Math.floor(pos * 10)}|${next.playing}|${Math.round(next.duration)}|${next.speed}`
      if (key === last) return
      last = key
      setClock(next)
    }
    tick()
    const timer = window.setInterval(tick, 50)
    return () => window.clearInterval(timer)
  }, [path, active])
  return clock
}

/** Плавная прокрутка только когда движение разрешено */
export function scrollBehavior(): ScrollBehavior {
  const calm = document.documentElement.classList.contains('power-save') || !window.matchMedia('(prefers-reduced-motion: no-preference)').matches
  return calm ? 'auto' : 'smooth'
}
