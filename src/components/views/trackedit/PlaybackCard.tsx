import { useI18n } from '../../../i18n'
import { CHANNEL_MODES, type ChannelMode } from '../../../lib/audioEngine'

interface PlaybackCardProps {
  speed: number
  onSpeed: (v: number) => void
  channelMode: ChannelMode | null
  onChannelMode: (m: ChannelMode | null) => void
  discordHidden: boolean
  onDiscordHidden: (v: boolean) => void
}

const fmtSpeed = (v: number) => String(Math.round(v * 100) / 100) + '×'
const PRESETS = [0.5, 0.75, 1, 1.25, 1.5, 2]

/** Колонка «Воспроизведение»: скорость, моно/стерео и Discord */
export default function PlaybackCard(p: PlaybackCardProps) {
  const { t } = useI18n()
  const pct = ((p.speed - 0.5) / 1.5) * 100
  return (
    <section className="tew-card tew-area-play" aria-labelledby="tewPlayTitle">
      <h3 id="tewPlayTitle" className="tew-card-title">{t('views.trackEdit.playbackTitle')}</h3>
      <div className="tem-speed-head">
        <span className="tem-label">
          <svg data-ic="clock" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><circle cx="12" cy="12" r="10" /><polyline points="12 6 12 12 16 14" /></svg>
          <span className="tew-ellipsis">{t('views.trackEdit.speed')}</span>
        </span>
        <span className="tem-speed-value">{fmtSpeed(p.speed)}</span>
      </div>
      <input
        type="range" className="tem-slider" min="0.5" max="2" step="0.05" value={p.speed}
        aria-label={t('views.trackEdit.speed')}
        onChange={(e) => p.onSpeed(parseFloat(e.target.value))}
        style={{ background: `linear-gradient(to right, var(--accent) ${pct}%, var(--element-strong) ${pct}%)` }}
      />
      <div className="tem-presets">
        {PRESETS.map((v) => (
          <button type="button" key={v} className={`tem-preset ${Math.abs(p.speed - v) < 0.001 ? 'active' : ''}`} onClick={() => p.onSpeed(v)}>
            {fmtSpeed(v)}
          </button>
        ))}
      </div>

      <div className="tem-speed-head">
        <span className="tem-label">{t('channels.trackLabel')}</span>
      </div>
      <div className="tem-presets tem-presets-tight">
        <button type="button" className={`tem-preset ${p.channelMode === null ? 'active' : ''}`} onClick={() => p.onChannelMode(null)}>
          {t('channels.global')}
        </button>
        {CHANNEL_MODES.map((m) => (
          <button type="button" key={m} className={`tem-preset ${p.channelMode === m ? 'active' : ''}`} onClick={() => p.onChannelMode(m)}>
            {t(`channels.${m}`)}
          </button>
        ))}
      </div>
      <div className="tem-hint">{t('channels.stereoNote')}</div>

      <label className="tem-switch">
        <span className="tem-switch-text">
          <span className="tem-label">{t('views.trackEdit.discordHidden')}</span>
          <span className="tem-hint">{t('views.trackEdit.discordHiddenDesc')}</span>
        </span>
        <span className="toggle">
          <input type="checkbox" checked={p.discordHidden} onChange={(e) => p.onDiscordHidden(e.target.checked)} />
          <span className="toggle-slider"></span>
        </span>
      </label>
    </section>
  )
}
