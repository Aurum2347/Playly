import type { ReactNode } from 'react'

/* Заголовок карточки настроек с коротким пояснением (и местом для значка справа) */
export default function CardHead({ title, desc, extra }: { title: string; desc?: string; extra?: ReactNode }) {
  return (
    <div className="section-head">
      <div className="section-head-row">
        <div className="section-title">{title}</div>
        {extra}
      </div>
      {desc && <p className="section-desc">{desc}</p>}
    </div>
  )
}
