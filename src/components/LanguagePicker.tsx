import { useMemo, useState } from 'react'
import Twemoji from './Twemoji'
import { LANGUAGES, useI18n, type LangInfo } from '../i18n'
import './LanguagePicker.css'

/* Поиск без регистра и диакритики: «portugues» находит «Português» */
const fold = (s: string) =>
  s
    .normalize('NFD')
    .replace(/\p{M}/gu, '')
    .toLowerCase()

interface Props {
  selected: string
  onSelect: (id: string) => void
  /* Показывать свои переводы из папки languages (в настройках — да, в приветствии — нет) */
  showCustom?: boolean
}

/**
 * Список языков с поиском: встроенные настоящие, шуточные и свои переводы.
 * Каждый язык подписан на языке интерфейса и на самом себе — так обратно можно найти и русский,
 * и английский из любого непонятного интерфейса (в том числе из азбуки Морзе).
 */
export default function LanguageList({ selected, onSelect, showCustom = false }: Props) {
  const { t, langName, customLangs } = useI18n()
  const [query, setQuery] = useState('')
  const q = fold(query.trim())

  const named = useMemo(
    () => LANGUAGES.map((l) => ({ info: l, name: langName(l.id) })),
    [langName]
  )
  const match = (...texts: string[]) => !q || texts.some((s) => fold(s).includes(q))

  /* Настоящие языки — по алфавиту языка интерфейса, но текущий и ru/en сверху */
  const official = named
    .filter((l) => l.info.kind === 'official' && match(l.name, l.info.title, l.info.id))
    .sort((a, b) => {
      const pin = (l: LangInfo) => (l.id === 'ru' || l.id === 'en' ? 0 : 1)
      return pin(a.info) - pin(b.info) || a.name.localeCompare(b.name)
    })
  const fun = named.filter((l) => l.info.kind === 'fun' && match(l.name, l.info.title, l.info.id))
  const custom = showCustom ? customLangs.filter((c) => match(c.title, c.id)) : []

  const item = (id: string, flag: string, name: string, native: string, extra = '', title?: string) => (
    <div
      key={id}
      role="option"
      aria-selected={selected === id}
      className={`language-item ${selected === id ? 'selected' : ''} ${extra}`}
      onClick={() => onSelect(id)}
      title={title}
    >
      <span className="language-flag">
        <Twemoji text={flag} />
      </span>
      <span className="language-name">{name}</span>
      <span className="language-native">{native}</span>
    </div>
  )

  const empty = official.length === 0 && fun.length === 0 && custom.length === 0

  return (
    <div className="language-picker">
      <input
        className="input-field language-search"
        type="search"
        value={query}
        onChange={(e) => setQuery(e.target.value)}
        placeholder={t('settings.system.langSearch')}
        aria-label={t('settings.system.langSearch')}
        spellCheck={false}
      />
      <div className="language-list" role="listbox">
        {official.length > 0 && <div className="language-group">{t('settings.system.langGroups.official')}</div>}
        {official.map(({ info, name }) => item(info.id, info.flag, name, info.title))}

        {fun.length > 0 && <div className="language-group">{t('settings.system.langGroups.fun')}</div>}
        {fun.map(({ info, name }) => item(info.id, info.flag, name, info.title))}

        {custom.length > 0 && <div className="language-group">{t('settings.system.langGroups.custom')}</div>}
        {custom.map((cl) =>
          item(
            cl.id,
            cl.iconemoji,
            cl.title,
            cl.error ? t('settings.system.langBroken') : cl.id,
            cl.error ? 'broken' : '',
            cl.error ? t('settings.system.langBroken') : undefined
          )
        )}

        {empty && <div className="language-empty">{t('settings.system.langNothing')}</div>}
      </div>
    </div>
  )
}
