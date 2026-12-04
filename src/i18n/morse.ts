/* ===== Шуточный язык «Азбука Морзе» =====
 * Строится из английского словаря: каждая буква → точки и тире, буквы через пробел, слова через « / ».
 * {переменные} остаются как есть, чтобы в них подставлялись числа и названия. Символы, которых нет
 * в азбуке (эмодзи, стрелки), тоже не трогаем. Модуль без зависимостей: его проверяют тесты.
 */

const CODE: Record<string, string> = {
  a: '.-', b: '-...', c: '-.-.', d: '-..', e: '.', f: '..-.', g: '--.', h: '....', i: '..', j: '.---',
  k: '-.-', l: '.-..', m: '--', n: '-.', o: '---', p: '.--.', q: '--.-', r: '.-.', s: '...', t: '-',
  u: '..-', v: '...-', w: '.--', x: '-..-', y: '-.--', z: '--..',
  '0': '-----', '1': '.----', '2': '..---', '3': '...--', '4': '....-', '5': '.....', '6': '-....',
  '7': '--...', '8': '---..', '9': '----.',
  '.': '.-.-.-', ',': '--..--', '?': '..--..', '!': '-.-.--', "'": '.----.', '’': '.----.', '"': '.-..-.',
  '/': '-..-.', '(': '-.--.', ')': '-.--.-', '&': '.-...', ':': '---...', ';': '-.-.-.', '=': '-...-',
  '+': '.-.-.', '-': '-....-', _: '..--.-', '@': '.--.-.',
}

const DOT = '·'
const DASH = '−'
const pretty = (code: string) => code.replace(/\./g, DOT).replace(/-/g, DASH)

/* Одно слово (без пробелов) → коды букв через пробел */
function word(w: string): string {
  const out: string[] = []
  for (const ch of w) {
    const code = CODE[ch.toLowerCase()]
    out.push(code ? pretty(code) : ch)
  }
  return out.join(' ')
}

/* Текст без {переменных} */
function plain(text: string): string {
  return text
    .split(/\s+/)
    .filter(Boolean)
    .map(word)
    .join(' / ')
}

/* Одна строка текста: {переменные} не кодируем */
function line(text: string): string {
  const out: string[] = []
  for (const part of text.split(/(\{\w+\})/)) {
    if (!part) continue
    if (/^\{\w+\}$/.test(part)) out.push(part)
    else {
      const encoded = plain(part)
      if (encoded) out.push(encoded)
    }
  }
  return out.join(' ')
}

/* Переводы строк внутри текста сохраняем */
export const toMorse = (text: string): string => text.split('\n').map(line).join('\n')

/* Весь словарь: строки и списки строк кодируем, вложенные разделы обходим */
export function morseDict<T>(dict: T): T {
  if (typeof dict === 'string') return toMorse(dict) as T
  if (Array.isArray(dict)) return dict.map((v) => morseDict(v)) as T
  if (dict && typeof dict === 'object') {
    const out: Record<string, unknown> = {}
    for (const [k, v] of Object.entries(dict as Record<string, unknown>)) out[k] = morseDict(v)
    return out as T
  }
  return dict
}
