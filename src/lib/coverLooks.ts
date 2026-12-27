import { coverSeed, lookFromColor, lookFromSeed, lookTint, normalizeHex, type CoverLook } from './coverArt'

/* Вид считается один раз на ключ: в длинных списках строки перерисовываются часто */
const cache = new Map<string, CoverLook>()
export function lookForSeed(seed: string): CoverLook {
  let look = cache.get(seed)
  if (!look) {
    if (cache.size > 8000) cache.clear()
    look = lookFromSeed(seed)
    cache.set(seed, look)
  }
  return look
}

export type TrackLike = { title?: string | null; artist?: string | null; filePath?: string | null }
export type PlaylistLike = { name?: string | null; color?: string | null }

export const trackLook = (t: TrackLike): CoverLook => lookForSeed(coverSeed(t))
/* У плейлиста свой цвет (из «Изменить плейлист») важнее автоматического */
export const playlistLook = (pl: PlaylistLike): CoverLook => {
  const color = normalizeHex(pl.color)
  return color ? lookFromColor(color) : lookForSeed(`pl\u0000${(pl.name ?? '').trim().toLowerCase()}`)
}
/** "r, g, b" для подсветки фона, когда у трека нет картинки */
export const trackTint = (t: TrackLike | null | undefined): string | null => (t ? lookTint(trackLook(t)) : null)
