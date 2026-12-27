/*
 * Общая панель выделения треков для «Все треки», «Понравившиеся» и плейлиста:
 * счётчик с крестиком, «Играть выбранные», «В очередь», «В плейлист» и меню «…».
 * Здесь же горячие клавиши выделения и пункты меню по правой кнопке на выделенной строке.
 */
import { useEffect, useLayoutEffect, useRef, useState, type CSSProperties, type ReactNode } from 'react'
import { createPortal } from 'react-dom'
import { useI18n } from '../i18n'
import { usePresence } from './views/shared'
import { CoverIcon, QueueIcon } from './views/QueueAddButton'
import './SelectionBar.css'
import { askConfirm } from '../lib/confirm'

export interface SelectionActions {
  /* Сколько выбрано и сколько всего в списке (для «Выбрать все») */
  count: number
  total: number
  clear: () => void
  selectAll: () => void
  play: () => void
  queue?: () => void
  playlist: () => void
  share: () => void
  cover?: () => void
  /* Лайк всем выбранным: all - все уже с лайком, тогда пункт «Убрать лайк» */
  like?: { all: boolean; set: (liked: boolean) => void }
  /* Опасное действие внизу меню и на Delete - всегда с подтверждением */
  danger: { label: string; confirm: string; icon: 'trash' | 'unlike' | 'remove'; run: () => void }
}

/* Подсказки клавиш - одинаковые во всех языках */
const SELECTION_KEYS = {
  play: 'Enter', queue: 'Q', playlist: 'Ctrl+Shift+P', selectAll: 'Ctrl+A', danger: 'Del', clear: 'Esc',
} as const

function runSelectionDanger(a: SelectionActions) {
  if (a.count === 0) return
  void askConfirm(a.danger.confirm).then((ok) => { if (ok) a.danger.run() })
}

/* Пока открыто окно, меню, список или идёт перетаскивание - клавиши выделения молчат */
const BLOCKERS = [
  '.modal-overlay.open', '.confirm-overlay', '.frame-modal-overlay', '.player-dialog-overlay',
  '.sb-modal-overlay', '.tem-overlay', '.atm-overlay', '.cp-overlay', '.pm-overlay',
  '.onboarding-overlay', '.drag-overlay.active', '[aria-modal="true"]', '[role="dialog"]',
  '[role="listbox"]', '[role="menu"]', '.context-menu.open', '.player-context-menu', '.sb-context-menu',
].join(',')

const isTyping = (el: Element | null) =>
  !!el && (el.matches('input, textarea, select') || (el as HTMLElement).isContentEditable || !!el.closest('[contenteditable=""], [contenteditable="true"]'))

/* Enter на кнопке или ссылке - это её нажатие, а не «Играть выбранные» */
const isControl = (el: Element | null) =>
  !!el && !!el.closest('button, a[href], [role="button"], [role="menuitem"], [role="option"], [role="tab"], summary')

function useSelectionHotkeys(a: SelectionActions, blocked: boolean) {
  const ref = useRef({ a, blocked })
  useLayoutEffect(() => { ref.current = { a, blocked } })
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.defaultPrevented || e.isComposing) return
      const { a: cur, blocked: isBlocked } = ref.current
      const target = e.target instanceof Element ? e.target : null
      if (isTyping(target) || isTyping(document.activeElement)) return
      if (isBlocked || document.querySelector(BLOCKERS)) return
      const ctrl = e.ctrlKey || e.metaKey
      let act: (() => void) | undefined
      /* Ctrl+A начинает выделение и без него: в списке выделять текст страницы незачем */
      if (ctrl && !e.shiftKey && !e.altKey && e.code === 'KeyA') act = cur.total > 0 ? cur.selectAll : undefined
      else if (cur.count === 0) return
      else if (ctrl && e.shiftKey && !e.altKey && e.code === 'KeyP') act = cur.playlist
      else if (ctrl || e.altKey || e.shiftKey) return
      else if (e.code === 'KeyQ') act = cur.queue
      else if (e.key === 'Delete') act = () => runSelectionDanger(cur)
      else if (e.key === 'Enter' && !isControl(target)) act = cur.play
      if (!act) return
      e.preventDefault()
      if (e.repeat) return
      act()
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [])
}

