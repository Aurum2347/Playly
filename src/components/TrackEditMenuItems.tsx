import { useI18n } from '../i18n'
import type { TrackEditSection } from './views/TrackEditModal'

/**
 * «Эффекты…» и «Текст песни…» в контекстном меню трека: открывают «Изменить трек» сразу на нужном разделе.
 * Классы приходят от меню (глобальное .context-item или CSS-модуль «Всех треков»).
 */
export default function TrackEditMenuItems({ itemClass, onPick }: { itemClass: string; onPick: (section: TrackEditSection) => void }) {
  const { t } = useI18n()
  return (
    <>
      <button className={itemClass} onClick={() => onPick('effects')}>
        <svg data-ic="sliders" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
          <line x1="4" y1="21" x2="4" y2="14" /><line x1="4" y1="10" x2="4" y2="3" /><line x1="12" y1="21" x2="12" y2="12" />
          <line x1="12" y1="8" x2="12" y2="3" /><line x1="20" y1="21" x2="20" y2="16" /><line x1="20" y1="12" x2="20" y2="3" />
          <line x1="1" y1="14" x2="7" y2="14" /><line x1="9" y1="8" x2="15" y2="8" /><line x1="17" y1="16" x2="23" y2="16" />
        </svg>
        {t('views.tracks.ctxEffects')}
      </button>
      <button className={itemClass} onClick={() => onPick('lyrics')}>
        <svg data-ic="lyrics" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
          <path d="M4 6h16" /><path d="M4 12h10" /><path d="M4 18h7" /><path d="M17 13v6" /><circle cx="15.5" cy="19" r="1.5" />
        </svg>
        {t('views.tracks.ctxLyrics')}
      </button>
    </>
  )
}
