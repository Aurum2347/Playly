import { useCallback, useEffect, useRef, useState, type RefObject } from 'react'
import { emitTo, listen } from '@tauri-apps/api/event'
import { invoke } from '@tauri-apps/api/core'
import { I18nProvider, useI18n } from '../i18n'
import Logo from '../components/Logo'
import { readSettingsRaw } from '../components/views/settings/helpers'
import './Notice.css'

/* Сколько уведомление висит, если на него не навели курсор */
const VISIBLE_MS = 6500
/* Уход — как --ic-fast в CSS; запас — если animationend не пришёл */
const OUT_MS = 160 + 90

/** Анимаций нет: экономия ресурсов или системная настройка «уменьшить движение» */
function instantMotion(): boolean {
  return (
    document.documentElement.classList.contains('power-save') ||
    window.matchMedia?.('(prefers-reduced-motion: reduce)').matches === true
  )
}

/* Режим экономии включают в главном окне — уведомление читает его из settings.json само */
function syncPowerSave() {
  readSettingsRaw()
    .then((raw) => document.documentElement.classList.toggle('power-save', raw.powerSave === true))
    .catch(() => {})
}

/**
 * Высота окна = карточка + поля под тень (padding .notice-shell). Окно подгоняется под карточку,
 * поэтому длинный перевод (el, de, nl…) или крупный масштаб не обрезают её сверху.
 */
function useFitWindow(card: RefObject<HTMLDivElement | null>, shown: number) {
  useEffect(() => {
    const el = card.current
    if (!el) return
    let sent = 0
    /* Размер рамки из ResizeObserver: дробный и без учёта масштаба анимации (offsetHeight округляет) */
    const ro = new ResizeObserver((entries) => {
      const shell = el.parentElement
      const box = entries[entries.length - 1]?.borderBoxSize?.[0]
      if (!shell || !box) return
      const cs = getComputedStyle(shell)
      const h = Math.ceil(box.blockSize + parseFloat(cs.paddingTop) + parseFloat(cs.paddingBottom))
      if (!h || h === sent) return
      sent = h
      invoke('fit_tray_notice', { height: h }).catch(() => {})
    })
    ro.observe(el)
    return () => ro.disconnect()
  }, [card, shown])
}

/**
 * Тихое уведомление «Playly продолжает работать в трее»: своё окно в углу экрана,
 * без звука и без захвата фокуса. Текст приходит из главного окна уже переведённым.
 */
function Notice() {
  const { t } = useI18n()
  const [text, setText] = useState<[string, string] | null>(null)
  const [shown, setShown] = useState(0)
  const [leaving, setLeaving] = useState(false)
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null)
  const outTimer = useRef<ReturnType<typeof setTimeout> | null>(null)
  const card = useRef<HTMLDivElement>(null)
  useFitWindow(card, shown)

  const close = useCallback(() => {
    if (outTimer.current) clearTimeout(outTimer.current)
    outTimer.current = null
    invoke('hide_tray_notice').catch(() => {})
  }, [])

  /* Сначала короткая анимация ухода, потом окно прячется; без анимаций — сразу */
  const hide = useCallback(() => {
    if (timer.current) clearTimeout(timer.current)
    timer.current = null
    if (instantMotion()) {
      close()
      return
    }
    setLeaving(true)
    if (outTimer.current) clearTimeout(outTimer.current)
    outTimer.current = setTimeout(close, OUT_MS)
  }, [close])

  const arm = useCallback(() => {
    if (timer.current) clearTimeout(timer.current)
    timer.current = setTimeout(hide, VISIBLE_MS)
  }, [hide])

  useEffect(() => {
    const refresh = () => {
      syncPowerSave()
      if (outTimer.current) clearTimeout(outTimer.current)
      outTimer.current = null
      setLeaving(false)
      invoke<[string, string] | null>('take_tray_notice')
        .then((v) => {
          if (v) setText(v)
          setShown((n) => n + 1)
          arm()
        })
        .catch(() => {})
    }
    refresh()
    const un = listen('notice:shown', refresh)
    return () => {
      void un.then((fn) => fn())
      if (timer.current) clearTimeout(timer.current)
      if (outTimer.current) clearTimeout(outTimer.current)
    }
  }, [arm])

  const never = () => {
    void emitTo('main', 'notice:never')
    hide()
  }

  return (
    <div className="notice-shell" onContextMenu={(e) => e.preventDefault()}>
      <div
        key={shown}
        ref={card}
        className={leaving ? 'notice-card is-out' : 'notice-card'}
        role="status"
        onMouseEnter={() => timer.current && clearTimeout(timer.current)}
        onMouseLeave={() => !leaving && arm()}
        onAnimationEnd={(e) => leaving && e.target === e.currentTarget && close()}
      >
        <div className="notice-icon"><Logo style={{ width: 18, height: 17, color: 'currentColor' }} /></div>
        <div className="notice-text">
          <div className="notice-title">{text?.[0] ?? 'Playly'}</div>
          <div className="notice-body">{text?.[1] ?? ''}</div>
          <div className="notice-actions">
            <button type="button" onClick={hide}>{t('trayNotice.ok')}</button>
            <button type="button" className="ghost" onClick={never}>{t('trayNotice.never')}</button>
          </div>
        </div>
        <button type="button" className="notice-close" aria-label={t('common.close')} onClick={hide}>
          <svg data-ic="close" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round"><path d="m6 6 12 12M18 6 6 18" /></svg>
        </button>
      </div>
    </div>
  )
}

export default function NoticeApp() {
  return (
    <I18nProvider persist={false}>
      <Notice />
    </I18nProvider>
  )
}