const Svg = ({ ic, children }: { ic: string; children: ReactNode }) => (
  <svg data-ic={ic} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">{children}</svg>
)
const HEART = 'M20.84 4.61a5.5 5.5 0 00-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 00-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 000-7.78z'
const selIcons = {
  play: <svg data-ic="play" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><polygon points="6,3 20,12 6,21" /></svg>,
  playlist: <Svg ic="folder-plus"><path d="M22 19a2 2 0 01-2 2H4a2 2 0 01-2-2V5a2 2 0 012-2h5l2 3h9a2 2 0 012 2z" /><line x1="12" y1="11" x2="12" y2="17" /><line x1="9" y1="14" x2="15" y2="14" /></Svg>,
  share: <Svg ic="share"><path d="M4 12v8a2 2 0 002 2h12a2 2 0 002-2v-8" /><polyline points="16 6 12 2 8 6" /><line x1="12" y1="2" x2="12" y2="15" /></Svg>,
  like: <Svg ic="heart"><path d={HEART} /></Svg>,
  selectAll: <Svg ic="check-square"><polyline points="9 11 12 14 22 4" /><path d="M21 12v7a2 2 0 01-2 2H5a2 2 0 01-2-2V5a2 2 0 012-2h11" /></Svg>,
  trash: <Svg ic="trash"><polyline points="3 6 5 6 21 6" /><path d="M19 6v14a2 2 0 01-2 2H7a2 2 0 01-2-2V6m3 0V4a2 2 0 012-2h4a2 2 0 012 2v2" /></Svg>,
  remove: <Svg ic="minus-circle"><circle cx="12" cy="12" r="10" /><line x1="8" y1="12" x2="16" y2="12" /></Svg>,
  unlike: <Svg ic="heart-off"><path d={HEART} /><line x1="3" y1="3" x2="21" y2="21" /></Svg>,
  more: <svg data-ic="more-h" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><circle cx="5" cy="12" r="1.8" /><circle cx="12" cy="12" r="1.8" /><circle cx="19" cy="12" r="1.8" /></svg>,
  close: <Svg ic="x"><line x1="18" y1="6" x2="6" y2="18" /><line x1="6" y1="6" x2="18" y2="18" /></Svg>,
}

interface MenuItemsProps {
  a: SelectionActions
  /* full - меню по правой кнопке: заголовок и основные действия тоже */
  full?: boolean
  itemClass: string
  dividerClass: string
  dangerClass: string
  /* Закрыть меню перед действием */
  onPick: () => void
}

/** Пункты меню выделения: «…» в панели и правая кнопка на выделенной строке */
export function SelectionMenuItems({ a, full = false, itemClass, dividerClass, dangerClass, onPick }: MenuItemsProps) {
  const { t } = useI18n()
  const item = (key: string, icon: ReactNode, label: string, run: () => void, hint?: string, danger = false) => (
    <button key={key} type="button" role="menuitem" className={danger ? `${itemClass} ${dangerClass}` : itemClass}
      data-sel={key} onClick={() => { onPick(); run() }}>
      {icon}
      <span className="selbar-item-label">{label}</span>
      {hint && <>{' '}<kbd className="selbar-kbd">{hint}</kbd></>}
    </button>
  )
  return (
    <>
      {full && (
        <>
          <button type="button" disabled className="selbar-menu-head" data-sel="head">{t('selection.count', { n: a.count })}</button>
          {item('play', selIcons.play, t('selection.play'), a.play, SELECTION_KEYS.play)}
          {a.queue && item('queue', <QueueIcon />, t('queue.addSelected'), a.queue, SELECTION_KEYS.queue)}
          {item('playlist', selIcons.playlist, t('views.liked.toPlaylist'), a.playlist, SELECTION_KEYS.playlist)}
          <div className={dividerClass} role="separator" />
        </>
      )}
      {item('share', selIcons.share, t('pack.share'), a.share)}
      {a.cover && item('cover', <CoverIcon />, t('views.tracks.setCover'), a.cover)}
      {a.like && (a.like.all
        ? item('unlike', selIcons.unlike, t('selection.unlike'), () => a.like?.set(false))
        : item('like', selIcons.like, t('selection.like'), () => a.like?.set(true)))}
      {a.count < a.total && item('selectAll', selIcons.selectAll, t('selection.selectAll'), a.selectAll, SELECTION_KEYS.selectAll)}
      <div className={dividerClass} role="separator" />
      {item('danger', selIcons[a.danger.icon], a.danger.label, () => runSelectionDanger(a), SELECTION_KEYS.danger, true)}
    </>
  )
}

/* ===== Панель ===== */
interface SelectionBarProps {
  actions: SelectionActions
  /* У страницы открыто своё окно или меню - клавиши выделения не трогаем */
  blocked?: boolean
}

