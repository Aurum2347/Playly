/* ===== Встроенные языки интерфейса =====
 * ru и en зашиты в сборку целиком (на них список изменений и запасные строки). Остальные лежат в
 * locales/<id>.json и подгружаются, только когда выбраны. Морзе собирается из английского на лету.
 * Модуль без зависимостей от Tauri и React: его проверяют тесты.
 */

export type BaseLang = 'ru' | 'en'

export interface LangInfo {
  id: string
  /* Флаг или значок в списке языков */
  flag: string
  /* Название на самом языке */
  title: string
  /* official — настоящие языки (их выбирает автоопределение), fun — шуточные */
  kind: 'official' | 'fun'
  /* Откуда брать строки, которых нет в переводе, и список изменений */
  base: BaseLang
  /* Язык для дат, чисел, форм множественного числа и атрибута lang */
  locale: string
  rtl?: boolean
}

const o = (id: string, flag: string, title: string, extra: Partial<LangInfo> = {}): LangInfo => ({
  id,
  flag,
  title,
  kind: 'official',
  base: 'en',
  locale: id,
  ...extra,
})
const fun = (id: string, flag: string, title: string, base: BaseLang, locale: string): LangInfo => ({
  id,
  flag,
  title,
  kind: 'fun',
  base,
  locale,
})

export const LANGUAGES: LangInfo[] = [
  o('ru', '🇷🇺', 'Русский', { base: 'ru' }),
  o('en', '🇬🇧', 'English'),
  o('uk', '🇺🇦', 'Українська'),
  o('be', '🇧🇾', 'Беларуская', { base: 'ru' }),
  o('kk', '🇰🇿', 'Қазақша', { base: 'ru' }),
  o('uz', '🇺🇿', 'Oʻzbekcha'),
  o('az', '🇦🇿', 'Azərbaycanca'),
  o('ka', '🇬🇪', 'ქართული'),
  o('hy', '🇦🇲', 'Հայերեն'),
  o('pl', '🇵🇱', 'Polski'),
  o('cs', '🇨🇿', 'Čeština'),
  o('sk', '🇸🇰', 'Slovenčina'),
  o('bg', '🇧🇬', 'Български'),
  o('sr', '🇷🇸', 'Српски'),
  o('de', '🇩🇪', 'Deutsch'),
  o('fr', '🇫🇷', 'Français'),
  o('es', '🇪🇸', 'Español'),
  o('it', '🇮🇹', 'Italiano'),
  o('pt-BR', '🇧🇷', 'Português (Brasil)'),
  o('pt-PT', '🇵🇹', 'Português (Portugal)'),
  o('nl', '🇳🇱', 'Nederlands'),
  o('sv', '🇸🇪', 'Svenska'),
  o('fi', '🇫🇮', 'Suomi'),
  o('ro', '🇷🇴', 'Română'),
  o('hu', '🇭🇺', 'Magyar'),
  o('el', '🇬🇷', 'Ελληνικά'),
  o('tr', '🇹🇷', 'Türkçe'),
  o('zh-CN', '🇨🇳', '简体中文'),
  o('zh-TW', '🇹🇼', '繁體中文'),
  o('ja', '🇯🇵', '日本語'),
  o('ko', '🇰🇷', '한국어'),
  o('id', '🇮🇩', 'Bahasa Indonesia'),
  o('vi', '🇻🇳', 'Tiếng Việt'),
  o('th', '🇹🇭', 'ไทย'),
  o('hi', '🇮🇳', 'हिन्दी'),
  o('ar', '🇸🇦', 'العربية', { rtl: true }),
  o('fa', '🇮🇷', 'فارسی', { rtl: true }),
  o('he', '🇮🇱', 'עברית', { rtl: true }),
  fun('pirate-ru', '🏴‍☠️', 'Пиратский', 'ru', 'ru'),
  fun('pirate-en', '🏴‍☠️', 'Pirate Speak', 'en', 'en'),
  fun('lolcat-ru', '🐱', 'ЛОЛКОТ', 'ru', 'ru'),
  fun('lolcat-en', '🐱', 'LOLCAT', 'en', 'en'),
  fun('morse', '📡', '−− −−− ·−· ··· ·', 'en', 'en'),
  fun('la', '🏛️', 'Latina', 'en', 'la'),
]

const byId = new Map(LANGUAGES.map((l) => [l.id, l]))
export const getLang = (id: string): LangInfo | undefined => byId.get(id)
export const isBuiltInLang = (id: unknown): id is string => typeof id === 'string' && byId.has(id)

/* Язык для Intl (даты, числа). Латыни в Intl нет — даты для неё как в английском */
export function intlLocale(id: string): string {
  const info = byId.get(id)
  if (!info) return navigator.language || 'en-US'
  if (info.locale === 'la') return 'en-GB'
  if (info.locale === 'ru') return 'ru-RU'
  if (info.locale === 'en') return 'en-US'
  return info.locale
}

/* Форма множественного числа для языка (one/few/many/other…) */
const pluralCache = new Map<string, Intl.PluralRules>()
/* Правил числа для латыни в Intl нет (взялись бы правила языка системы) — как в английском: 1 и всё остальное */
export const pluralLocale = (id: string): string => {
  const locale = byId.get(id)?.locale ?? id
  return locale === 'la' ? 'en' : locale
}
export function pluralForm(id: string, n: number): string {
  const locale = pluralLocale(id)
  let rules = pluralCache.get(locale)
  if (!rules) {
    try {
      rules = new Intl.PluralRules(locale)
    } catch {
      rules = new Intl.PluralRules('en')
    }
    pluralCache.set(locale, rules)
  }
  return rules.select(n)
}

/* ===== Автоопределение по языкам системы =====
 * Берём языки ОС по порядку предпочтения. Точное совпадение (pt-BR) → по основе (pt → pt-BR,
 * zh-Hant/zh-HK → zh-TW). Если перевода нет: для языков, где обычно читают по-русски, — русский,
 * иначе английский. Шуточные языки автоопределение не выбирает никогда.
 */
const RU_FALLBACK = new Set(['ky', 'tg', 'tk', 'os', 'ba', 'tt', 'cv', 'sah', 'ce', 'mo'])
export function detectLanguage(prefs: readonly string[]): string {
  const official = LANGUAGES.filter((l) => l.kind === 'official')
  for (const raw of prefs) {
    if (!raw) continue
    const tag = raw.replace('_', '-').toLowerCase()
    const exact = official.find((l) => l.id.toLowerCase() === tag)
    if (exact) return exact.id
    const [lang, ...rest] = tag.split('-')
    if (lang === 'zh') {
      const traditional = rest.some((p) => ['hant', 'tw', 'hk', 'mo'].includes(p))
      return traditional ? 'zh-TW' : 'zh-CN'
    }
    if (lang === 'pt') return rest.includes('pt') || rest.includes('ao') || rest.includes('mz') ? 'pt-PT' : 'pt-BR'
    /* iw, in — старые коды иврита и индонезийского */
    const alias = lang === 'iw' ? 'he' : lang === 'in' ? 'id' : lang
    const base = official.find((l) => l.id === alias)
    if (base) return base.id
    if (RU_FALLBACK.has(lang)) return 'ru'
  }
  return 'en'
}
