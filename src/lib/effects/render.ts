/*
 * «Сохранить как…»: трек с эффектами просчитывается в OfflineAudioContext той же цепочкой,
 * что звучит в плеере (EffectsChain), и пишется в WAV кусками через src-tauri/src/effects.rs.
 * Пишется во временный файл, целевой появляется только после успешного конца.
 */
import { invoke } from '@tauri-apps/api/core'
import { readFile, remove } from '@tauri-apps/plugin-fs'
import { EffectsChain } from './chain'
import { type EffectsSettings, effectRate, fadeGainAt, renderedSeconds } from './model'
import { WAV_HEADER_BYTES, encodePcm16, headroomScale, makeRng, peakOf, wavHeader } from './wav'

export const RENDER_SAMPLE_RATE = 44100
/* Дольше — не хватит памяти вкладки (исходник и результат целиком в памяти) */
export const MAX_RENDER_SECONDS = 40 * 60
const CHUNK_FRAMES = 1 << 19

export type RenderStage = 'decode' | 'render' | 'write'

export interface RenderMeta {
  title: string
  artist: string
  album: string
  /* Исходный файл: из него копируется обложка */
  source?: string
  /* Файл обложки из библиотеки, если в исходнике её нет */
  cover?: string
}

export interface RenderOptions {
  path: string
  fx: EffectsSettings
  target: string
  meta: RenderMeta
  signal?: AbortSignal
  onProgress?: (fraction: number, stage: RenderStage) => void
}

export class RenderCancelled extends Error {
  constructor() { super('cancelled') }
}

export class RenderTooLong extends Error {
  readonly seconds: number
  constructor(seconds: number) { super('too long'); this.seconds = seconds }
}

function check(signal?: AbortSignal) {
  if (signal?.aborted) throw new RenderCancelled()
}

async function decodeBytes(bytes: Uint8Array): Promise<AudioBuffer> {
  const ctx = new OfflineAudioContext(2, 1, RENDER_SAMPLE_RATE)
  /* decodeAudioData забирает буфер — отдаём копию только нужного куска */
  const copy = bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength) as ArrayBuffer
  return ctx.decodeAudioData(copy)
}

/** Расшифровать файл: сначала средствами браузера, если не вышло — через ffmpeg (как в плеере) */
export async function decodeTrack(path: string): Promise<AudioBuffer> {
  try {
    return await decodeBytes(await readFile(path))
  } catch (first) {
    let wav: string
    try {
      wav = await invoke<string>('decode_media_audio', { path })
    } catch {
      throw first
    }
    try {
      return await decodeBytes(await readFile(wav))
    } finally {
      await remove(wav).catch(() => {})
    }
  }
}

/** Просчитать эффекты над готовым буфером (без записи) — им же пользуются проверки */
export async function renderBuffer(
  source: AudioBuffer,
  fx: EffectsSettings,
  signal?: AbortSignal,
  onProgress?: (fraction: number) => void,
): Promise<AudioBuffer> {
  const sr = source.sampleRate
  const seconds = renderedSeconds(source.duration, fx)
  if (seconds > MAX_RENDER_SECONDS) throw new RenderTooLong(seconds)
  const frames = Math.max(1, Math.ceil(seconds * sr))
  const ctx = new OfflineAudioContext(2, frames, sr)
  const node = ctx.createBufferSource()
  node.buffer = source
  node.playbackRate.value = effectRate(fx)
  const chain = new EffectsChain(ctx, { instant: true })
  chain.apply(fx)
  node.connect(chain.input)
  chain.output.connect(ctx.destination)
  node.start(0)
  return new Promise<AudioBuffer>((resolve, reject) => {
    let done = false
    const finish = (err: unknown, out?: AudioBuffer) => {
      if (done) return
      done = true
      chain.dispose()
      if (out) resolve(out)
      else reject(err)
    }
    /* Остановки по ходу просчёта: прогресс и отмена (после отмены просчёт так и стоит на паузе
       и уходит вместе с контекстом — дальше считать незачем) */
    const steps = 20
    for (let i = 1; i < steps; i++) {
      ctx.suspend((seconds * i) / steps).then(() => {
        if (signal?.aborted) { finish(new RenderCancelled()); return }
        onProgress?.(i / steps)
        void ctx.resume()
      }, () => {})
    }
    ctx.startRendering().then((out) => {
      if (signal?.aborted) finish(new RenderCancelled())
      else { onProgress?.(1); finish(null, out) }
    }, (e) => finish(e))
  })
}

/** Байты WAV кусками: заголовок вместе с первым куском. Чистая функция — её проверяют тесты */
export function* wavChunks(out: AudioBuffer | { numberOfChannels: number; length: number; sampleRate: number; getChannelData(c: number): Float32Array }, fx: EffectsSettings, chunkFrames = CHUNK_FRAMES): Generator<Uint8Array, void, void> {
  const channels: Float32Array[] = []
  for (let c = 0; c < out.numberOfChannels; c++) channels.push(out.getChannelData(c))
  const scale = headroomScale(peakOf(channels))
  const total = out.length / out.sampleRate
  const gainAt = fx.fade.on ? (frame: number) => fadeGainAt(frame / out.sampleRate, total, fx) : undefined
  const rng = makeRng()
  const header = wavHeader(out.length, channels.length, out.sampleRate)
  for (let start = 0; start < out.length || start === 0; start += chunkFrames) {
    const pcm = encodePcm16(channels, start, Math.min(out.length, start + chunkFrames), scale, rng, gainAt)
    if (start > 0) { yield pcm; continue }
    const first = new Uint8Array(WAV_HEADER_BYTES + pcm.length)
    first.set(header)
    first.set(pcm, WAV_HEADER_BYTES)
    yield first
    if (out.length === 0) break
  }
}

export interface RenderResult {
  path: string
  /* Удалось ли записать теги и обложку */
  tagged: boolean
  seconds: number
}

/** Полный путь: расшифровать → просчитать → записать WAV. Отмена — RenderCancelled */
export async function renderToWav(opts: RenderOptions): Promise<RenderResult> {
  const { signal, onProgress } = opts
  onProgress?.(0, 'decode')
  const source = await decodeTrack(opts.path)
  check(signal)
  const out = await renderBuffer(source, opts.fx, signal, (f) => onProgress?.(0.1 + f * 0.6, 'render'))
  check(signal)
  const job = await invoke<number>('effects_render_begin', { target: opts.target })
  let offset = 0
  try {
    const expected = WAV_HEADER_BYTES + out.length * out.numberOfChannels * 2
    for (const chunk of wavChunks(out, opts.fx)) {
      check(signal)
      offset = await invoke<number>('effects_render_chunk', chunk, {
        headers: { 'playly-job': String(job), 'playly-offset': String(offset) },
      })
      onProgress?.(0.7 + 0.3 * (offset / expected), 'write')
    }
    check(signal)
    const done = await invoke<{ path: string; tagged: boolean }>('effects_render_finish', {
      job, expectedBytes: expected, meta: opts.meta,
    })
    return { ...done, seconds: out.duration }
  } catch (e) {
    await invoke('effects_render_cancel', { job }).catch(() => {})
    throw e
  }
}
