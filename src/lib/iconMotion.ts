import '../styles/iconMotion.css'

/* Анимация смены состояния иконок (стили — styles/iconMotion.css).
 * Иконка, у которой сменился data-ic (play → pause) или data-ic-on (лайк, перемешивание…),
 * получает data-ic-pop = swap | on | off — CSS проигрывает по нему короткую анимацию.
 * Метка снимается, когда указатель ушёл с кнопки: иначе сразу после «пульсации»
 * заново сыграла бы анимация наведения. */
const POP = 'data-ic-pop'
const HOST = 'button, a, label, [role="button"], [role="menuitem"], [role="option"], [role="tab"]'
/* Дольше самой длинной анимации (--ic-slow) */
const HOLD_MS = 900

const OFF = new Set(['false', 'off', ''])
const timers = new WeakMap<Element, number>()

function release(el: Element) {
  const host = el.closest(HOST) ?? el
  if (host.matches(':hover')) host.addEventListener('pointerleave', () => el.removeAttribute(POP), { once: true })
  else el.removeAttribute(POP)
}

function pop(el: Element, kind: 'swap' | 'on' | 'off') {
  el.removeAttribute(POP)
  /* Перерасчёт стиля, чтобы та же анимация запустилась заново */
  void el.getBoundingClientRect()
  el.setAttribute(POP, kind)
  window.clearTimeout(timers.get(el))
  timers.set(el, window.setTimeout(() => release(el), HOLD_MS))
}

let installed = false

export function installIconMotion() {
  if (installed || typeof MutationObserver === 'undefined') return
  installed = true
  new MutationObserver((records) => {
    for (const r of records) {
      const el = r.target
      if (!(el instanceof SVGSVGElement) || !r.attributeName) continue
      const now = el.getAttribute(r.attributeName)
      if (now === r.oldValue || r.oldValue === null) continue
      if (r.attributeName === 'data-ic') pop(el, 'swap')
      else pop(el, OFF.has(now ?? '') ? 'off' : 'on')
    }
  }).observe(document.documentElement, {
    subtree: true,
    attributes: true,
    attributeOldValue: true,
    attributeFilter: ['data-ic', 'data-ic-on'],
  })
}
