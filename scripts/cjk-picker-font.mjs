/* ===== Крошечный шрифт для названий языков CJK в списке языков =====
 * Список языков показывает все названия сразу (简体中文, 繁體中文, 日本語, 한국어). На голом Linux без
 * системных шрифтов CJK они были бы квадратиками, а тащить полный шрифт CJK ради 12 знаков — мегабайты.
 * Скрипт берёт названия из src/i18n/registry.ts, вырезает их знаки из Noto Sans CJK SC/TC/JP/KR
 * (notofonts/noto-cjk на GitHub, тег закреплён, при запуске качается ~23 МБ) и пишет в src/i18n/fonts/
 * по woff2 на регион и cjk-names.css с @font-face и unicode-range ровно на эти знаки. Каждый знак
 * берётся из шрифта своего языка: 体 — из китайского упрощённого, 語 — из японского. Если знак есть у
 * двух языков (中, 文), его отдаёт первый.
 *
 * Запуск после правки названий: node scripts/cjk-picker-font.mjs
 */
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs'
import subsetFont from 'subset-font'

const NOTO_CJK_TAG = 'Sans2.004'
const FAMILY = 'Playly CJK Names'
const root = new URL('../', import.meta.url)
const outDir = new URL('src/i18n/fonts/', root)

/* Порядок важен: общий знак (中, 文) достаётся первому языку */
const REGIONS = [
  { lang: 'zh-CN', key: 'sc' },
  { lang: 'zh-TW', key: 'tc' },
  { lang: 'ja', key: 'jp' },
  { lang: 'ko', key: 'kr' },
]

/* Иероглифы, кана, хангыль и полноширинные формы — всё, чего нет в Inter */
const isCjk = (cp) =>
  (cp >= 0x1100 && cp <= 0x11ff) ||
  (cp >= 0x2e80 && cp <= 0x9fff) ||
  (cp >= 0xa960 && cp <= 0xa97f) ||
  (cp >= 0xac00 && cp <= 0xd7ff) ||
  (cp >= 0xf900 && cp <= 0xfaff) ||
  (cp >= 0xfe30 && cp <= 0xfe4f) ||
  (cp >= 0xff00 && cp <= 0xffef) ||
  (cp >= 0x20000 && cp <= 0x3134f)

/* Названия языков из реестра: o('id', 'флаг', 'название' … и fun(…) */
const registry = readFileSync(new URL('src/i18n/registry.ts', root), 'utf8')
const titles = [...registry.matchAll(/^\s*(?:o|fun)\('([^']+)',\s*'[^']*',\s*'([^']+)'/gm)].map((m) => ({ id: m[1], title: m[2] }))
if (titles.length < 40) throw new Error(`В реестре нашлось только ${titles.length} языков — формат registry.ts поменялся?`)

/* Знак → регион: свой регион для CJK-языков, китайский упрощённый для остальных */
const owner = new Map()
for (const r of REGIONS) {
  for (const t of titles.filter((x) => x.id === r.lang)) {
    for (const ch of t.title) if (isCjk(ch.codePointAt(0)) && !owner.has(ch)) owner.set(ch, r.key)
  }
}
for (const t of titles) {
  for (const ch of t.title) if (isCjk(ch.codePointAt(0)) && !owner.has(ch)) owner.set(ch, 'sc')
}

/* Шрифт региона целиком (Noto Sans CJK из notofonts/noto-cjk, тег закреплён): у Fontsource иероглифы
   разложены по десяткам файлов, а отсюда выходит ровно один woff2 на регион */
const source = (key) => `https://raw.githubusercontent.com/notofonts/noto-cjk/${NOTO_CJK_TAG}/Sans/SubsetOTF/${key.toUpperCase()}/NotoSans${key.toUpperCase()}-Regular.otf`
async function get(url) {
  const res = await fetch(url)
  if (!res.ok) throw new Error(`${url}: HTTP ${res.status}`)
  return Buffer.from(await res.arrayBuffer())
}
const hex = (cp) => `U+${cp.toString(16).toUpperCase()}`

mkdirSync(outDir, { recursive: true })
const blocks = []
let total = 0
for (const r of REGIONS) {
  const chars = [...owner].filter(([, k]) => k === r.key).map(([ch]) => ch)
  if (!chars.length) continue
  const woff2 = await subsetFont(await get(source(r.key)), chars.join(''), { targetFormat: 'woff2' })
  const name = `cjk-names-${r.key}.woff2`
  writeFileSync(new URL(name, outDir), woff2)
  total += woff2.length
  const cps = chars.map((ch) => ch.codePointAt(0)).sort((x, y) => x - y)
  blocks.push(
    `/* ${r.lang}: ${chars.join('')} (Noto Sans CJK ${r.key.toUpperCase()}) */
` +
      `@font-face {
  font-family: '${FAMILY}';
  font-style: normal;
  font-display: swap;
  font-weight: 400;
` +
      `  src: url(./${name}) format('woff2');
  unicode-range: ${cps.map(hex).join(',')};
}
`
  )
  console.log(`${name}: ${chars.join('')} — ${woff2.length} байт`)
}

const header =
  `/* ===== ${FAMILY}: знаки CJK из названий языков =====\n` +
  ` * Создан scripts/cjk-picker-font.mjs из Noto Sans CJK SC/TC/JP/KR (notofonts/noto-cjk ${NOTO_CJK_TAG}, лицензия OFL).\n` +
  ` * Руками не править: после изменения названий в registry.ts запустить скрипт заново.\n */\n`
writeFileSync(new URL('cjk-names.css', outDir), header + blocks.join('\n'))
console.log(`Всего ${owner.size} знаков, ${total} байт`)
