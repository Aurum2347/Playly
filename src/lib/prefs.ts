import { useSyncExternalStore } from 'react'
import { readSettingsRaw, writeSettingsRaw } from '../components/views/settings/helpers'
import { normalizeChannelMode, type ChannelMode } from './audioEngine'

/*
 * Настройки 2.0.7, которые нужны сразу в нескольких местах (плеер, шапка, настройки, списки).
 * Хранятся в settings.json отдельными ключами; читает и пишет их только главное окно.
 */

export interface AppPrefs {
  /* Общий режим каналов; у трека может быть свой */
  channelMode: ChannelMode
  /* Пауза, если отключились наушники или выбранное устройство */
  pauseOnDeviceLoss: boolean
  /* Режим экономии ресурсов */
  powerSave: boolean
  /* Рекомендацию включить экономию уже показывали — больше не навязываем */
  powerSavePrompted: boolean
  /* Режим стримера: окна Playly не попадают в запись и демонстрацию экрана */
  streamer: boolean
  /* Напоминать (раз за запуск), что после закрытия окна Playly работает в трее */
  trayNotice: boolean
}

export const DEFAULT_PREFS: AppPrefs = {
  channelMode: 'original',
  pauseOnDeviceLoss: true,
  powerSave: false,
  powerSavePrompted: false,
  streamer: false,
  trayNotice: true,
}

/* Ключи в settings.json */
const KEYS = {
  channelMode: 'channelMode',
  pauseOnDeviceLoss: 'pauseOnDeviceLoss',
  powerSave: 'powerSave',
  powerSavePrompted: 'powerSavePrompted',
  streamer: 'streamerMode',
  trayNotice: 'trayNotice',
} as const satisfies Record<keyof AppPrefs, string>

/* В 2.0.7 здесь был объект { window, audio, device, last }: от него остаётся только скрытие окон */
function normalizeStreamer(raw: unknown): boolean {
  if (typeof raw === 'boolean') return raw
  return typeof raw === 'object' && raw !== null && (raw as { window?: unknown }).window === true
}

export function normalizePrefs(raw: Record<string, unknown>): AppPrefs {
  return {
    channelMode: normalizeChannelMode(raw[KEYS.channelMode]),
    pauseOnDeviceLoss: raw[KEYS.pauseOnDeviceLoss] !== false,
    powerSave: raw[KEYS.powerSave] === true,
    powerSavePrompted: raw[KEYS.powerSavePrompted] === true,
    streamer: normalizeStreamer(raw[KEYS.streamer]),
    trayNotice: raw[KEYS.trayNotice] !== false,
  }
}

let prefs: AppPrefs = DEFAULT_PREFS
let loaded = false
const listeners = new Set<() => void>()
const emit = () => listeners.forEach((fn) => fn())

export async function loadPrefs() {
  prefs = normalizePrefs(await readSettingsRaw().catch(() => ({})))
  loaded = true
  emit()
  return prefs
}

export const prefsLoaded = () => loaded
export const getPrefs = () => prefs

export function updatePrefs(patch: Partial<AppPrefs>) {
  prefs = { ...prefs, ...patch }
  emit()
  const out: Record<string, unknown> = {}
  for (const key of Object.keys(patch) as Array<keyof AppPrefs>) out[KEYS[key]] = prefs[key]
  void writeSettingsRaw(out).catch(() => {})
}

/** Кнопка в шапке: включить или выключить режим стримера */
export function toggleStreamer() {
  updatePrefs({ streamer: !prefs.streamer })
}

const subscribe = (fn: () => void) => {
  listeners.add(fn)
  return () => {
    listeners.delete(fn)
  }
}

export function usePrefs(): AppPrefs {
  return useSyncExternalStore(subscribe, () => prefs)
}

/** Сколько треков на странице списка: в режиме экономии — 25 */
export function usePageSize(normal = 100): number {
  const { powerSave } = usePrefs()
  return powerSave ? 25 : normal
}
