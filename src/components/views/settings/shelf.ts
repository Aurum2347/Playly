import { useEffect, useRef, useState } from 'react'
import { invoke } from '@tauri-apps/api/core'
import { appDataDir, join } from '@tauri-apps/api/path'
import { mkdir } from '@tauri-apps/plugin-fs'

/* ===== Логика вкладок «Темы» и «Плагины» (компоненты — в ExtensionShelf.tsx) ===== */

/** Папка appData/playly/<name>: создаётся при первом открытии и показывается в проводнике */
export async function openAppFolder(name: 'themes' | 'plugins'): Promise<void> {
  const dir = await join(await appDataDir(), 'playly', name)
  await mkdir(dir, { recursive: true })
  await invoke('reveal_item_in_dir', { path: dir })
}

/**
 * Короткая подсказка под кнопками («Скоро», ошибка открытия папки).
 * Живёт несколько секунд; role="status" — её зачитывает экранный диктор.
 */
export function useShelfHint(ms = 3500) {
  const [hint, setHint] = useState<{ text: string; error: boolean } | null>(null)
  const timer = useRef<number | undefined>(undefined)
  useEffect(() => () => window.clearTimeout(timer.current), [])
  const show = (text: string, error = false) => {
    window.clearTimeout(timer.current)
    setHint({ text, error })
    timer.current = window.setTimeout(() => setHint(null), ms)
  }
  return [hint, show] as const
}
