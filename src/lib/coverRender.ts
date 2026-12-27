import { clampIconScale, coverGlyph, coverSymbol, DEFAULT_COVER_GLYPH, type CoverArtLook, type CoverGlyph } from './coverArt'

/*
 * Картинка обложки из вида CoverLook — тот же рисунок, что у CSS-заглушки (CoverPlaceholder),
 * только настоящим файлом: так созданная обложка видна везде, включая медиа-панель Windows.
 */

export interface CoverRenderOptions {
  size?: number
  /* Подпись внизу обложки (название и исполнитель); пустая — без подписи */
  title?: string
  artist?: string
}

/* Готовый значок из сетки 24 × 24 с центром в (cx, cy) и стороной box */
function drawGlyph(ctx: CanvasRenderingContext2D, g: CoverGlyph, cx: number, cy: number, box: number, color: string): void {
  if (!g.parts.length) return
  ctx.save()
  ctx.translate(cx - box / 2, cy - box / 2)
  ctx.scale(box / 24, box / 24)
  ctx.globalAlpha = 0.92
  ctx.strokeStyle = color
  ctx.fillStyle = color
  ctx.lineWidth = 1.7
  ctx.lineCap = 'round'
  ctx.lineJoin = 'round'
  for (const part of g.parts) {
    const path = new Path2D(part.d)
    if (part.fill) ctx.fill(path)
    ctx.stroke(path)
  }
  ctx.restore()
}

/* Свой символ (буквы, эмодзи): вписан в квадрат box по настоящим границам рисунка, а не по метрикам шрифта */
function drawSymbol(ctx: CanvasRenderingContext2D, text: string, cx: number, cy: number, box: number, color: string, font: string): void {
  if (!text) return
  ctx.save()
  ctx.fillStyle = color
  ctx.globalAlpha = 0.92
  ctx.textAlign = 'left'
  ctx.textBaseline = 'alphabetic'
  const family = `${font}, "Segoe UI Emoji", "Apple Color Emoji", "Noto Color Emoji", sans-serif`
  const base = 100
  ctx.font = `700 ${base}px ${family}`
  const m = ctx.measureText(text)
  const w = m.actualBoundingBoxLeft + m.actualBoundingBoxRight
  const h = m.actualBoundingBoxAscent + m.actualBoundingBoxDescent
  const k = w > 0 && h > 0 ? box / Math.max(w, h) : box / base
  ctx.font = `700 ${base * k}px ${family}`
  const x = cx - ((m.actualBoundingBoxRight - m.actualBoundingBoxLeft) * k) / 2
  const y = cy + ((m.actualBoundingBoxAscent - m.actualBoundingBoxDescent) * k) / 2
  ctx.fillText(text, x, y)
  ctx.restore()
}


/* Отрезать текст многоточием по ширине */
function fitText(ctx: CanvasRenderingContext2D, text: string, max: number): string {
  if (ctx.measureText(text).width <= max) return text
  let lo = 0
  let hi = text.length
  while (lo < hi) {
    const mid = (lo + hi + 1) >> 1
    if (ctx.measureText(`${text.slice(0, mid).trimEnd()}…`).width <= max) lo = mid
    else hi = mid - 1
  }
  return `${text.slice(0, lo).trimEnd()}…`
}

