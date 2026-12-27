/* Карточки эффектов: переключатель, описание и ползунки параметров. Изменения сразу звучат */
import { useI18n } from '../../i18n'
import { type EffectId, type EffectsSettings, EFFECT_IDS, PARAMS } from '../../lib/effects/model'
import { formatParam, sliderFill } from './labels'

interface Props {
  fx: EffectsSettings
  onChange: (next: EffectsSettings) => void
}

type Block = Record<string, number | boolean>

export default function EffectsControls({ fx, onChange }: Props) {
  const { t } = useI18n()
  const patch = (id: EffectId, part: Block) => {
    onChange({ ...fx, [id]: { ...(fx[id] as unknown as Block), ...part } } as EffectsSettings)
  }

  return (
    <div className="fx-grid">
      {EFFECT_IDS.map((id) => {
        const block = fx[id] as unknown as Block
        const on = block.on === true
        const name = t(`effects.fx.${id}`)
        return (
          <section key={id} className={`tew-card fx-item ${on ? 'is-on' : ''}`} data-fx={id} aria-labelledby={`fxTitle-${id}`}>
            <label className="tem-switch fx-item-head">
              <span className="tem-switch-text">
                <span id={`fxTitle-${id}`} className="tem-label fx-item-title">{name}</span>
                <span className="tem-hint">{t(`effects.desc.${id}`)}</span>
              </span>
              <span className="toggle">
                <input
                  type="checkbox" checked={on} aria-label={t('effects.toggle', { name })}
                  onChange={(e) => patch(id, { on: e.target.checked })}
                />
                <span className="toggle-slider"></span>
              </span>
            </label>
            <div className="fx-params" aria-disabled={!on}>
              {PARAMS[id].map((spec) => {
                const v = block[spec.key] as number
                const label = t(`effects.params.${id}.${spec.key}`)
                return (
                  <div key={spec.key} className="fx-param">
                    <div className="fx-param-head">
                      <span className="fx-param-name">{label}</span>
                      <span className="fx-param-value">{formatParam(spec, v, t)}</span>
                    </div>
                    <input
                      type="range" className="tem-slider fx-slider"
                      min={spec.min} max={spec.max} step={spec.step} value={v}
                      aria-label={`${name}: ${label}`}
                      aria-valuetext={formatParam(spec, v, t)}
                      style={{ background: sliderFill(spec, v) }}
                      /* Ползунок выключенного эффекта сразу включает его — так быстрее */
                      onChange={(e) => patch(id, { [spec.key]: parseFloat(e.target.value), on: true })}
                      onDoubleClick={() => patch(id, { [spec.key]: spec.def })}
                    />
                  </div>
                )
              })}
            </div>
          </section>
        )
      })}
    </div>
  )
}
