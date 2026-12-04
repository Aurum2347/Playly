import { exists } from '@tauri-apps/plugin-fs'
import { join } from '@tauri-apps/api/path'
import { useEffect, useState } from 'react'
import WhatsNewModal from './WhatsNewModal'
import { applyIconSvg, normalizeAppIcon } from '../lib/appIcon'
import { appIconSvg } from '../lib/appIconAssets'
import {
  readSettingsRaw,
  writeSettingsRaw,
  removeSettingsKeys,
  getFontsDir,
  activateFont,
  deactivateFont,
  applyTheme,
  loadThemeSetting,
} from './views/settings/helpers'
import { APP_VERSION } from '../lib/version'

/* Каждый шаг сам по себе: не загрузился шрифт — тема и иконка всё равно применяются */
async function step(name: string, run: () => Promise<void>) {
  try {
    await run()
  } catch (e) {
    console.error(`Оформление (${name}) не применилось:`, e)
  }
}

/**
 * Один раз при запуске: тема, свой шрифт, своя иконка окна и трея,
 * а после обновления — предложение посмотреть список изменений.
 */
export default function PersonalizationHost({ onOpenChanges }: { onOpenChanges: () => void }) {
  const [updated, setUpdated] = useState(false)
  /* Версия до обновления — для «2.0.8 → 2.1.0» в окне; null, если неизвестна */
  const [fromVersion, setFromVersion] = useState<string | null>(null)

  useEffect(() => {
    let alive = true
    void (async () => {
      const settings = await readSettingsRaw()
      if (!alive) return

      await step('theme', async () => {
        applyTheme(await loadThemeSetting())
        if ('customTheme' in settings) await removeSettingsKeys(['customTheme'])
      })

      await step('font', async () => {
        const font = settings.customFont as { file?: unknown } | undefined
        if (typeof font?.file !== 'string' || /[\\/]/.test(font.file)) return
        const path = await join(await getFontsDir(), font.file)
        if (await exists(path)) await activateFont(path)
        else {
          deactivateFont()
          await removeSettingsKeys(['customFont'])
        }
      })

      await step('icon', async () => {
        const svg = appIconSvg(normalizeAppIcon(settings.appIcon))
        if (svg) await applyIconSvg(svg)
      })

      if (!alive) return
      /* Первый запуск после онбординга версию уже записал — окно не появится */
      const seen = settings.lastSeenVersion
      const changed = settings.pendingUpdateVersion === APP_VERSION || (typeof seen === 'string' && seen !== APP_VERSION)
      setFromVersion(typeof seen === 'string' && seen !== APP_VERSION ? seen : null)
      setUpdated(changed)
      if (seen !== APP_VERSION || settings.pendingUpdateVersion != null) {
        await writeSettingsRaw({ lastSeenVersion: APP_VERSION, pendingUpdateVersion: null, pendingUpdateNotes: null })
      }
    })()
    return () => {
      alive = false
    }
  }, [])

  return (
    <WhatsNewModal
      open={updated}
      from={fromVersion}
      onClose={() => setUpdated(false)}
      onOpenChanges={() => {
        setUpdated(false)
        onOpenChanges()
      }}
    />
  )
}
