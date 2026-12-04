import { useEffect, useState, type RefObject } from 'react'
import { emitTo, listen } from '@tauri-apps/api/event'
import { invoke } from '@tauri-apps/api/core'
import { getCurrentWindow } from '@tauri-apps/api/window'
import { readSettingsRaw } from '../components/views/settings/helpers'
import { MINI_HELLO_EVENT } from '../lib/miniBridge'

/*
 * Появление и уход окна мини-плеера (main.rs: show_mini_window / hide_mini_window).
 *   • Уход: Rust шлёт «mini:hide» с номером, мини-плеер гаснет (data-phase="out"), и когда последний кадр
 *     уже прозрачный — просит спрятать окно (mini_hide_ready). Окно прячется прозрачным, поэтому при
 *     следующем показе прежний кадр не мелькает.
 *   • Появление: Rust показывает окно и шлёт «mini:show» — мини-плеер проявляется из прозрачного.
 *   • Показали снова, пока уходил: переход разворачивается с того места, где был, — без второй анимации.
 * Экономия ресурсов и prefers-reduced-motion: всё мгновенно (переходы в CSS выключены, ответ — сразу).
 */

export type MiniPhase = 'in' | 'out'

export const MINI_SHOW_EVENT = 'mini:show'
export const MINI_HIDE_EVENT = 'mini:hide'
/* Длительность ухода — как --ic-fast в CSS; запас — если transitionend не пришёл */
const OUT_MS = 160
const OUT_SLACK = 90
/* Показ без события «mini:show» (оно потерялось) ловим по фокусу — но не сразу после ухода */
const FALLBACK_AFTER_HIDE_MS = 1000

/** Анимаций нет: экономия ресурсов или системная настройка «уменьшить движение» */
export function instantMotion(): boolean {
  return (
    document.documentElement.classList.contains('power-save') ||
    window.matchMedia?.('(prefers-reduced-motion: reduce)').matches === true
  )
}

/* Режим экономии включают в главном окне — мини-плеер читает его из settings.json сам */
function syncPowerSave() {
  readSettingsRaw()
    .then((raw) => document.documentElement.classList.toggle('power-save', raw.powerSave === true))
    .catch(() => {})
}

/** Два кадра подряд: к второму прозрачный кадр уже отрисован. Таймер — если кадры не идут */
function afterPaint(fn: () => void) {
  let done = false
  const run = () => {
    if (done) return
    done = true
    fn()
  }
  requestAnimationFrame(() => requestAnimationFrame(run))
  setTimeout(run, 60)
}

export function useMiniPresence(rootRef: RefObject<HTMLElement | null>): MiniPhase {
  /* Окно создаётся заранее и скрытым: до первого показа мини-плеер прозрачный */
  const [phase, setPhase] = useState<MiniPhase>('out')

  useEffect(() => {
    /* Номер текущего перехода: показ отменяет ожидающий ответ об уходе и наоборот */
    let token = 0
    let hiddenAt = 0
    let shown = false
    let alive = true

    const show = () => {
      token++
      hiddenAt = 0
      if (shown) return
      shown = true
      setPhase('in')
      emitTo('main', MINI_HELLO_EVENT).catch(() => {})
      syncPowerSave()
    }

    const hide = (seq: number) => {
      const my = ++token
      shown = false
      hiddenAt = performance.now()
      setPhase('out')
      const reply = () => {
        if (my !== token) return
        afterPaint(() => {
          if (my === token) invoke('mini_hide_ready', { seq }).catch(() => {})
        })
      }
      if (instantMotion()) {
        reply()
        return
      }
      const el = rootRef.current
      let finished = false
      const finish = () => {
        if (finished) return
        finished = true
        el?.removeEventListener('transitionend', onEnd)
        clearTimeout(timer)
        reply()
      }
      const onEnd = (e: TransitionEvent) => {
        if (e.target === el && e.propertyName === 'opacity') finish()
      }
      el?.addEventListener('transitionend', onEnd)
      const timer = setTimeout(finish, OUT_MS + OUT_SLACK)
      /* К следующему показу режим экономии уже будет известен */
      syncPowerSave()
    }

    const unShow = listen(MINI_SHOW_EVENT, show)
    const unHide = listen<number>(MINI_HIDE_EVENT, (e) => hide(e.payload))

    /* Окно уже показано, а событие пришло раньше, чем страница загрузилась (первый показ) */
    syncPowerSave()
    getCurrentWindow()
      .isVisible()
      .then((visible) => {
        if (alive && visible && hiddenAt === 0) requestAnimationFrame(() => alive && hiddenAt === 0 && show())
      })
      .catch(() => {})

    /* Запасной путь: окно получило фокус, а «mini:show» не пришло */
    const onFocus = () => {
      if (shown || document.hidden) return
      if (hiddenAt !== 0 && performance.now() - hiddenAt < FALLBACK_AFTER_HIDE_MS) return
      show()
    }
    window.addEventListener('focus', onFocus)
    document.addEventListener('visibilitychange', onFocus)

    return () => {
      alive = false
      token++
      unShow.then((f) => f())
      unHide.then((f) => f())
      window.removeEventListener('focus', onFocus)
      document.removeEventListener('visibilitychange', onFocus)
    }
  }, [rootRef])

  return phase
}
