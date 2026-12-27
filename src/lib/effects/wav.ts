/*
 * WAV (RIFF, PCM 16 бит) для «Сохранить как…». Модуль без импортов — его проверяет scripts/test.mjs.
 * Заголовок пишется сразу (длина известна заранее), отсчёты — кусками, чтобы большой файл
 * не уходил в Rust одним огромным сообщением.
 */

export const WAV_HEADER_BYTES = 44

/** Заголовок RIFF/WAVE для PCM 16 бит */
export function wavHeader(frames: number, channels: number, sampleRate: number): Uint8Array {
  const bytesPerSample = 2
  const dataBytes = frames * channels * bytesPerSample
  if (dataBytes + 36 > 0xffffffff) throw new Error('WAV больше 4 ГБ')
  const buf = new ArrayBuffer(WAV_HEADER_BYTES)
  const v = new DataView(buf)
  const ascii = (at: number, s: string) => { for (let i = 0; i < s.length; i++) v.setUint8(at + i, s.charCodeAt(i)) }
  ascii(0, 'RIFF')
  v.setUint32(4, 36 + dataBytes, true)
  ascii(8, 'WAVE')
  ascii(12, 'fmt ')
  v.setUint32(16, 16, true)
  v.setUint16(20, 1, true)
  v.setUint16(22, channels, true)
  v.setUint32(24, sampleRate, true)
  v.setUint32(28, sampleRate * channels * bytesPerSample, true)
  v.setUint16(32, channels * bytesPerSample, true)
  v.setUint16(34, 16, true)
  ascii(36, 'data')
  v.setUint32(40, dataBytes, true)
  return new Uint8Array(buf)
}

/* Детерминированный генератор для дизеринга (одинаковый файл при одинаковых настройках) */
export function makeRng(seed = 0x9e3779b9): () => number {
  let s = seed >>> 0
  return () => {
    s ^= s << 13; s >>>= 0
    s ^= s >>> 17
    s ^= s << 5; s >>>= 0
    return s / 0x100000000
  }
}

/**
 * Кусок отсчётов [start, end) в PCM 16 бит, каналы чередуются.
 * scale — общий множитель (понижение пика, чтобы не было перегруза), gainAt — нарастание/затухание по номеру кадра.
 */
export function encodePcm16(
  channels: Float32Array[],
  start: number,
  end: number,
  scale = 1,
  rng: () => number = makeRng(),
  gainAt?: (frame: number) => number,
): Uint8Array {
  const n = Math.max(0, end - start)
  const ch = channels.length
  const out = new Uint8Array(n * ch * 2)
  const v = new DataView(out.buffer)
  let at = 0
  for (let i = 0; i < n; i++) {
    const g = scale * (gainAt ? gainAt(start + i) : 1)
    for (let c = 0; c < ch; c++) {
      let x = channels[c][start + i] * g
      if (!Number.isFinite(x)) x = 0
      /* Треугольный дизеринг ±1 младший разряд */
      let s = Math.round(x * 32767 + (rng() - rng()))
      if (s > 32767) s = 32767
      else if (s < -32768) s = -32768
      v.setInt16(at, s, true)
      at += 2
    }
  }
  return out
}

/** Пик по модулю (NaN и бесконечность считаются нулём) */
export function peakOf(channels: Float32Array[]): number {
  let peak = 0
  for (const data of channels) {
    for (let i = 0; i < data.length; i++) {
      const a = Math.abs(data[i])
      if (a > peak && Number.isFinite(a)) peak = a
    }
  }
  return peak
}

/** Множитель, который опускает пик до −0.3 дБFS; тихий трек не трогаем */
export function headroomScale(peak: number): number {
  const ceiling = 0.966
  return peak > ceiling ? ceiling / peak : 1
}

/** Разбор заголовка (для тестов и проверки результата) */
export function parseWavHeader(bytes: Uint8Array): { channels: number; sampleRate: number; bits: number; dataBytes: number } | null {
  if (bytes.length < WAV_HEADER_BYTES) return null
  const v = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  const tag = (at: number) => String.fromCharCode(...bytes.subarray(at, at + 4))
  if (tag(0) !== 'RIFF' || tag(8) !== 'WAVE' || tag(12) !== 'fmt ' || tag(36) !== 'data') return null
  return { channels: v.getUint16(22, true), sampleRate: v.getUint32(24, true), bits: v.getUint16(34, true), dataBytes: v.getUint32(40, true) }
}
