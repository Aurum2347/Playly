/*
 * Граф эффектов Web Audio: один и тот же для воспроизведения (AudioContext, плавно) и для
 * сохранения в файл (OfflineAudioContext, сразу). Скорость меняет не граф, а источник:
 * в плеере — playbackRate у <audio> без сохранения тональности, в файле — у AudioBufferSourceNode.
 *
 * Блоки создаются при первом включении и вставляются в цепочку; выключенный блок пропускает
 * звук через «сухой» GainNode, а его тяжёлая часть (свёртка, задержка, LFO) отключается от входа.
 */
import { type EffectsSettings, reverbSeconds } from './model'
import { makeRng } from './wav'

type BlockId = 'gain' | 'karaoke' | 'lofi' | 'bass' | 'echo' | 'reverb' | 'eightD'
const ORDER: BlockId[] = ['gain', 'karaoke', 'lofi', 'bass', 'echo', 'reverb', 'eightD']

/* Сглаживание параметров, с (≈ 95 % пути за 3τ) */
const TAU = 0.03
/* Через сколько после выключения отсоединять тяжёлую часть, мс */
const DETACH_MS = 250

interface Block {
  id: BlockId
  input: GainNode
  output: GainNode
  dry: GainNode
  wet: GainNode
  /* Вход тяжёлой части; null — блок без обработки «сбоку» (gain) */
  head: AudioNode | null
  attached: boolean
  on: boolean
  detachTimer: ReturnType<typeof setTimeout> | null
  /* Свои узлы и состояние блока */
  nodes: Record<string, AudioNode | null>
  state: Record<string, number>
}

/** Импульс реверберации: стереошум с экспоненциальным затуханием (−60 дБ к концу) и мягким верхом */
export function makeImpulse(ctx: BaseAudioContext, size: number): AudioBuffer {
  const sr = ctx.sampleRate
  const pre = Math.round(sr * (0.008 + size * 0.022))
  const len = Math.max(1, Math.round(reverbSeconds(size) * sr))
  const buf = ctx.createBuffer(2, pre + len, sr)
  const rng = makeRng(0x51f15e + Math.round(size * 1000))
  for (let c = 0; c < 2; c++) {
    const d = buf.getChannelData(c)
    let lp = 0
    for (let i = 0; i < len; i++) {
      const t = i / len
      /* Чем дальше, тем глуше: одно-полюсный фильтр с растущим сглаживанием */
      const a = 0.15 + 0.7 * t
      lp = lp * a + (rng() * 2 - 1) * (1 - a)
      d[pre + i] = lp * Math.exp(-6.9 * t)
    }
  }
  return buf
}

/** Кривая lo-fi: мягкая перегрузка tanh и огрубление амплитуды до `bits` разрядов */
export function lofiCurve(amount: number, points = 4096): Float32Array<ArrayBuffer> {
  const drive = 1 + amount * 3
  const bits = 16 - amount * 9
  const levels = Math.pow(2, bits - 1)
  const norm = Math.tanh(drive)
  const curve = new Float32Array(points)
  for (let i = 0; i < points; i++) {
    const x = (i / (points - 1)) * 2 - 1
    const y = Math.tanh(drive * x) / norm
    curve[i] = Math.round(y * levels) / levels
  }
  return curve
}

/** Компенсация громкости lo-fi: перегрузка поднимает тихие места в drive/tanh(drive) раз —
 * снимаем половину этого подъёма в дБ, чтобы включение не било по ушам, но звук остался «плотным» */
export function lofiMakeup(amount: number): number {
  const drive = 1 + Math.min(1, Math.max(0, amount)) * 3
  return 0.9 / Math.sqrt(drive / Math.tanh(drive))
}

/** Срез lo-fi, Гц: 12 кГц (почти незаметно) … 1.8 кГц (старое радио) */
export function lofiCutoff(amount: number): number {
  return 12000 * Math.pow(0.15, Math.min(1, Math.max(0, amount)))
}

export class EffectsChain {
  readonly input: GainNode
  readonly output: GainNode
  private ctx: BaseAudioContext
  private instant: boolean
  private blocks: Block[] = []
  private disposed = false

  constructor(ctx: BaseAudioContext, opts: { instant?: boolean } = {}) {
    this.ctx = ctx
    this.instant = !!opts.instant
    this.input = ctx.createGain()
    this.output = ctx.createGain()
    this.input.connect(this.output)
  }

  /** Применить настройки; null — всё выключить */
  apply(fx: EffectsSettings | null) {
    if (this.disposed) return
    const want: Record<BlockId, boolean> = {
      gain: !!fx?.gain.on && Math.abs(fx.gain.db) > 1e-3,
      karaoke: !!fx?.karaoke.on && fx.karaoke.amount > 0,
      lofi: !!fx?.lofi.on && fx.lofi.amount > 0,
      bass: !!fx?.bass.on && fx.bass.gain > 0,
      echo: !!fx?.echo.on && fx.echo.mix > 0,
      reverb: !!fx?.reverb.on && fx.reverb.mix > 0,
      eightD: !!fx?.eightD.on && fx.eightD.depth > 0,
    }
    for (const id of ORDER) {
      let b = this.blocks.find((x) => x.id === id)
      if (!b && !want[id]) continue
      if (!b) b = this.insert(id)
      if (want[id] && fx) {
        this.attach(b)
        this.update(b, fx)
      }
      this.setOn(b, want[id], fx)
    }
  }

