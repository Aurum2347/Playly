import { useEffect, useState } from 'react'
import { invoke } from '@tauri-apps/api/core'

/*
 * Установка без установщика (2.0.9): Playly.exe сам копирует себя в %LOCALAPPDATA%\Playly,
 * пишет записи в «Приложения» и привязку .playly (src-tauri/src/install.rs).
 * Сборка для Microsoft Store (store) ставится и обновляется только через Store.
 */

export interface InstallStatus {
  /* Можно ставить и удалять из приложения: Windows, не Store, не отладочная сборка */
  supported: boolean
  /* Сборка для Microsoft Store: самообновления нет */
  store: boolean
  /* В системе есть установленная копия (запись в «Приложениях» и её .exe на месте) */
  installed: boolean
  /* Запущена именно установленная копия */
  runningInstalled: boolean
  /* Папка установленной копии */
  dir: string | null
  /* Версия установленной копии */
  installedVersion: string | null
}

/* Ответ, когда спросить Rust не вышло (Linux, старое ядро, браузер): ничего не предлагаем */
const FALLBACK: InstallStatus = {
  supported: false,
  store: false,
  installed: false,
  runningInstalled: false,
  dir: null,
  installedVersion: null,
}

function normalize(raw: Partial<InstallStatus> | null | undefined): InstallStatus {
  if (!raw || typeof raw !== 'object') return FALLBACK
  return {
    supported: raw.supported === true,
    store: raw.store === true,
    installed: raw.installed === true,
    runningInstalled: raw.runningInstalled === true,
    dir: typeof raw.dir === 'string' && raw.dir ? raw.dir : null,
    installedVersion: typeof raw.installedVersion === 'string' && raw.installedVersion ? raw.installedVersion : null,
  }
}

let cached: Promise<InstallStatus> | null = null

/** Состояние установки; запрос к Rust делается один раз, refresh — перечитать заново */
export function getInstallStatus(refresh = false): Promise<InstallStatus> {
  if (!cached || refresh) {
    cached = invoke<Partial<InstallStatus>>('install_status')
      .then(normalize)
      .catch((e) => {
        console.warn('[install] install_status недоступен:', e)
        return FALLBACK
      })
  }
  return cached
}

/** Сборка для Microsoft Store (быстрый ответ из кеша) */
export async function isStoreBuild(): Promise<boolean> {
  return (await getInstallStatus()).store
}

/** Хук: null, пока ответ не пришёл; reload — перечитать после установки или удаления */
export function useInstallStatus(): [InstallStatus | null, () => void] {
  const [status, setStatus] = useState<InstallStatus | null>(null)
  const [tick, setTick] = useState(0)
  useEffect(() => {
    let alive = true
    void getInstallStatus(tick > 0).then((s) => {
      if (alive) setStatus(s)
    })
    return () => {
      alive = false
    }
  }, [tick])
  return [status, () => setTick((n) => n + 1)]
}

/** Скопировать этот Playly.exe в систему (поверх установленной копии, если есть); путь к установленному .exe */
export async function installApp(desktop: boolean): Promise<string> {
  const path = await invoke<string>('install_app', { desktop })
  cached = null
  return path
}

/** Закрыть эту копию и открыть установленную */
export async function relaunchInstalled(): Promise<void> {
  await invoke('relaunch_installed')
}

/** Установить и сразу перейти в установленную копию */
export async function installAndRelaunch(desktop: boolean): Promise<void> {
  await installApp(desktop)
  await relaunchInstalled()
}

/**
 * Удалить установленную копию. Если запущена она сама (или удаляются данные) — Rust закрывает приложение,
 * иначе портативная копия продолжает работать.
 */
export async function uninstallApp(removeData: boolean): Promise<void> {
  await invoke('uninstall_app', { removeData })
  cached = null
}
