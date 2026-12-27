import { useEffect, useState } from 'react'
import CardHead from './CardHead'
import Logo from '../../Logo'
import { readSettingsRaw, removeSettingsKeys, writeSettingsRaw } from './helpers'
import { notify, reportError } from '../../../lib/feedback'
import { useI18n } from '../../../i18n'
import { isLinux } from '../../../lib/platform'
import {
  applyIconSvg,
  createIconShortcut,
  ICON_PRESETS,
  normalizeAppIcon,
  PRESET_ICONS,
  resetIcon,
  sameAppIcon,
  STANDARD_ICON,
  storedAppIcon,
  type AppIcon,
  type IconStyle,
} from '../../../lib/appIcon'
import { appIconSvg, presetPreviewUrl } from '../../../lib/appIconAssets'
import standardIconUrl from '../../../../src-tauri/icons/128x128@2x.png'

type Busy = 'apply' | 'reset' | 'shortcut' | null

/* Своя иконка по цветам до первой настройки: инвертированная стандартная, чтобы выбор был заметен */
const FIRST_CUSTOM: IconStyle = { background: '#ffffff', foreground: '#000000', round: false }

/** Картинка иконки для превью: стандартная, готовая или своя по цветам */
function IconPicture({ icon, className = '' }: { icon: AppIcon; className?: string }) {
  if (icon.kind === 'colors') {
    return (
      <span
        className={`icon-art icon-art-colors ${className}`}
        style={{ background: icon.background, color: icon.foreground, borderRadius: icon.round ? '50%' : undefined }}
      >
        <Logo />
      </span>
    )
  }
  const src = icon.kind === 'preset' ? presetPreviewUrl(icon.key) : standardIconUrl
  return <img className={`icon-art ${className}`} src={src} alt="" draggable={false} />
}

/**
 * «Оформление → Иконка»: стандартная, одна из 16 готовых (как в Android) или своя по цветам.
 * Готовые и своя — равноправные варианты одной сетки; редактор цветов открывается у «Своей».
 * Применяется к окну, панели задач, трею и ярлыку.
 */