  dispose() {
    this.disposed = true
    for (const b of this.blocks) {
      if (b.detachTimer) clearTimeout(b.detachTimer)
      const osc = b.nodes.lfo as OscillatorNode | null
      try { osc?.stop() } catch { /* уже остановлен */ }
      for (const n of Object.values(b.nodes)) n?.disconnect()
      b.input.disconnect(); b.dry.disconnect(); b.wet.disconnect(); b.output.disconnect()
    }
    this.blocks = []
    this.input.disconnect()
  }

  /* ===== Устройство блоков ===== */

  private set(p: AudioParam, v: number) {
    if (this.instant) {
      p.value = v
      return
    }
    const now = this.ctx.currentTime
    p.cancelScheduledValues(now)
    p.setTargetAtTime(v, now, TAU)
  }

  /** Создать блок и вставить его в цепочку на своё место (звук не меняется: сухой путь = 1) */
  private insert(id: BlockId): Block {
    const ctx = this.ctx
    const b: Block = {
      id, input: ctx.createGain(), output: ctx.createGain(), dry: ctx.createGain(), wet: ctx.createGain(),
      head: null, attached: false, on: false, detachTimer: null, nodes: {}, state: {},
    }
    b.wet.gain.value = 0
    b.input.connect(b.dry)
    b.dry.connect(b.output)
    b.wet.connect(b.output)
    this.build(b)

    const at = ORDER.indexOf(id)
    const before = this.blocks.filter((x) => ORDER.indexOf(x.id) < at)
    const after = this.blocks.filter((x) => ORDER.indexOf(x.id) > at)
    const prev: AudioNode = before.length ? before[before.length - 1].output : this.input
    const next: AudioNode = after.length ? after[0].input : this.output
    prev.connect(b.input)
    b.output.connect(next)
    try { prev.disconnect(next) } catch { /* не было соединения */ }
    this.blocks = [...before, b, ...after]
    return b
  }

  private build(b: Block) {
    const ctx = this.ctx
    const n = b.nodes
    switch (b.id) {
      case 'gain':
        break
      case 'karaoke': {
        /* Голос обычно по центру: L − R его убирает; низ возвращаем из суммы, чтобы не пропал бас */
        const tap = ctx.createGain()
        tap.channelCount = 2
        tap.channelCountMode = 'explicit'
        const split = ctx.createChannelSplitter(2)
        const r = ctx.createGain()
        r.gain.value = -1
        const side = ctx.createGain()
        side.channelCount = 1
        side.channelCountMode = 'explicit'
        side.gain.value = 0.7
        const hp = ctx.createBiquadFilter()
        hp.type = 'highpass'
        hp.frequency.value = 150
        const low = ctx.createBiquadFilter()
        low.type = 'lowpass'
        low.frequency.value = 150
        tap.connect(split)
        split.connect(side, 0)
        split.connect(r, 1)
        r.connect(side)
        side.connect(hp)
        hp.connect(b.wet)
        tap.connect(low)
        low.connect(b.wet)
        Object.assign(n, { tap, split, r, side, hp, low })
        b.head = tap
        break
      }
      case 'lofi': {
        const hp = ctx.createBiquadFilter()
        hp.type = 'highpass'
        hp.frequency.value = 90
        const lp = ctx.createBiquadFilter()
        lp.type = 'lowpass'
        lp.Q.value = 0.5
        const shaper = ctx.createWaveShaper()
        shaper.oversample = '2x'
        const makeup = ctx.createGain()
        makeup.gain.value = 0.9
        hp.connect(lp)
        lp.connect(shaper)
        shaper.connect(makeup)
        makeup.connect(b.wet)
        Object.assign(n, { hp, lp, shaper, makeup })
        b.state.amount = -1
        b.head = hp
        break
      }
      case 'bass': {
        const pre = ctx.createGain()
        const shelf = ctx.createBiquadFilter()
        shelf.type = 'lowshelf'
        shelf.frequency.value = 110
        pre.connect(shelf)
        shelf.connect(b.wet)
        Object.assign(n, { pre, shelf })
        b.head = pre
        break
      }
      case 'echo': {
        const delay = ctx.createDelay(1.5)
        const tone = ctx.createBiquadFilter()
        tone.type = 'lowpass'
        tone.frequency.value = 4500
        const fb = ctx.createGain()
        fb.gain.value = 0
        delay.connect(tone)
        tone.connect(fb)
        fb.connect(delay)
        delay.connect(b.wet)
        Object.assign(n, { delay, tone, fb })
        b.head = delay
        break
      }
      case 'reverb': {
        const tap = ctx.createGain()
        Object.assign(n, { tap, conv: null, cg: null })
        b.state.size = -1
        b.head = tap
        break
      }
      case 'eightD': {
        const pan = ctx.createStereoPanner()
        pan.pan.value = 0
        const depth = ctx.createGain()
        depth.connect(pan.pan)
        pan.connect(b.wet)
        Object.assign(n, { pan, depth, lfo: null })
        b.head = pan
        break
      }
    }
  }

