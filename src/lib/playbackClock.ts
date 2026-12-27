/* Что играет сейчас и с какого места — для окон, которые открываются из разных экранов
   (например, редактор текста ставит метку текущего момента). Заполняет App */

type Clock = {
  trackPath: () => string | null
  position: () => number
  /* Управление для редактора меток текста; без App (тесты, мини-окно) — ничего не делает */
  duration?: () => number
  playing?: () => boolean
  togglePlay?: () => void
  seek?: (seconds: number) => void
  speed?: () => number
  setSpeed?: (speed: number) => void
  /** Включить трек по пути файла (если он есть в медиатеке) */
  playFile?: (filePath: string) => void
}

let clock: Clock = { trackPath: () => null, position: () => 0 }

export function setPlaybackClock(next: Clock) {
  clock = next
}

/** Позиция в секундах, если сейчас звучит именно этот файл, иначе null */
export function positionOf(filePath: string): number | null {
  return clock.trackPath() === filePath ? clock.position() : null
}

/** Транспорт для редактора меток: работает только пока звучит этот файл */
export const playback = {
  duration: () => clock.duration?.() ?? 0,
  playing: () => clock.playing?.() ?? false,
  togglePlay: () => clock.togglePlay?.(),
  seek: (seconds: number) => clock.seek?.(Math.max(0, seconds)),
  speed: () => clock.speed?.() ?? 1,
  setSpeed: (speed: number) => clock.setSpeed?.(speed),
  canPlayFile: () => !!clock.playFile,
  playFile: (filePath: string) => clock.playFile?.(filePath),
}
