import { Fragment, useEffect, useId, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import Logo from './Logo'
import { usePresence } from './views/shared'
import { useI18n } from '../i18n'
import { APP_VERSION, versionLabel } from '../lib/version'
import './FrameEditor.css'
import './WhatsNew.css'

/* Сколько пунктов свежей версии показать в окне; остальное — на странице «Последние изменения» */
const HIGHLIGHTS = 4

interface Highlights {
  version: string
  date: string
  title: string
  items: string[]
  /* Пунктов во всех версиях после прежней, которые в окно не попали */
  more: number
}

const itemsOf = (e: unknown): string[] => {
  const sections = (e as { sections?: unknown }).sections
  if (!Array.isArray(sections)) return []
  return sections.flatMap((s) =>
    Array.isArray(s?.groups) ? s.groups.flatMap((g: { items?: unknown }) => (Array.isArray(g?.items) ? g.items.filter((i): i is string => typeof i === 'string') : [])) : [],
  )
}

/**
 * Главное из списка изменений: пункты текущей версии (или самой свежей в списке)
 * и сколько ещё пунктов набралось с версии, которая стояла раньше.
 * Переводы могут прийти из пользовательского файла — форму проверяем.
 */
function readHighlights(raw: unknown, from: string | null): Highlights | null {
  if (!Array.isArray(raw)) return null
  const entries = raw.filter((e): e is Record<string, unknown> => !!e && typeof e.version === 'string')
  const idx = Math.max(0, entries.findIndex((e) => e.version === APP_VERSION))
  const entry = entries[idx]
  if (!entry) return null
  const items = itemsOf(entry)
  if (items.length === 0) return null
  /* Пропущенные версии: всё, что новее прежней (если прежняя есть в списке) */
  const fromIdx = from ? entries.findIndex((e) => e.version === from) : -1
  const skipped = fromIdx > idx ? entries.slice(idx + 1, fromIdx) : []
  const more = items.length - Math.min(items.length, HIGHLIGHTS) + skipped.reduce((n, e) => n + itemsOf(e).length, 0)
  return {
    version: entry.version as string,
    date: typeof entry.date === 'string' ? entry.date : '',
    title: typeof entry.title === 'string' ? entry.title : '',
    items: items.slice(0, HIGHLIGHTS),
    more,
  }
}

/** Как и в списке изменений: из переводов принимаем только <strong>, остальное — обычный текст */
function renderBold(text: string) {
  return text.split(/(<strong>[\s\S]*?<\/strong>)/g).map((part, i) => {
    const m = part.match(/^<strong>([\s\S]*)<\/strong>$/)
    return m ? <strong key={i}>{m[1]}</strong> : <Fragment key={i}>{part}</Fragment>
  })
}

const FOCUSABLE = 'button:not(:disabled), a[href], [tabindex="0"]'

interface WhatsNewModalProps {
  open: boolean
  /* Версия, которая стояла до обновления; null — неизвестна */
  from: string | null
  onClose: () => void
  onOpenChanges: () => void
}

/** Окно после обновления: что изменилось в новой версии и переход к полному списку */
export default function WhatsNewModal({ open, from, onClose, onOpenChanges }: WhatsNewModalProps) {
  const { t, tm, locale } = useI18n()
  const presence = usePresence(open, 180)
  const titleId = useId()
  const root = useRef<HTMLDivElement>(null)
  const scroller = useRef<HTMLDivElement>(null)
  /* Прокрутка карточки: край сверху/снизу растворяется: там есть ещё текст */
  const [fade, setFade] = useState({ top: false, bottom: false })

  const closeRef = useRef(onClose)
  useEffect(() => {
    closeRef.current = onClose
  }, [onClose])

  /* Фокус, Escape и ловушка Tab — как у остальных окон плеера (PlayerDialog) */
  useEffect(() => {
    if (!open) return
    const previous = document.activeElement as HTMLElement | null
    /* Без прокрутки к кнопке: окно открывается с начала, кнопки и так прилипают к низу */
    ;(root.current?.querySelector<HTMLElement>('[data-initial-focus]') ?? root.current)?.focus({ preventScroll: true })
    const onKey = (event: KeyboardEvent) => {
      if (document.querySelector('.player-dialog-alert:not(.closing)')) return
      if (event.key === 'Escape') {
        event.preventDefault()
        event.stopImmediatePropagation()
        closeRef.current()
        return
      }
      if (event.key !== 'Tab') return
      const nodes = root.current?.querySelectorAll<HTMLElement>(FOCUSABLE)
      if (!nodes?.length) return
      const first = nodes[0]
      const last = nodes[nodes.length - 1]
      if (event.shiftKey && document.activeElement === first) {
        event.preventDefault()
        last.focus()
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault()
        first.focus()
      }
    }
    window.addEventListener('keydown', onKey, true)
    return () => {
      window.removeEventListener('keydown', onKey, true)
      if (previous?.isConnected) previous.focus()
    }
  }, [open])

  const info = readHighlights(tm('changelog.entries'), from)
  const fromLabel = from && from !== APP_VERSION ? versionLabel(from) : null
  const date = (() => {
    const d = new Date(`${info?.date}T12:00:00`)
    return info?.date && !isNaN(d.getTime()) ? new Intl.DateTimeFormat(locale, { day: 'numeric', month: 'long', year: 'numeric' }).format(d) : ''
  })()

  /* Края карточки: пересчёт при прокрутке и при смене размера окна */
  const mounted = presence.mounted
  useEffect(() => {
    const el = scroller.current
    if (!mounted || !el) return
    const update = () => {
      const top = el.scrollTop > 1
      const bottom = el.scrollTop + el.clientHeight < el.scrollHeight - 1
      setFade((f) => (f.top === top && f.bottom === bottom ? f : { top, bottom }))
    }
    update()
    el.addEventListener('scroll', update, { passive: true })
    const ro = new ResizeObserver(update)
    ro.observe(el)
    return () => {
      el.removeEventListener('scroll', update)
      ro.disconnect()
    }
  }, [mounted])

  if (!presence.mounted) return null
  const scrollable = fade.top || fade.bottom
  return createPortal(
    <div
      className={`frame-modal-overlay player-dialog-overlay ${presence.closing ? 'closing' : ''}`}
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose()
      }}
    >
      <div ref={root} tabIndex={-1} className="frame-modal player-dialog wn" role="dialog" aria-modal="true" aria-labelledby={titleId}>
        <header className="wn-hero">
          <span className="wn-glow" aria-hidden="true" />
          <span className="wn-logo" aria-hidden="true">
            <Logo />
          </span>
          <div className="wn-hero-text">
            <h2 id={titleId} className="wn-title">{t('whatsNew.title')}</h2>
            {fromLabel ? (
              <p className="wn-versions">
                <span className="sr-only">{t('whatsNew.fromTo', { from: fromLabel, to: versionLabel() })}</span>
                <span className="wn-badge" aria-hidden="true">v{fromLabel}</span>
                <svg className="wn-arrow" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M5 12h14M13 6l6 6-6 6" /></svg>
                <span className="wn-badge strong" aria-hidden="true">v{versionLabel()}</span>
              </p>
            ) : (
              <p className="wn-versions">
                <span className="wn-badge strong">{t('whatsNew.version', { v: versionLabel() })}</span>
              </p>
            )}
          </div>
          <button className="player-close wn-close" aria-label={t('common.close')} onClick={onClose}>
            <svg data-ic="close" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round"><path d="m6 6 12 12M18 6 6 18" /></svg>
          </button>
        </header>

        {info ? (
          <section className="wn-card" aria-labelledby={`${titleId}-h`}>
            <div
              ref={scroller}
              className={`wn-scroll ${fade.top ? 'fade-top' : ''} ${fade.bottom ? 'fade-bottom' : ''}`}
              tabIndex={scrollable ? 0 : undefined}
            >
              <div className="wn-card-head">
                <span className="wn-eyebrow">
                  {t('whatsNew.highlights', { v: versionLabel(info.version) })}
                  {date && <span className="wn-date">{date}</span>}
                </span>
                {info.title && <h3 id={`${titleId}-h`} className="wn-card-title">{info.title}</h3>}
              </div>
              <ul className="wn-list">
                {info.items.map((item, i) => (
                  <li key={i} style={{ ['--i' as string]: i }}>
                    {renderBold(item)}
                  </li>
                ))}
              </ul>
              {info.more > 0 && <p className="wn-more">{t('whatsNew.more', { n: info.more })}</p>}
            </div>
          </section>
        ) : (
          <p className="wn-text">{t('whatsNew.text')}</p>
        )}

        <footer className="wn-actions">
          <button className="btn" onClick={onClose}>{t('whatsNew.later')}</button>
          <button data-initial-focus className="btn btn-primary" onClick={onOpenChanges}>
            {t('whatsNew.open')}
            <svg data-ic="chevron-right" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><polyline points="9 18 15 12 9 6" /></svg>
          </button>
        </footer>
      </div>
    </div>,
    document.body,
  )
}