export default function IconEditor() {
  const { t } = useI18n()
  const [draft, setDraft] = useState<AppIcon>(STANDARD_ICON)
  /* Что стоит на самом деле */
  const [applied, setApplied] = useState<AppIcon>(STANDARD_ICON)
  /* Последние свои цвета: не теряются, если походить по готовым иконкам */
  const [custom, setCustom] = useState<IconStyle>(FIRST_CUSTOM)
  const [busy, setBusy] = useState<Busy>(null)

  useEffect(() => {
    let alive = true
    void readSettingsRaw().then((settings) => {
      if (!alive) return
      const icon = normalizeAppIcon(settings.appIcon)
      setDraft(icon)
      setApplied(icon)
      if (icon.kind === 'colors') setCustom({ background: icon.background, foreground: icon.foreground, round: icon.round })
    })
    return () => {
      alive = false
    }
  }, [])

  const dirty = !sameAppIcon(draft, applied)
  const patchCustom = (next: Partial<IconStyle>) => {
    const style = { ...custom, ...next }
    setCustom(style)
    setDraft({ kind: 'colors', ...style })
  }

  const run = async (kind: Exclude<Busy, null>, action: () => Promise<void>, errorKey: string) => {
    if (busy) return
    setBusy(kind)
    try {
      await action()
    } catch (e) {
      reportError(errorKey, e)
    } finally {
      setBusy(null)
    }
  }

  const applyStandard = async () => {
    await resetIcon()
    await removeSettingsKeys(['appIcon'])
    setApplied(STANDARD_ICON)
  }

  const apply = () =>
    run(
      'apply',
      async () => {
        /* Свои цвета, совпавшие со стандартными, — это просто стандартная иконка */
        const target = normalizeAppIcon(storedAppIcon(draft))
        const svg = appIconSvg(target)
        if (!svg) await applyStandard()
        else {
          await applyIconSvg(svg)
          await writeSettingsRaw({ appIcon: storedAppIcon(target) })
          setApplied(target)
        }
        if (target.kind !== 'colors') setDraft(target)
        notify('iconApplied')
      },
      'iconApply',
    )

  const reset = () =>
    run(
      'reset',
      async () => {
        await applyStandard()
        setDraft(STANDARD_ICON)
      },
      'iconApply',
    )

  const shortcut = () =>
    run(
      'shortcut',
      async () => {
        await createIconShortcut()
        notify('shortcutCreated')
      },
      'shortcutCreate',
    )

  const choices: Array<{ id: string; icon: AppIcon; name: string }> = [
    { id: 'standard', icon: STANDARD_ICON, name: t('iconEditor.standard') },
    ...PRESET_ICONS.map(([key, name]): { id: string; icon: AppIcon; name: string } => ({ id: key, icon: { kind: 'preset', key }, name })),
    { id: 'colors', icon: { kind: 'colors', ...custom }, name: t('iconEditor.custom') },
  ]
  const isChosen = (icon: AppIcon) => (icon.kind === 'colors' ? draft.kind === 'colors' : sameAppIcon(icon, draft))

  return (
    <div className="settings-section">
      <CardHead
        title={t('iconEditor.title')}
        desc={t('settings.appearance.iconSectionDesc')}
        extra={dirty && <span className="icon-unsaved">{t('iconEditor.unsaved')}</span>}
      />

      <div className="icon-editor">
        <IconPicture icon={draft} className="icon-preview" />
        <p className="setting-desc">{t('iconEditor.hint')}</p>
      </div>

      <div className="icon-grid" role="radiogroup" aria-label={t('iconEditor.title')}>
        {choices.map(({ id, icon, name }) => (
          <button
            key={id}
            type="button"
            role="radio"
            className="icon-choice"
            aria-checked={isChosen(icon)}
            title={name}
            onClick={() => setDraft(icon)}
          >
            <IconPicture icon={icon} />
            <span className="icon-choice-name">{name}</span>
          </button>
        ))}
      </div>

      {draft.kind === 'colors' && (
        <div className="icon-custom">
          <p className="setting-desc">{t('iconEditor.customHint')}</p>
          <div className="icon-presets">
            {ICON_PRESETS.map(([background, foreground]) => (
              <button
                key={background + foreground}
                type="button"
                className="icon-swatch"
                aria-pressed={custom.background === background && custom.foreground === foreground}
                aria-label={`${background} / ${foreground}`}
                title={`${background.toUpperCase()} / ${foreground.toUpperCase()}`}
                style={{ background, color: foreground, borderRadius: custom.round ? '50%' : undefined }}
                onClick={() => patchCustom({ background, foreground })}
              >
                <Logo />
              </button>
            ))}
          </div>

          {(['background', 'foreground'] as const).map((key) => (
            <div className="setting-row" key={key}>
              <div className="setting-name">{t(key === 'background' ? 'iconEditor.background' : 'iconEditor.mark')}</div>
              <label className="icon-color">
                <span>{custom[key].toUpperCase()}</span>
                <input
                  aria-label={t(key === 'background' ? 'iconEditor.backgroundColor' : 'iconEditor.markColor')}
                  type="color"
                  value={custom[key]}
                  onChange={(event) => patchCustom({ [key]: event.target.value.toLowerCase() })}
                />
              </label>
            </div>
          ))}

          <div className="setting-row">
            <span className="setting-name">{t('iconEditor.shape')}</span>
            <div className="player-segmented">
              {[false, true].map((round) => (
                <button key={String(round)} type="button" aria-pressed={custom.round === round} onClick={() => patchCustom({ round })}>
                  {t(round ? 'iconEditor.circle' : 'iconEditor.square')}
                </button>
              ))}
            </div>
          </div>
        </div>
      )}

      <div className="icon-actions">
        <button className="btn btn-primary" disabled={busy !== null || !dirty} onClick={() => void apply()}>
          {busy === 'apply' ? t('iconEditor.applying') : t('iconEditor.apply')}
        </button>
        <button
          className="btn"
          disabled={busy !== null || (applied.kind === 'standard' && draft.kind === 'standard')}
          onClick={() => void reset()}
        >
          {t('iconEditor.reset')}
        </button>
        {/* Ярлык строится из уже применённой иконки, поэтому без неё кнопка не нужна */}
        <button className="btn" disabled={busy !== null || applied.kind === 'standard' || dirty} onClick={() => void shortcut()}>
          {t('iconEditor.shortcut')}
        </button>
      </div>
      {/* Подсказка про панель задач Windows; на Linux значок в доке берётся из .desktop-файла */}
      {!isLinux && <p className="setting-desc">{t('iconEditor.note')}</p>}
    </div>
  )
}
