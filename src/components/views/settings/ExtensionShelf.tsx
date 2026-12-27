import type { ReactNode } from 'react'

/* ===== Общие куски вкладок «Темы» и «Плагины»: пустое состояние, кнопки, значок «Скоро» ===== */

export function SoonBadge({ label }: { label: string }) {
  return <span className="soon-badge">{label}</span>
}

export interface ShelfAction {
  id: string
  label: string
  icon: ReactNode
  onClick: () => void
  primary?: boolean
}

export function ShelfActions({ actions, hint }: { actions: ShelfAction[]; hint: { text: string; error: boolean } | null }) {
  return (
    <>
      <div className="shelf-actions">
        {actions.map((a) => (
          <button key={a.id} type="button" className={`btn ${a.primary ? 'btn-primary' : ''}`} data-shelf={a.id} onClick={a.onClick}>
            {a.icon}
            {a.label}
          </button>
        ))}
      </div>
      <div className={`shelf-hint ${hint?.error ? 'error' : ''}`} role="status" aria-live="polite">
        {hint?.text ?? ''}
      </div>
    </>
  )
}

export function ShelfEmpty({ icon, title, text, children }: { icon: ReactNode; title: string; text: string; children?: ReactNode }) {
  return (
    <div className="shelf-empty">
      <div className="shelf-empty-icon" aria-hidden="true">{icon}</div>
      <div className="shelf-empty-title">{title}</div>
      <div className="shelf-empty-text">{text}</div>
      {children}
    </div>
  )
}

/* Иконки кнопок — тот же штрих 2px, что и у остальных иконок настроек */
const svg = (ic: string, children: ReactNode) => (
  <svg data-ic={ic} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    {children}
  </svg>
)
export const FolderIcon = () => svg('folder', <path d="M3 7a2 2 0 012-2h4l2 2h8a2 2 0 012 2v8a2 2 0 01-2 2H5a2 2 0 01-2-2z" />)
export const PlusIcon = () => svg('plus', <path d="M12 5v14M5 12h14" />)
export const ReloadIcon = () => svg('reset', <><path d="M3 12a9 9 0 1 0 3-6.7" /><polyline points="3 3 3 9 9 9" /></>)
export const PUZZLE_PATH =
  'M11 4a2 2 0 114 0v1a1 1 0 001 1h3a1 1 0 011 1v3a1 1 0 01-1 1h-1a2 2 0 100 4h1a1 1 0 011 1v3a1 1 0 01-1 1h-3a1 1 0 01-1-1v-1a2 2 0 10-4 0v1a1 1 0 01-1 1H7a1 1 0 01-1-1v-3a1 1 0 00-1-1H4a2 2 0 110-4h1a1 1 0 001-1V7a1 1 0 011-1h3a1 1 0 001-1V4z'
export const PALETTE_PATH =
  'M7 21a4 4 0 01-4-4V5a2 2 0 012-2h4a2 2 0 012 2v12a4 4 0 01-4 4zm0 0h12a2 2 0 002-2v-4a2 2 0 00-2-2h-2.343M11 7.343l1.657-1.657a2 2 0 012.828 0l2.829 2.829a2 2 0 010 2.828l-8.486 8.485M7 17h.01'