  private attach(b: Block) {
    if (b.detachTimer) {
      clearTimeout(b.detachTimer)
      b.detachTimer = null
    }
    if (b.attached || !b.head) return
    b.input.connect(b.head)
    b.attached = true
    if (b.id === 'eightD' && !b.nodes.lfo) {
      const lfo = this.ctx.createOscillator()
      lfo.type = 'sine'
      lfo.frequency.value = b.state.rate || 0.15
      lfo.connect(b.nodes.depth as GainNode)
      lfo.start()
      b.nodes.lfo = lfo
    }
  }

  private detach(b: Block) {
    b.detachTimer = null
    if (!b.attached || !b.head || b.on) return
    try { b.input.disconnect(b.head) } catch { /* уже отсоединён */ }
    b.attached = false
    const lfo = b.nodes.lfo as OscillatorNode | null
    if (lfo) {
      try { lfo.stop() } catch { /* уже остановлен */ }
      lfo.disconnect()
      b.nodes.lfo = null
    }
  }

  private setOn(b: Block, on: boolean, fx: EffectsSettings | null) {
    b.on = on
    let dry = 1
    let wet = 0
    if (on && fx) {
      switch (b.id) {
        case 'gain': dry = Math.pow(10, fx.gain.db / 20); break
        case 'karaoke': dry = 1 - fx.karaoke.amount; wet = fx.karaoke.amount; break
        case 'echo': wet = fx.echo.mix; break
        /* Сильный «зал» чуть приглушает прямой звук, как в настоящем помещении */
        case 'reverb': dry = 1 - fx.reverb.mix * 0.3; wet = fx.reverb.mix * 1.4; break
        default: dry = 0; wet = 1
      }
    }
    this.set(b.dry.gain, dry)
    this.set(b.wet.gain, wet)
    if (!on && b.attached && !b.detachTimer) {
      if (this.instant) this.detach(b)
      else b.detachTimer = setTimeout(() => this.detach(b), DETACH_MS)
    }
  }

  private update(b: Block, fx: EffectsSettings) {
    const n = b.nodes
    switch (b.id) {
      case 'lofi': {
        const a = fx.lofi.amount
        this.set((n.lp as BiquadFilterNode).frequency, lofiCutoff(a))
        this.set((n.makeup as GainNode).gain, lofiMakeup(a))
        /* Кривую пересчитываем только при заметной смене силы: замена кривой на лету — короткий шов */
        if (Math.abs(a - b.state.amount) > 0.02) {
          (n.shaper as WaveShaperNode).curve = lofiCurve(a)
          b.state.amount = a
        }
        break
      }
      case 'bass': {
        const g = fx.bass.gain
        this.set((n.shelf as BiquadFilterNode).gain, g)
        /* Запас под подъём низа, чтобы громкие треки не перегружались */
        this.set((n.pre as GainNode).gain, Math.pow(10, (-g * 0.45) / 20))
        break
      }
      case 'echo':
        this.set((n.delay as DelayNode).delayTime, fx.echo.time)
        this.set((n.fb as GainNode).gain, fx.echo.feedback)
        break
      case 'reverb':
        if (Math.abs(fx.reverb.size - b.state.size) > 0.02) this.swapImpulse(b, fx.reverb.size)
        break
      case 'eightD': {
        b.state.rate = fx.eightD.rate
        const lfo = n.lfo as OscillatorNode | null
        if (lfo) this.set(lfo.frequency, fx.eightD.rate)
        this.set((n.depth as GainNode).gain, fx.eightD.depth)
        break
      }
      default:
        break
    }
  }

  /** Новый импульс — в новый ConvolverNode с перекрёстным переходом: замена буфера на лету щёлкает */
  private swapImpulse(b: Block, size: number) {
    const ctx = this.ctx
    b.state.size = size
    const conv = ctx.createConvolver()
    conv.normalize = true
    conv.buffer = makeImpulse(ctx, size)
    const cg = ctx.createGain()
    const tap = b.nodes.tap as GainNode
    tap.connect(conv)
    conv.connect(cg)
    cg.connect(b.wet)
    const old = { conv: b.nodes.conv, cg: b.nodes.cg as GainNode | null }
    b.nodes.conv = conv
    b.nodes.cg = cg
    if (!old.cg || this.instant) {
      cg.gain.value = 1
      old.conv?.disconnect()
      old.cg?.disconnect()
      return
    }
    cg.gain.value = 0
    this.set(cg.gain, 1)
    this.set(old.cg.gain, 0)
    setTimeout(() => {
      try { tap.disconnect(old.conv as AudioNode) } catch { /* уже отсоединён */ }
      old.conv?.disconnect()
      old.cg?.disconnect()
    }, 400)
  }
}
