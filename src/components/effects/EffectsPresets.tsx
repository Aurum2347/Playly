/* Пресеты: встроенные и свои (сохранить, применить, переименовать, удалить) */
import { useState } from 'react'
import { useI18n } from '../../i18n'
import { type EffectsSettings, BUILTIN_PRESETS, MAX_PRESET_NAME, MAX_USER_PRESETS, builtinSettings, cleanPresetName, matchPreset } from '../../lib/effects/model'
import { deleteUserPreset, renameUserPreset, saveUserPreset, userPresets } from '../../lib/effects/store'

interface Props {
  fx: EffectsSettings
  onApply: (next: EffectsSettings) => void
}

export default function EffectsPresets({ fx, onApply }: Props) {
  const { t } = useI18n()
  const mine = userPresets()
  const match = matchPreset(fx, mine)
  const [name, setName] = useState('')
  const [editing, setEditing] = useState<{ id: string; name: string } | null>(null)
  const [deleting, setDeleting] = useState<string | null>(null)
  const [error, setError] = useState('')

  const save = () => {
    const clean = cleanPresetName(name)
    if (!clean) return
    const exists = mine.some((p) => p.name.toLowerCase() === clean.toLowerCase())
    if (!exists && mine.length >= MAX_USER_PRESETS) { setError(t('effects.presets.limit')); return }
    if (saveUserPreset(clean, fx)) { setName(''); setError('') }
  }
  const rename = () => {
    if (!editing) return
    if (renameUserPreset(editing.id, editing.name)) { setEditing(null); setError('') }
    else if (cleanPresetName(editing.name)) setError(t('effects.presets.exists'))
  }

  return (
    <section className="tew-card fx-presets" aria-labelledby="fxPresetsTitle">
      <h3 id="fxPresetsTitle" className="tew-card-title">{t('effects.presets.title')}</h3>
      <div className="tem-presets fx-chips">
        {BUILTIN_PRESETS.map((p) => (
          <button
            key={p.id} type="button" className={`tem-preset ${match?.builtin === p.id ? 'active' : ''}`}
            aria-pressed={match?.builtin === p.id}
            onClick={() => { const s = builtinSettings(p.id); if (s) onApply(s) }}
          >
            {t(`effects.preset.${p.id}`)}
          </button>
        ))}
      </div>

      <div className="tem-label fx-sub-title">{t('effects.presets.mine')}</div>
      {mine.length === 0 && <div className="tem-hint">{t('effects.presets.emptyMine')}</div>}
      {mine.length > 0 && (
        <ul className="fx-mine">
          {mine.map((p) => (
            <li key={p.id} className={`fx-mine-row ${match?.user === p.id ? 'active' : ''}`}>
              {editing?.id === p.id ? (
                <form className="fx-name-form" onSubmit={(e) => { e.preventDefault(); rename() }}>
                  <input
                    className="tem-input" autoFocus maxLength={MAX_PRESET_NAME} value={editing.name}
                    aria-label={t('effects.presets.rename')}
                    onChange={(e) => setEditing({ id: p.id, name: e.target.value })}
                    onKeyDown={(e) => { if (e.key === 'Escape') { e.stopPropagation(); setEditing(null) } }}
                  />
                  <button type="submit" className="btn btn-primary">{t('common.save')}</button>
                  <button type="button" className="btn" onClick={() => setEditing(null)}>{t('common.cancel')}</button>
                </form>
              ) : deleting === p.id ? (
                <div className="fx-name-form" role="alertdialog" aria-label={t('effects.presets.confirmDelete', { name: p.name })}>
                  <span className="fx-mine-ask" dir="auto">{t('effects.presets.confirmDelete', { name: p.name })}</span>
                  <button type="button" className="btn fx-danger" onClick={() => { deleteUserPreset(p.id); setDeleting(null) }}>{t('effects.presets.delete')}</button>
                  <button type="button" className="btn" onClick={() => setDeleting(null)}>{t('common.cancel')}</button>
                </div>
              ) : (
                <>
                  <button type="button" className="fx-mine-apply" aria-pressed={match?.user === p.id} onClick={() => onApply(p.settings)} dir="auto">
                    {p.name}
                  </button>
                  <button type="button" className="btn fx-mine-btn" onClick={() => { setDeleting(null); setEditing({ id: p.id, name: p.name }) }}>
                    {t('effects.presets.rename')}
                  </button>
                  <button type="button" className="btn fx-mine-btn" onClick={() => { setEditing(null); setDeleting(p.id) }}>
                    {t('effects.presets.delete')}
                  </button>
                </>
              )}
            </li>
          ))}
        </ul>
      )}

      <form className="fx-name-form fx-save-form" onSubmit={(e) => { e.preventDefault(); save() }}>
        <input
          className="tem-input" maxLength={MAX_PRESET_NAME} value={name} placeholder={t('effects.presets.namePlaceholder')}
          aria-label={t('effects.presets.save')} onChange={(e) => { setName(e.target.value); setError('') }}
        />
        <button type="submit" className="btn" disabled={!cleanPresetName(name)}>{t('effects.presets.save')}</button>
      </form>
      {error && <div className="tem-hint fx-error" role="alert">{error}</div>}
    </section>
  )
}
