import '../styles/iconMotion.css'

/* Анимация иконок по событиям (стили — styles/iconMotion.css).
 * Иконка, у которой сменился data-ic (play → pause) или data-ic-on (лайк, перемешивание…),
 * получает data-ic-pop = swap | on | off; иконка в нажатой кнопке — data-ic-pop = tap.
 * CSS проигрывает по метке короткую анимацию. Метка снимается, когда анимации кончились
 * и указатель ушёл с кнопки (и с неё ушёл фокус клавиатуры): иначе сразу после
 * «пульсации» заново сыграла бы анимация наведения. */
const POP = 'data-ic-pop'
const HOST = 'button, a, label, [role="button"], [role="menuitem"], [role="option"], [role="tab"]'
/* Запасной срок снятия метки — дольше самой длинной анимации (--ic-slow + задержки) */
const HOLD_MS = 900

type Pop = 'swap' | 'on' | 'off' | 'tap'

const OFF = new Set(['false', 'off', ''])
const timers = new WeakMap<Element, number>()

function busy(host: Element) {
  return host.matches(':hover') || host.matches(':focus-visible')
}

function release(el: Element) {
  window.clearTimeout(timers.get(el))
  timers.delete(el)
  const host = el.closest(HOST) ?? el
  if (!busy(host)) {
    el.removeAttribute(POP)
    return
  }
  const later = () => {
    if (busy(host)) return
    host.removeEventListener('pointerleave', later)
    host.removeEventListener('focusout', later)
    el.removeAttribute(POP)
  }
  host.addEventListener('pointerleave', later)
  host.addEventListener('focusout', later)
}

/** Анимации иконки и её частей ещё идут */
function running(el: Element) {
  return el.getAnimations({ subtree: true }).some((a) => a.playState === 'running')
}

function pop(el: Element, kind: Pop) {
  /* Сброс: та же анимация (в т.ч. та же, что при наведении) должна начаться заново */
  const parts = [el, ...el.children].filter((n): n is SVGElement => n instanceof SVGElement)
  el.removeAttribute(POP)
  for (const p of parts) p.style.animationName = 'none'
  void el.getBoundingClientRect()
  for (const p of parts) p.style.animationName = ''
  el.setAttribute(POP, kind)
  window.clearTimeout(timers.get(el))
  timers.set(el, window.setTimeout(() => release(el), HOLD_MS))
}

function onAnimationEnd(e: AnimationEvent) {
  const el = e.target instanceof Element ? e.target.closest('svg[data-ic]') : null
  if (!el || !el.hasAttribute(POP)) return
  /* Последняя из анимаций иконки и её частей */
  requestAnimationFrame(() => {
    if (el.hasAttribute(POP) && !running(el)) release(el)
  })
}

function onClick(e: MouseEvent) {
  if (!(e.target instanceof Element)) return
  const host = e.target.closest(HOST)
  const own = e.target.closest('svg[data-ic]')
  if (host?.matches(':disabled, [aria-disabled="true"]')) return
  const icons = host ? host.querySelectorAll('svg[data-ic]') : own ? [own] : []
  for (const el of icons) pop(el, 'tap')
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
  document.addEventListener('click', onClick, true)
  document.addEventListener('animationend', onAnimationEnd, true)
}