/** Нарисовать обложку на холсте size × size */
export function drawCover(canvas: HTMLCanvasElement, look: CoverArtLook, opts: CoverRenderOptions = {}): void {
  const size = opts.size ?? 1000
  canvas.width = size
  canvas.height = size
  const ctx = canvas.getContext('2d')
  if (!ctx) return
  const s = size
  /* Линейный градиент под углом CSS: 0° — снизу вверх, по часовой стрелке */
  const rad = (look.angle * Math.PI) / 180
  const dx = Math.sin(rad)
  const dy = -Math.cos(rad)
  const half = (Math.abs(dx) + Math.abs(dy)) * (s / 2)
  const lin = ctx.createLinearGradient(s / 2 - dx * half, s / 2 - dy * half, s / 2 + dx * half, s / 2 + dy * half)
  lin.addColorStop(0, look.a)
  lin.addColorStop(1, look.b)
  ctx.fillStyle = lin
  ctx.fillRect(0, 0, s, s)

  /* Блик слева сверху и тень справа снизу — эллипсы, как radial-gradient в CSS */
  const glow = (cx: number, cy: number, rx: number, ry: number, color: string, alpha: number, end: number) => {
    ctx.save()
    ctx.translate(cx, cy)
    ctx.scale(1, ry / rx)
    const g = ctx.createRadialGradient(0, 0, 0, 0, 0, rx)
    g.addColorStop(0, `rgba(${color}, ${alpha})`)
    g.addColorStop(end, `rgba(${color}, 0)`)
    ctx.fillStyle = g
    ctx.fillRect(-cx, -cy * (rx / ry), s, s * (rx / ry))
    ctx.restore()
  }
  /* Радиусы те же, что в CoverPlaceholder.css: 120% × 90% и 90% × 80% */
  glow(s * 0.22, s * 0.1, s * 1.2, s * 0.9, '255, 255, 255', 0.2, 0.55)
  glow(s * 0.88, s * 1.0, s * 0.9, s * 0.8, '0, 0, 0', 0.16, 0.6)

  /* Бороздки пластинки — те же радиусы, что у CSS-заглушки */
  ctx.save()
  ctx.strokeStyle = 'rgba(255, 255, 255, 0.06)'
  ctx.lineWidth = Math.max(1, s / 320)
  for (const r of [s * 0.18, s * 0.27, s * 0.36]) {
    ctx.beginPath()
    ctx.arc(s / 2, s / 2, r, 0, Math.PI * 2)
    ctx.stroke()
  }
  ctx.restore()

  /* Значок — по умолчанию нотка на 40% стороны, как в CSS-заглушке; с подписью — чуть выше центра */
  const withText = !!(opts.title || opts.artist)
  const glyph = s * clampIconScale(look.iconScale)
  const gy = withText ? s * 0.42 : s / 2
  const font = getComputedStyle(document.body).fontFamily || 'system-ui, sans-serif'
  const icon = look.icon ?? { kind: 'glyph', id: DEFAULT_COVER_GLYPH }
  if (icon.kind === 'text') drawSymbol(ctx, coverSymbol(icon.text), s / 2, gy, glyph, look.fg, font)
  else drawGlyph(ctx, coverGlyph(icon.id) ?? coverGlyph(DEFAULT_COVER_GLYPH)!, s / 2, gy, glyph, look.fg)

  if (withText) {
    const pad = s * 0.08
    const max = s - pad * 2
    ctx.fillStyle = look.fg
    ctx.textAlign = 'center'
    ctx.textBaseline = 'alphabetic'
    if (opts.title) {
      ctx.font = `700 ${Math.round(s * 0.072)}px ${font}`
      ctx.fillText(fitText(ctx, opts.title, max), s / 2, s * (opts.artist ? 0.8 : 0.84))
    }
    if (opts.artist) {
      ctx.globalAlpha = 0.78
      ctx.font = `500 ${Math.round(s * 0.05)}px ${font}`
      ctx.fillText(fitText(ctx, opts.artist, max), s / 2, s * (opts.title ? 0.88 : 0.84))
      ctx.globalAlpha = 1
    }
  }
}

/** Готовая обложка JPEG 0.92 (по умолчанию 1000 × 1000): в ~10 раз легче PNG, полос на градиенте не видно */
export async function renderCoverImage(look: CoverArtLook, opts: CoverRenderOptions = {}): Promise<Uint8Array | null> {
  const canvas = document.createElement('canvas')
  drawCover(canvas, look, opts)
  const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, 'image/jpeg', 0.92))
  if (!blob) return null
  return new Uint8Array(await blob.arrayBuffer())
}
