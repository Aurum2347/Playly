import type { CSSProperties } from 'react'
import { LOGO_PATH, LOGO_VIEWBOX } from '../lib/logoPath'

interface LogoProps {
  className?: string
  style?: CSSProperties
}

export default function Logo({ className, style }: LogoProps) {
  return (
    <svg
      className={className}
      style={style}
      viewBox={LOGO_VIEWBOX}
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      role="img"
      aria-label="Playly"
    >
      <path d={LOGO_PATH} fill="currentColor" />
    </svg>
  )
}