export default function SelectionBar({ actions: a, blocked = false }: SelectionBarProps) {
  const { t } = useI18n()
  const [menuWanted, setMenuWanted] = useState(false)
  const visible = a.count > 0
  const open = menuWanted && visible
  const presence = usePresence(open, 160)
  const moreRef = useRef<HTMLButtonElement>(null)
  const menuRef = useRef<HTMLDivElement>(null)
  useSelectionHotkeys(a, blocked || open)

  /* Меню - у кнопки «…»: в конец строки по направлению письма, не за край окна */
  useLayoutEffect(() => {
    if (!open) return
    const b = moreRef.current?.getBoundingClientRect()
    const m = menuRef.current
    if (!b || !m) return
    const w = m.offsetWidth
    const h = m.offsetHeight
    const rtl = document.documentElement.dir === 'rtl'
    const left = Math.max(8, Math.min(rtl ? b.left : b.right - w, window.innerWidth - w - 8))
    let top = b.bottom + 6
    if (top + h > window.innerHeight - 8) top = Math.max(8, b.top - h - 6)
    m.style.left = `${left}px`
    m.style.top = `${top}px`
    m.querySelector<HTMLElement>('[role="menuitem"]:not(:disabled)')?.focus({ preventScroll: true })
  }, [open])

  useEffect(() => {
    if (!open) return
    const close = () => setMenuWanted(false)
    const onDown = (e: MouseEvent) => {
      const n = e.target as Node
      if (menuRef.current?.contains(n) || moreRef.current?.contains(n)) return
      close()
    }
    /* Перехватываем клавиши раньше страницы: Escape закрывает только меню, а не снимает выделение */
    const onKey = (e: KeyboardEvent) => {
      const m = menuRef.current
      if (!m) return
      if (e.key === 'Escape') {
        e.stopPropagation()
        e.preventDefault()
        close()
        moreRef.current?.focus({ preventScroll: true })
        return
      }
      if (e.key === 'Tab') { close(); return }
      const items = [...m.querySelectorAll<HTMLElement>('[role="menuitem"]:not(:disabled)')]
      if (items.length === 0) return
      const i = items.indexOf(document.activeElement as HTMLElement)
      let next = -1
      if (e.key === 'ArrowDown') next = (i + 1) % items.length
      else if (e.key === 'ArrowUp') next = (i - 1 + items.length) % items.length
      else if (e.key === 'Home') next = 0
      else if (e.key === 'End') next = items.length - 1
      if (next < 0) return
      e.preventDefault()
      e.stopPropagation()
      items[next].focus()
    }
    document.addEventListener('mousedown', onDown)
    window.addEventListener('keydown', onKey, true)
    window.addEventListener('resize', close)
    window.addEventListener('blur', close)
    return () => {
      document.removeEventListener('mousedown', onDown)
      window.removeEventListener('keydown', onKey, true)
      window.removeEventListener('resize', close)
      window.removeEventListener('blur', close)
    }
  }, [open])

  const countText = t('selection.count', { n: a.count })
  const btn = (key: string, icon: ReactNode, label: string, run: () => void, hint: string, aria: string, extra = '') => (
    <button type="button" className={`btn selbar-btn ${extra}`} data-sel={key} onClick={run}
      title={`${label} (${hint})`} aria-label={label} aria-keyshortcuts={aria}>
      {icon}
      <span className="selbar-label">{label}</span>
    </button>
  )

  return (
    <>
      {visible && (
        <div className="selbar" role="toolbar" aria-label={countText} style={{ '--selbar-n': a.queue ? 4 : 3 } as CSSProperties}>
          <span className="selbar-count" title={countText}>
            <span className="selbar-count-full">{countText}</span>
            <span className="selbar-count-num" aria-hidden="true">{a.count}</span>
            <button type="button" className="selbar-clear" data-sel="clear" onClick={a.clear}
              title={`${t('selection.clear')} (${SELECTION_KEYS.clear})`} aria-label={t('selection.clear')} aria-keyshortcuts="Escape">
              {selIcons.close}
            </button>
          </span>
          {btn('play', selIcons.play, t('selection.play'), a.play, SELECTION_KEYS.play, 'Enter', 'btn-primary')}
          {a.queue && btn('queue', <QueueIcon />, t('queue.addSelected'), a.queue, SELECTION_KEYS.queue, 'Q')}
          {btn('playlist', selIcons.playlist, t('views.liked.toPlaylist'), a.playlist, SELECTION_KEYS.playlist, 'Control+Shift+P')}
          <button ref={moreRef} type="button" className={`btn selbar-btn selbar-more ${open ? 'open' : ''}`} data-sel="more"
            aria-haspopup="menu" aria-expanded={open} title={t('common.more')} aria-label={t('common.more')}
            onClick={() => setMenuWanted((v) => !v)}>
            {selIcons.more}
          </button>
        </div>
      )}
      {presence.mounted && createPortal(
        <div ref={menuRef} role="menu" aria-label={countText} className={`selbar-menu ${presence.closing ? 'closing' : ''}`} style={MENU_START}>
          <SelectionMenuItems a={a} itemClass="selbar-item" dividerClass="selbar-divider" dangerClass="danger" onPick={() => setMenuWanted(false)} />
        </div>,
        document.body,
      )}
    </>
  )
}

/* Первая отрисовка - за краем окна, пока layout-эффект не поставит меню к кнопке */
const MENU_START: CSSProperties = { left: -9999, top: -9999 }
