import type { CSSProperties } from 'react'
import { GREETING_LOW_CONTRAST, greetingCss, minContrast, THEME_BG, type GreetingGradient } from '../lib/greetingGradient'
import './GreetingNick.css'

interface GreetingNickProps {
  nickname: string
  /* null — стандартный вид из HomeView.css */
  gradient: GreetingGradient | null
  className?: string
}

/** Ник в приветствии на главной (и в предпросмотре редактора) */
export default function GreetingNick({ nickname, gradient, className = '' }: GreetingNickProps) {
  if (!gradient) return <span className={`home-nick ${className}`}>{nickname}</span>

  const rtl = typeof document !== 'undefined' && document.documentElement.dir === 'rtl'
  /* Почти сливается с фоном темы — добавляем тонкую обводку цветом текста, чтобы ник читался */
  const classes = [
    'home-nick',
    'is-custom',
    gradient.shimmer ? 'shimmer' : '',
    minContrast(gradient, THEME_BG.dark) < GREETING_LOW_CONTRAST ? 'low-dark' : '',
    minContrast(gradient, THEME_BG.light) < GREETING_LOW_CONTRAST ? 'low-light' : '',
    className,
  ].filter(Boolean).join(' ')

  return (
    <span className={classes} style={{ '--greet-grad': greetingCss(gradient, rtl) } as CSSProperties}>
      {nickname}
    </span>
  )
}
