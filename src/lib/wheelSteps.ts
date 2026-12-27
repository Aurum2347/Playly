/*
 * Колёсико по шагам. Щелчок колеса мыши — сразу один шаг, как и раньше. Тачпад на Linux (GTK)
 * присылает много мелких событий по несколько пикселей — их копим и делаем шаг на каждые ~100 px,
 * иначе один жест прокрутки улетал бы на десятки шагов.
 */

/* Порог накопления и что считать щелчком колеса (одно событие с крупным сдвигом) */
const STEP_PX = 100
const NOTCH_PX = 50
/* После паузы накопленное сбрасывается: новый жест начинается с нуля */
const IDLE_MS = 400

/** Возвращает функцию: событие колеса → число шагов (вверх > 0, вниз < 0, 0 — пока копим) */
export function wheelStepper(): (e: Pick<WheelEvent, 'deltaY' | 'deltaMode'>) => number {
  let acc = 0
  let last = 0
  return (e) => {
    const now = performance.now()
    if (now - last > IDLE_MS) acc = 0
    last = now
    if (e.deltaY === 0) return 0
    /* Прокрутка строками или страницами, крупный сдвиг пикселями — это щелчок колеса */
    if (e.deltaMode !== 0 || Math.abs(e.deltaY) >= NOTCH_PX) {
      acc = 0
      return e.deltaY < 0 ? 1 : -1
    }
    /* Сменили направление — копим заново */
    if (acc !== 0 && Math.sign(acc) !== Math.sign(e.deltaY)) acc = 0
    acc += e.deltaY
    const steps = Math.trunc(acc / STEP_PX)
    acc -= steps * STEP_PX
    return -steps
  }
}
