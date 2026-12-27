import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import ts from 'typescript'

async function moduleAt(path) {
  const source = readFileSync(new URL(`../${path}`, import.meta.url), 'utf8')
    .replace(/^import .*from '@tauri-apps\/api\/core'\r?\n/gm, 'const invoke = async () => null;\n')
    .replace(/^import .*from '@tauri-apps\/api\/webview'\r?\n/gm, 'const getCurrentWebview = () => ({ setZoom: async () => {} });\n')
  const { outputText } = ts.transpileModule(source, { compilerOptions: { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2022 } })
  return import(`data:text/javascript;base64,${Buffer.from(outputText).toString('base64')}`)
}

const eq = await moduleAt('src/lib/equalizer.ts')
assert.equal(eq.EQ_BANDS.length, 15)
assert.ok(eq.BUILTIN_EQ_PRESETS.every((p) => p.gains.length === 15 && p.gains.every(Number.isFinite)))
assert.deepEqual(eq.normalizeGains(Array(10).fill(3)), Array(15).fill(3))
assert.equal(eq.normalizeGains([100, NaN, ...Array(13).fill(-100)])[0], 12)
assert.ok(eq.normalizeGains([100, NaN, ...Array(13).fill(-100)]).every(Number.isFinite))
assert.equal(eq.normalizeGains([1,2,3,4,5,6,7,8,9,10])[5], 4)
assert.ok(!eq.eqCurvePaths(Array(15).fill(0), 600, 100).line.includes('NaN'))

const lyrics = await moduleAt('src/lib/lyrics.ts')
assert.deepEqual(lyrics.parseLyrics('[00:02.00]later\n[00:01.00]first\n[offset:500]'), { synced: true, lines: [{ time: .5, text: 'first' }, { time: 1.5, text: 'later' }] })
assert.equal(lyrics.parseLyrics('[00:01.20]one line').synced, true)
assert.equal(lyrics.parseLyrics('plain text').synced, false)
assert.equal(lyrics.parseLyrics(''), null)
assert.equal(lyrics.activeLineIndex([{ time: 1 }, { time: 3 }], 2), 0)

const scale = await moduleAt('src/lib/uiScale.ts')
assert.equal(scale.clampUiScale(0), 25)
assert.equal(scale.clampUiScale(999), 400)
assert.equal(scale.clampUiScale(NaN), 100)
assert.equal(scale.clampUiScale(102), 100)

const icon = await moduleAt('src/lib/appIcon.ts')
assert.deepEqual(icon.normalizeIcon(null), icon.DEFAULT_ICON)
assert.deepEqual(icon.normalizeIcon({ background: '#ABCDEF', foreground: 'red', round: 'yes' }), { background: '#abcdef', foreground: icon.DEFAULT_ICON.foreground, round: false })
assert.ok(icon.sameIcon({ background: '#FFFFFF', foreground: '#000000', round: true }, { background: '#ffffff', foreground: '#000000', round: true }))
assert.ok(icon.ICON_PRESETS.every(([bg, fg]) => /^#[\da-f]{6}$/.test(bg) && /^#[\da-f]{6}$/.test(fg)))
assert.equal(icon.PRESET_ICONS.length, 16)
assert.deepEqual(icon.normalizeAppIcon(undefined), icon.STANDARD_ICON)
assert.deepEqual(icon.normalizeAppIcon({ preset: 'tiktune' }), { kind: 'preset', key: 'tiktune' })
assert.deepEqual(icon.normalizeAppIcon({ preset: 'gone' }), icon.STANDARD_ICON)
/* Своя иконка из 2.0.7 читается как раньше, стандартная расцветка — это стандартная иконка */
assert.deepEqual(icon.normalizeAppIcon({ background: '#FF0000', foreground: '#000000', round: true }), { kind: 'colors', background: '#ff0000', foreground: '#000000', round: true })
assert.deepEqual(icon.normalizeAppIcon({ ...icon.DEFAULT_ICON }), icon.STANDARD_ICON)
assert.deepEqual(icon.storedAppIcon({ kind: 'preset', key: 'oneplay' }), { preset: 'oneplay' })
assert.equal(icon.storedAppIcon(icon.STANDARD_ICON), null)
assert.ok(icon.sameAppIcon({ kind: 'preset', key: 'stream' }, icon.normalizeAppIcon(icon.storedAppIcon({ kind: 'preset', key: 'stream' }))))
assert.ok(!icon.sameAppIcon({ kind: 'preset', key: 'stream' }, { kind: 'preset', key: 'spotly' }))
assert.equal(icon.sizedSvg('<svg width="590" height="590" viewBox="0 0 590 590"><svg width="1"/></svg>', 32), '<svg viewBox="0 0 590 590" width="32" height="32"><svg width="1"/></svg>')
assert.ok(icon.colorIconSvg({ background: '#112233', foreground: '#445566', round: true }, 'M0 0Z', '0 0 494 436').includes('<circle cx="64" cy="64" r="64" fill="#112233"/>'))

const pkg = JSON.parse(readFileSync(new URL('../package.json', import.meta.url)))
const conf = JSON.parse(readFileSync(new URL('../src-tauri/tauri.conf.json', import.meta.url)))
assert.equal(pkg.version, '2.1.1')
assert.equal(conf.version, pkg.version)
/* Версия для интерфейса (заставка, «О программе», «Что нового») должна совпадать с package.json */
assert.equal(/APP_VERSION = '([^']+)'/.exec(readFileSync(new URL('../src/lib/version.ts', import.meta.url), 'utf8'))?.[1], pkg.version)
assert.equal(/^version = "([^"]+)"/m.exec(readFileSync(new URL('../src-tauri/Cargo.toml', import.meta.url), 'utf8'))?.[1], pkg.version)
const updaterSource = readFileSync(new URL('../src/lib/updater.ts', import.meta.url), 'utf8')
for (const enabled of [false, true]) {
  const fixture = { settings: { checkUpdatesOnStartup: enabled, autoUpdate: false }, timers: [], intervals: [], checks: 0 }
  globalThis.__updaterTest = fixture
  const source = `
    const fixture = globalThis.__updaterTest;
    const useSyncExternalStore = (_, read) => read();
    const invoke = async () => false;
    const check = async () => { fixture.checks++; return null; };
    const readSettingsRaw = async () => fixture.settings;
    const writeSettingsRaw = async (patch) => Object.assign(fixture.settings, patch);
    const APP_VERSION = '2.0.6';
    const setTimeout = (fn, ms) => fixture.timers.push({ fn, ms });
    const setInterval = (fn, ms) => fixture.intervals.push({ fn, ms });
    const fetch = async () => ({ ok: true, json: async () => ({ name: '2.0.6', tag_name: 'v2.0.6', html_url: 'https://example.test' }) });
  ` + updaterSource.replace(/^import .*\r?\n/gm, '')
  const compiled = ts.transpileModule(source, { compilerOptions: { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2022 } }).outputText
  const updater = await import(`data:text/javascript;base64,${Buffer.from(compiled + `\n// startup ${enabled}`).toString('base64')}`)
  await updater.startUpdater()
  await updater.startUpdater()
  assert.equal(fixture.timers.length, 1)
  assert.equal(fixture.timers[0].ms, 15000)
  fixture.timers[0].fn()
  await new Promise(setImmediate)
  assert.equal(fixture.checks, enabled ? 1 : 0)
  assert.equal(fixture.intervals[0].ms, 6 * 60 * 60 * 1000)
  await updater.setCheckOnStartup(!enabled)
  assert.equal(fixture.settings.checkUpdatesOnStartup, !enabled)
  assert.equal(updater.useUpdater().checkOnStartup, !enabled)
  await updater.checkForUpdates()
  assert.equal(fixture.checks, enabled ? 2 : 1)
}
delete globalThis.__updaterTest

const lm = await moduleAt('src/lib/libraryMatch.ts')
assert.equal(lm.sidecarLrc('/m/a/song.mp3'), '/m/a/song.lrc')
assert.ok(lm.isInside('/m/a/song.mp3', '/m'))
assert.ok(!lm.isInside('/music2/x.mp3', '/music'))
assert.ok(!lm.searchRoots(['/x.mp3'], '').includes('/'))
assert.equal(lm.pickCandidate(5000, [{ path: '/a', size: 1, mtime: 1 }]), null)
assert.equal(lm.pickCandidate(0, [{ path: '/a', size: 1, mtime: 1 }]).path, '/a')
assert.equal(lm.pickCandidate(5000, [{ path: '/a', size: 1, mtime: 5900 }]).path, '/a')
assert.equal(lm.pickCandidate(5000, [{ path: '/a', size: 1, mtime: 5500 }, { path: '/b', size: 1, mtime: 90000 }]).path, '/a')
assert.equal(lm.pickCandidate(5000, [{ path: '/a', size: 1, mtime: 1 }, { path: '/b', size: 1, mtime: 2 }]), null)
assert.equal(lm.pickLrc('/m/b/s.mp3', [{ path: '/m/b/s.lrc', size: 1, mtime: 1 }]), null)
assert.equal(lm.pickLrc('/m/b/s.mp3', [{ path: '/m/a/s.lrc', size: 1, mtime: 1 }]), '/m/a/s.lrc')
{
  const tracks = [{ id: 1, filePath: '/m/a/song.mp3', fileModifiedAt: 1000 }, { id: 2, filePath: '/m/gone.mp3', fileModifiedAt: 1 }, { id: 3, filePath: '/other/keep.mp3', fileModifiedAt: 1 }]
  const diff = lm.diffFolder('/m', tracks, [{ path: '/m/b/song.mp3', size: 1, mtime: 1000 }, { path: '/m/new.mp3', size: 1, mtime: 1 }])
  assert.equal(diff.moved.get(1).path, '/m/b/song.mp3')
  assert.deepEqual(diff.added, ['/m/new.mp3'])
  assert.deepEqual(diff.removed, [2])
}
assert.equal(lm.normTitle('Song (Remastered) [Official]'), 'song')
{
  const t = (id, title, duration) => ({ id, title, artist: 'A', duration, filePath: `/m/${id}.mp3` })
  const groups = lm.findDuplicates([t(1, 'Song', '3:00'), t(2, 'Song', '3:00'), t(3, 'song (live)', '3:02'), t(4, 'Song', '5:00'), t(5, 'Other', '3:00')], new Map([[1, 'h'], [2, 'h']]))
  assert.deepEqual(groups.find((g) => g.kind === 'exact').ids, [1, 2])
  const similar = groups.filter((g) => g.kind === 'similar')
  assert.ok(similar.every((g) => !g.ids.includes(4) && !g.ids.includes(5)))
}

const cl = await moduleAt('src/i18n/customLang.ts')
{
  const ref = { a: { b: 'Hi {name}', c: 'x' }, n: { one: '{n} item', other: '{n} items' }, list: ['B', 'KB'], changelog: { entries: [] } }
  const builtIn = { ru: ref, en: ref }
  const ok = cl.parseCustomTranslation(String.fromCharCode(0xfeff) + JSON.stringify({
    config: { title: 'Мой\nязык', iconemoji: 5, base: 'xx' },
    a: { b: 'Привет', c: 42, extra: 'y' },
    n: { one: '{n} штука', bogus: 1 },
    list: ['Б'],
    changelog: { entries: ['hack'] },
    zzz: 1,
  }), 'my.json', builtIn)
  assert.equal(ok.ok, true)
  assert.equal(ok.config.title, 'Мой язык')
  assert.equal(ok.config.iconemoji, '🏳️')
  assert.equal(ok.config.base, 'en')
  assert.equal(ok.dict.a.b, 'Привет')
  assert.equal(ok.dict.a.c, undefined)
  assert.deepEqual(ok.dict.n, { one: '{n} штука' })
  assert.equal(ok.dict.list, undefined)
  assert.equal(ok.dict.changelog, undefined)
  assert.ok(ok.report.internalIgnored)
  assert.deepEqual(ok.report.placeholders, ['a.b'])
  assert.deepEqual(ok.report.invalid.sort(), ['a.c', 'list'])
  assert.deepEqual(ok.report.unknown.sort(), ['a.extra', 'zzz'])
  assert.equal(cl.parseCustomTranslation('{ "a": ', 'x.json', builtIn).kind, 'syntax')
  assert.match(cl.parseCustomTranslation('{\n "a": }', 'x.json', builtIn).detail, /line 2/)
  assert.equal(cl.parseCustomTranslation('[1]', 'x.json', builtIn).kind, 'notObject')
  assert.equal(cl.parseCustomTranslation('  ', 'x.json', builtIn).kind, 'empty')
  assert.equal(cl.parseCustomTranslation('{"zzz":"1"}', 'x.json', builtIn).kind, 'empty')
  assert.ok(cl.isInternalKey('changelog.entries') && !cl.isInternalKey('changelogger'))
}
/* ===== Встроенные языки: автоопределение, формы числа, Морзе, полнота каждого перевода ===== */
const reg = await moduleAt('src/i18n/registry.ts')
{
  const d = reg.detectLanguage
  assert.equal(d(['de-DE', 'en-US']), 'de')
  assert.equal(d(['pt']), 'pt-BR')
  assert.equal(d(['pt-PT']), 'pt-PT')
  assert.equal(d(['zh-Hant-HK']), 'zh-TW')
  assert.equal(d(['zh']), 'zh-CN')
  assert.equal(d(['iw-IL']), 'he')
  assert.equal(d(['da-DK', 'sv-SE']), 'sv')
  assert.equal(d(['ky-KG']), 'ru')
  assert.equal(d(['da-DK']), 'en')
  assert.equal(d([]), 'en')
  assert.equal(d(['uk-UA', 'ru-RU']), 'uk')
  /* Шуточные языки автоопределение не выбирает */
  assert.equal(d(['la', 'morse', 'pirate-en']), 'en')
  assert.equal(reg.pluralForm('ru', 3), 'few')
  assert.equal(reg.pluralForm('ru', 5), 'many')
  assert.equal(reg.pluralForm('ar', 2), 'two')
  assert.equal(reg.pluralForm('ja', 1), 'other')
  assert.equal(reg.pluralForm('pirate-ru', 21), 'one')
  assert.equal(reg.pluralForm('la', 21), 'other')
  assert.equal(new Set(reg.LANGUAGES.map((l) => l.id)).size, reg.LANGUAGES.length)
  assert.equal(reg.LANGUAGES.filter((l) => l.kind === 'official').length, 38)
  assert.equal(reg.LANGUAGES.filter((l) => l.kind === 'fun').length, 6)
  assert.deepEqual(reg.LANGUAGES.filter((l) => l.rtl).map((l) => l.id), ['ar', 'fa', 'he'])
}
const morse = await moduleAt('src/i18n/morse.ts')
{
  assert.equal(morse.toMorse('SOS'), '··· −−− ···')
  assert.equal(morse.toMorse('Hi {name}!'), '···· ·· {name} −·−·−−')
  assert.equal(morse.toMorse('a b\nc'), '·− / −···\n−·−·')
  assert.deepEqual(morse.morseDict({ x: { one: 'e', other: 't' }, l: ['e'] }), { x: { one: '·', other: '−' }, l: ['·'] })
}
{
  const { readdirSync } = await import('node:fs')
  const { en } = await moduleAt('src/i18n/en.ts')
  const { ru } = await moduleAt('src/i18n/ru.ts')
  const dir = new URL('../src/i18n/locales/', import.meta.url)
  const files = readdirSync(dir).filter((f) => f.endsWith('.json')).map((f) => f.slice(0, -5)).sort()
  const needed = reg.LANGUAGES.filter((l) => !['ru', 'en', 'morse'].includes(l.id)).map((l) => l.id).sort()
  assert.deepEqual(files, needed, 'файл перевода для каждого встроенного языка и ничего лишнего')
  const isPlural = (v) => v && typeof v === 'object' && !Array.isArray(v) && Object.keys(v).length > 0 &&
    Object.keys(v).every((k) => ['zero', 'one', 'two', 'few', 'many', 'other'].includes(k))
  const ph = (s) => [...s.matchAll(/\{(\w+)\}/g)].map((m) => m[1]).sort().join()
  const untranslated = []
  for (const id of files) {
    const info = reg.getLang(id)
    const ref = info.base === 'ru' && info.kind === 'fun' ? ru : en
    const dict = JSON.parse(readFileSync(new URL(`${id}.json`, dir), 'utf8'))
    const cats = new Intl.PluralRules(reg.pluralLocale(id)).resolvedOptions().pluralCategories
    const problems = []
    const missing = []
    const walk = (r, v, path) => {
      for (const k of Object.keys(v ?? {})) if (!(k in r)) problems.push(`лишний ключ ${path}${k}`)
      for (const [k, x] of Object.entries(r)) {
        const p = path + k
        if (p === 'config' || p === 'changelog.entries') continue
        const y = v?.[k]
        if (typeof x === 'string') {
          if (y === undefined) missing.push(p) // нет перевода — покажется по-английски
          else if (typeof y !== 'string' || !y.trim()) problems.push(`пустая строка ${p}`)
          else if (ph(x) !== ph(y)) problems.push(`другие {переменные} в ${p}`)
        } else if (isPlural(x)) {
          if (y === undefined) missing.push(p)
          else if (!isPlural(y) && typeof y !== 'string') problems.push(`нет форм числа ${p}`)
          else if (isPlural(y)) for (const c of cats) if (!(c in y)) problems.push(`нет формы ${c} в ${p}`)
        } else if (Array.isArray(x)) {
          if (y === undefined) missing.push(p)
          else if (!Array.isArray(y) || y.length !== x.length) problems.push(`другой список ${p}`)
        } else if (y === undefined) missing.push(p + '.*')
        else walk(x, y, p + '.')
      }
    }
    walk(ref, dict, '')
    assert.deepEqual(problems.slice(0, 10), [], `перевод ${id}`)
    /* Непереведённые строки — не ошибка: интерфейс берёт их из английского. Только сообщаем */
    if (missing.length) untranslated.push(`${id}: ${missing.length}`)
    /* Встроенный перевод проходит и проверку своих переводов без единого замечания */
    const report = { accepted: 0, unknown: [], invalid: [], placeholders: [], internalIgnored: false }
    cl.sanitizeAgainst(ref, dict, report)
    assert.deepEqual([report.unknown, report.invalid, report.placeholders], [[], [], []], `перевод ${id}: sanitize`)
  }
  if (untranslated.length) console.log(`Не переведено (будет по-английски): ${untranslated.join(', ')}`)
}
/* Черновик редактора меток: частичная разметка, отмена/повтор, сохранение без потерь */
const draft = await moduleAt('src/lib/lyricsDraft.ts')
{
  const lines = draft.parseDraft('one\ntwo\nthree').lines
  const { lines: stamped, next } = draft.stampAt(lines, 0, 12_340)
  assert.equal(next, 1)
  assert.equal(stamped[0].time, 12_340)
  assert.equal(draft.draftText({ head: [], lines: stamped }), '[00:12.34]one\ntwo\nthree')
  /* На последней строке курсор остаётся на месте */
  assert.equal(draft.stampAt(draft.parseDraft('a\nb').lines, 1, 1_000).next, 1)
  /* Сырой текст переживает разбор и сборку без потерь */
  const raw = '[00:01.00]first\n\n[01:02.50]second\nunstamped'
  const parsed = draft.parseDraft(raw)
  assert.deepEqual(parsed.lines.map((l) => [l.time, l.text]), [[1_000, 'first'], [null, ''], [62_500, 'second'], [null, 'unstamped']])
  assert.equal(draft.draftText(parsed), raw)

  /* Частичная разметка: 8 из 24, неразмеченные строки — просто слова на своих местах */
  const words = Array.from({ length: 24 }, (_, i) => `line ${i + 1}`)
  let part = draft.parseDraft(words.join('\n')).lines
  for (let i = 0; i < 8; i++) part = draft.stampAt(part, i * 3, 5_000 + i * 4_000).lines
  assert.equal(draft.marked(part), 8)
  assert.equal(draft.worded(part), 24)
  const partial = draft.saveText(draft.draftText({ head: [], lines: part }), words.join('\n'))
  const saved = partial.split('\n')
  assert.equal(saved.length, 24)
  assert.equal(saved.filter((l) => l.startsWith('[')).length, 8, 'ровно 8 строк с меткой — без автозаполнения')
  assert.equal(saved[0], '[00:05.00]line 1')
  assert.equal(saved[1], 'line 2')
  assert.equal(saved[3], '[00:09.00]line 4')
  /* Повторное открытие: строки без метки остаются неразмеченными и в том же порядке */
  const reopened = draft.parseDraft(partial).lines
  assert.deepEqual(reopened.map((l) => l.text), words)
  assert.deepEqual(reopened.map((l) => l.time !== null), words.map((_, i) => i % 3 === 0 && i < 24))
  assert.equal(draft.unstamped(reopened), 16)
  /* Плеер: частичный файл синхронный, неразмеченные строки идут за своей предшественницей и не подсвечиваются */
  const shown = lyrics.parseLyrics(partial)
  assert.equal(shown.synced, true)
  assert.deepEqual(shown.lines.map((l) => l.text), words)
  assert.deepEqual(shown.lines.slice(0, 3).map((l) => [l.time, !!l.unsynced]), [[5, false], [5, true], [5, true]])
  assert.equal(lyrics.activeLineIndex(shown.lines, 7), 0, 'строка без метки не становится текущей')
  assert.equal(lyrics.activeLineIndex(shown.lines, 9.5), 3)
  /* Строка без метки до первой метки стоит в начале */
  assert.deepEqual(lyrics.parseLyrics('intro\n[00:04.00]a').lines, [{ time: 0, text: 'intro', unsynced: true }, { time: 4, text: 'a' }])
  assert.equal(lyrics.activeLineIndex(lyrics.parseLyrics('intro\n[00:04.00]a').lines, 2), -1)

  /* Без единой метки сохраняется обычный текст */
  assert.equal(draft.draftText(draft.parseDraft('\na\n\nb\n\n')), 'a\n\nb')
  /* Служебные теги, сдвиг и припев с несколькими метками сохраняются */
  const headRaw = '[ar:Someone]\n[ti:Song]\n[offset:250]\n[00:10.00][01:20.00]chorus\n\nverse\n[00:30.5]tail'
  const head = draft.parseDraft(headRaw)
  assert.deepEqual(head.lines.map((l) => l.text), ['chorus', '', 'verse', 'tail'])
  assert.equal(draft.draftOffset(head), 250)
  assert.equal(draft.draftText(head), headRaw, 'исходные метки ([00:30.5]) не переписываются')
  const reHead = draft.draftText({ head: head.head, lines: draft.stampAt(head.lines, 2, 15_000).lines })
  assert.equal(reHead, '[ar:Someone]\n[ti:Song]\n[offset:250]\n[00:10.00][01:20.00]chorus\n\n[00:15.00]verse\n[00:30.5]tail')
  assert.equal(draft.worded(head.lines), 3, 'припев с двумя метками — одна строка')
  assert.equal(draft.marked(head.lines), 2)
  /* Файл без правок сохраняется байт в байт, CRLF остаётся CRLF */
  const crlf = '\uFEFF[ti:X]\r\n[00:01.00]a\r\n\r\nb  \r\n'
  assert.equal(draft.saveText(crlf, crlf), crlf)
  const crlfEdit = draft.draftText({ head: draft.parseDraft(crlf).head, lines: draft.stampAt(draft.parseDraft(crlf).lines, 2, 3_000).lines })
  assert.equal(draft.saveText(crlfEdit, crlf), '[ti:X]\r\n[00:01.00]a\r\n\r\n[00:03.00]b')

  /* Отмена и повтор: метка, перемаркировка, снятие, отмена ×3, повтор ×2 */
  let h = draft.emptyHistory()
  let cur = { text: 'a\nb\nc', cursor: 0 }
  const step = (fn) => {
    const ls = draft.parseDraft(cur.text).lines
    const r = fn(ls)
    h = draft.pushHistory(h, cur)
    cur = { text: draft.draftText({ head: [], lines: r.lines }), cursor: r.next }
  }
  step((ls) => draft.stampAt(ls, 0, 1_000))
  const s1 = cur
  step((ls) => draft.stampAt(ls, 0, 2_000))
  const s2 = cur
  step((ls) => ({ lines: draft.clearAt(ls, 0), next: 0 }))
  assert.equal(cur.text, 'a\nb\nc')
  const back = () => { const r = draft.undoHistory(h, cur); h = r.history; cur = r.to }
  const fwd = () => { const r = draft.redoHistory(h, cur); h = r.history; cur = r.to }
  back(); assert.deepEqual(cur, s2)
  back(); assert.deepEqual(cur, s1)
  back(); assert.deepEqual(cur, { text: 'a\nb\nc', cursor: 0 })
  assert.equal(draft.undoHistory(h, cur), null)
  fwd(); assert.deepEqual(cur, s1)
  fwd(); assert.deepEqual(cur, s2)
  assert.equal(s2.text, '[00:02.00]a\nb\nc')
  assert.equal(h.future.length, 1)
  /* Новая правка после отмены стирает повтор */
  step((ls) => draft.stampAt(ls, 1, 3_000))
  assert.equal(h.future.length, 0)
  assert.equal(draft.redoHistory(h, cur), null)

  /* Формат метки, снятие, звучащая строка */
  assert.equal(draft.stamp(62_345), '[01:02.35]')
  assert.equal(draft.stamp(-5), '[00:00.00]')
  assert.equal(draft.stampAt(lines, 0, 1_234).lines[0].time, 1_230)
  assert.equal(draft.clearAt(stamped, 0)[0].time, null)
  const timed = draft.parseDraft('[00:10.00]b\n[00:05.00]a\n\n[00:20.00]c').lines
  assert.equal(draft.playingIndex(timed, 4_000), -1)
  assert.equal(draft.playingIndex(timed, 7_000), 1)
  assert.equal(draft.playingIndex(timed, 12_000), 0)
}

/* Журнал: кольцевой буфер, вычистка имени пользователя и токенов, отчёт */
{
  const lf = await moduleAt('src/lib/logFormat.ts')
  const ring = new lf.RingBuffer(3)
  for (let i = 1; i <= 5; i++) ring.push(i)
  assert.deepEqual(ring.toArray(), [3, 4, 5])
  assert.equal(ring.size, 3)
  const big = new lf.RingBuffer(lf.LOG_CAPACITY)
  for (let i = 0; i < lf.LOG_CAPACITY + 500; i++) big.push(i)
  assert.equal(big.size, 2000)
  assert.equal(big.toArray()[0], 500)
  assert.equal(big.toArray().at(-1), 2499)
  big.clear()
  assert.equal(big.toArray().length, 0)
  assert.equal(lf.scrubText('C:\\Users\\Ender\\AppData\\Local\\Playly'), 'C:\\Users\\%USERNAME%\\AppData\\Local\\Playly')
  assert.equal(lf.scrubText('file:///C:/Users/Иван Петров/Music/a.mp3'), 'file:///C:/Users/%USERNAME%/Music/a.mp3')
  assert.equal(lf.scrubText('/home/ender/.local/share'), '/home/%USERNAME%/.local/share')
  assert.equal(lf.scrubText('hello ender, Enderman', 'ender'), 'hello %USERNAME%, Enderman')
  assert.ok(!lf.scrubText('bot 123456789:AAHdqTcvCH1vGWJxfSeofSAs0K5PALDsaw1 x').includes('AAHdq'))
  assert.equal(lf.scrubText('Authorization: Bearer abcdefgh12345'), 'Authorization: Bearer ***')
  assert.equal(lf.scrubText('?token=abc123&x=1'), '?token=***&x=1')
  const err = new Error('boom')
  const fa = lf.formatArgs(['[playly] x', err])
  assert.equal(fa.m, '[playly] x Error: boom')
  assert.ok(fa.d.includes('boom'))
  const circ = { a: 1 }
  circ.self = circ
  assert.ok(lf.formatArgs([circ]).m.includes('[circular]'))
  assert.ok(lf.formatArgs(['x'.repeat(5000)]).m.length < 2100)
  const lines = [
    JSON.stringify({ t: 1, l: 'error', s: 'console', m: 'one', sid: 'a' }),
    'not json',
    '{"t":2,"l":"warn","s":"rust","m":"C:\\\\Users\\\\Bob\\\\x","sid":"rust"}',
    JSON.stringify({ t: 3, l: 'odd', m: 'three' }),
  ].join('\r\n')
  const parsed = lf.parseLogLines(lines)
  assert.equal(parsed.length, 3)
  assert.equal(parsed[2].l, 'info')
  const report = lf.buildReport({ version: '2.1.1', os: 'Windows 11', webview: '131.0', username: 'Bob' }, parsed, 2)
  assert.ok(report.includes('Version: 2.1.1') && report.includes('WebView: 131.0'))
  assert.ok(report.includes('%USERNAME%') && !report.includes('Bob'))
  assert.ok(!report.includes('three') && report.includes('one'))
  assert.ok(report.includes('shown 2'))
  const many = Array.from({ length: 300 }, (_, i) => ({ t: i, l: 'info', s: 'app', m: `m${i}`, sid: 's' }))
  assert.equal(lf.buildReport({ version: 'v', os: 'o' }, many, 50).split('\n').filter((l) => l.startsWith('[')).length, 50)
}

/* Градиент приветствия: разбор сохранённого значения и проверка читаемости */
{
  const gg = await moduleAt('src/lib/greetingGradient.ts')
  assert.equal(gg.normalizeGreeting(undefined), null)
  assert.equal(gg.normalizeGreeting({ stops: ['#fff'] }), null)
  const g = gg.normalizeGreeting({ stops: ['#FFF', 'bad', '#a0a0ff', '#000', '#111', '#222'], angle: -30, shimmer: 'yes' })
  assert.equal(g.stops.length, 4)
  assert.equal(g.angle, 330)
  assert.equal(g.shimmer, false)
  assert.ok(gg.GREETING_PRESETS.every((p) => gg.normalizeGreeting(p) && gg.weakThemes(p).length === 0))
  assert.deepEqual(gg.weakThemes({ stops: ['#0a0a0c', '#101014'], angle: 0, shimmer: false }), ['dark'])
  assert.ok(Math.abs(gg.contrastRatio('#000000', '#ffffff') - 21) < 0.01)
}

/* Эффекты трека: модель настроек, пресеты, имена файлов, запись WAV */
{
  const fxm = await moduleAt('src/lib/effects/model.ts')
  const wav = await moduleAt('src/lib/effects/wav.ts')
  const def = fxm.defaultEffects()
  assert.equal(fxm.isActive(def), false)
  assert.equal(fxm.isAudible(def), false)
  assert.equal(fxm.effectRate(def), 1)
  const wild = fxm.clampEffects({ speed: { on: true, rate: 99 }, echo: { on: 'yes', feedback: 5, time: NaN }, gain: { on: true, db: '-50' } })
  assert.equal(wild.speed.rate, 2)
  assert.equal(wild.echo.on, false)
  assert.equal(wild.echo.feedback, 0.8)
  assert.equal(wild.echo.time, 0.32)
  assert.equal(wild.gain.db, -12)
  assert.deepEqual(fxm.clampEffects(null), def)
  /* Включённый, но нейтральный эффект ничего не меняет */
  assert.equal(fxm.isActive(fxm.withPatch({ speed: { on: true, rate: 1 }, gain: { on: true, db: 0 } })), false)
  /* Затухание — только в файле: не слышно в плеере, но считается для сохранения */
  const fadeOnly = fxm.withPatch({ fade: { on: true } })
  assert.equal(fxm.isAudible(fadeOnly), false)
  assert.equal(fxm.isActive(fadeOnly), true)
  assert.equal(fxm.BUILTIN_PRESETS.length, 7)
  for (const p of fxm.BUILTIN_PRESETS) {
    const s = fxm.builtinSettings(p.id)
    assert.ok(fxm.isAudible(s), p.id)
    assert.deepEqual(fxm.matchPreset(s, []), { builtin: p.id })
  }
  const sr = fxm.builtinSettings('slowedReverb')
  assert.ok(sr.speed.rate < 1 && sr.reverb.on)
  assert.ok(fxm.builtinSettings('nightcore').speed.rate > 1)
  assert.equal(fxm.builtinSettings('nope'), null)
  assert.ok(fxm.sameEffects(null, def))
  assert.ok(!fxm.sameEffects(null, sr))
  assert.deepEqual(fxm.activeIds(sr), ['speed', 'reverb'])
  /* Свой пресет с теми же настройками важнее встроенного */
  assert.deepEqual(fxm.matchPreset(sr, [{ id: 'u1', name: 'Мой', settings: sr }]), { user: 'u1' })
  const parsed = fxm.parseUserPresets([{ id: 'a', name: '  Ночной   драйв ', settings: { reverb: { on: true, mix: 3 } } }, { id: 'a', name: 'дубль' }, { id: 'b', name: '   ' }, null, 'x'])
  assert.equal(parsed.length, 1)
  assert.equal(parsed[0].name, 'Ночной драйв')
  assert.equal(parsed[0].settings.reverb.mix, 1)
  assert.equal(fxm.cleanPresetName('x'.repeat(100)).length, fxm.MAX_PRESET_NAME)
  assert.equal(fxm.parseUserPresets(Array.from({ length: 150 }, (_, i) => ({ id: `p${i}`, name: `n${i}` }))).length, fxm.MAX_USER_PRESETS)
  assert.equal(fxm.safeFileName('a<b>:c"d/e\\f|g?h*i\u0001j. '), 'a b c d e f g h i j')
  assert.equal(fxm.safeFileName('CON'), 'CON_')
  assert.equal(fxm.safeFileName('...'), 'Playly')
  assert.equal(fxm.safeFileName('Song (Slowed + Reverb)'), 'Song (Slowed + Reverb)')
  /* Длина результата: 100 с при 0.8× — 125 с плюс хвост реверберации */
  const slow = fxm.withPatch({ speed: { on: true, rate: 0.8 }, reverb: { on: true, mix: 0.4, size: 0.5 } })
  assert.ok(Math.abs(fxm.renderedSeconds(100, slow) - (125 + fxm.reverbSeconds(0.5))) < 1e-9)
  assert.ok(fxm.tailSeconds(fxm.withPatch({ echo: { on: true, time: 0.5, feedback: 0.8, mix: 0.5 } })) <= 12)
  assert.ok(fxm.tailSeconds(fxm.withPatch({ reverb: { on: true, mix: 1, size: 1 }, fade: { on: true, outSec: 4 } })) <= 0.5)
  const fade = fxm.withPatch({ fade: { on: true, inSec: 2, outSec: 4 } })
  assert.equal(fxm.fadeGainAt(0, 10, fade), 0)
  assert.equal(fxm.fadeGainAt(1, 10, fade), 0.5)
  assert.equal(fxm.fadeGainAt(5, 10, fade), 1)
  assert.equal(fxm.fadeGainAt(8, 10, fade), 0.5)
  assert.equal(fxm.fadeGainAt(10, 10, fade), 0)
  assert.equal(fxm.fadeGainAt(0, 10, def), 1)

  const header = wav.wavHeader(44100, 2, 44100)
  assert.equal(header.length, wav.WAV_HEADER_BYTES)
  assert.deepEqual(wav.parseWavHeader(header), { channels: 2, sampleRate: 44100, bits: 16, dataBytes: 44100 * 4 })
  assert.equal(wav.parseWavHeader(new Uint8Array(10)), null)
  const left = Float32Array.from([0, 0.5, -0.5, 2, NaN])
  const right = Float32Array.from([1, -1, 0.25, -2, Infinity])
  const pcm = wav.encodePcm16([left, right], 0, 5, 1, () => 0.5)
  const v = new DataView(pcm.buffer)
  assert.equal(pcm.length, 5 * 2 * 2)
  assert.deepEqual([0, 1, 2, 3, 4, 5, 6, 7, 8, 9].map((i) => v.getInt16(i * 2, true)), [0, 32767, 16384, -32767, -16383, 8192, 32767, -32768, 0, 0])
  assert.equal(wav.peakOf([left, right]), 2)
  assert.equal(wav.headroomScale(0.5), 1)
  assert.ok(Math.abs(wav.headroomScale(2) * 2 - 0.966) < 1e-9)
  /* Дизеринг детерминирован и укладывается в ±1 младший разряд */
  const rngA = wav.makeRng(), rngB = wav.makeRng()
  for (let i = 0; i < 100; i++) { const a = rngA(); assert.equal(a, rngB()); assert.ok(a >= 0 && a < 1) }
  const quiet = wav.encodePcm16([new Float32Array(1000)], 0, 1000)
  const qv = new DataView(quiet.buffer)
  for (let i = 0; i < 1000; i++) assert.ok(Math.abs(qv.getInt16(i * 2, true)) <= 1)
}

{
  /* Обложки-заглушки: детерминированный цвет, контраст значка, генератор из своего цвета */
  const ca = await moduleAt('src/lib/coverArt.ts')
  assert.equal(ca.hashString('abc'), ca.hashString('abc'))
  assert.equal(ca.hashString(''), 0x811c9dc5)
  assert.notEqual(ca.hashString('a'), ca.hashString('b'))
  assert.equal(ca.coverSeed({ title: ' Song ', artist: 'ARTIST' }), 'artist\u0000song')
  assert.equal(ca.coverSeed({ title: 'Song', artist: 'Artist' }), ca.coverSeed({ title: 'song', artist: 'artist ' }))
  assert.equal(ca.coverSeed({ title: '', artist: null, filePath: 'C:/A.mp3' }), 'c:/a.mp3')
  assert.equal(ca.normalizeHex('#ABC'), '#aabbcc')
  assert.equal(ca.normalizeHex(' #12abEF '), '#12abef')
  assert.equal(ca.normalizeHex('red'), null)
  assert.equal(ca.normalizeHex(undefined), null)
  assert.equal(ca.hslToHex(...ca.hexToHsl('#5b4bdb')), '#5b4bdb')
  assert.ok(Math.abs(ca.contrastRatio('#ffffff', '#000000') - 21) < 1e-9)
  /* Каждая пара палитры читается со значком на обоих концах */
  for (const [a, b] of ca.COVER_PALETTE) {
    const fg = ca.glyphColor(a, b)
    assert.ok(ca.contrastRatio(fg, a) >= 3 && ca.contrastRatio(fg, b) >= 3, `${a}/${b}`)
  }
  /* Один трек — один вид; разные треки расходятся по всей палитре */
  const l1 = ca.lookFromSeed('artist\u0000song')
  assert.deepEqual(l1, ca.lookFromSeed('artist\u0000song'))
  const used = new Set()
  for (let i = 0; i < 400; i++) used.add(ca.lookFromSeed(`artist ${i}\u0000track ${i}`).a)
  assert.ok(used.size >= 28, `distinct starts: ${used.size}`)
  /* Похожие названия («Track 1», «Track 2»…) не должны слипаться в пару цветов */
  const buckets = new Array(ca.COVER_PALETTE.length).fill(0)
  for (let i = 0; i < 1600; i++) buckets[ca.mixHash(ca.hashString(`track ${i}`)) % buckets.length]++
  assert.ok(Math.min(...buckets) >= 50 && Math.max(...buckets) <= 150, buckets.join(','))
  /* Свой цвет: второй цвет градиента не хуже первого (или 3:1) */
  let seed = 7
  const rand = () => ((seed = (seed * 1103515245 + 12345) % 2147483648) / 2147483648)
  const samples = [...ca.COVER_SWATCHES, '#ff0000', '#ffff00', '#00ff00', '#000000', '#ffffff', '#808080']
  for (let i = 0; i < 200; i++) samples.push(ca.randomCoverColor(rand))
  for (const hex of samples) {
    const look = ca.lookFromColor(hex, 155)
    assert.equal(look.angle, 155)
    assert.ok(ca.normalizeHex(look.b), look.b)
    const need = Math.min(3, ca.contrastRatio(look.fg, look.a))
    assert.ok(ca.contrastRatio(look.fg, look.b) >= need - 1e-9, `${hex} → ${look.b}`)
  }
  /* Случайные цвета генератора сами держат 3:1 с белым или тёмным значком */
  for (let i = 0; i < 500; i++) {
    const c = ca.randomCoverColor(rand)
    assert.ok(Math.max(ca.contrastRatio(ca.LIGHT_FG, c), ca.contrastRatio(ca.DARK_FG, c)) >= 3, c)
  }
  assert.equal(ca.lookTint({ a: '#000000', b: '#ffffff', angle: 0, fg: '#fff' }), '128, 128, 128')
  /* Общие CSS-правила палитры дают ровно те цвета, что lookFromSeed (заглушка без своего style) */
  const rules = new Map()
  for (const m of ca.presetCss().matchAll(/\[data-(ph|pa)="(\d+)"\]\{([^}]*)\}/g)) rules.set(`${m[1]}${m[2]}`, m[3])
  assert.equal(rules.size, ca.COVER_PALETTE.length * 2 + ca.COVER_ANGLES.length)
  for (let i = 0; i < 300; i++) {
    const look = ca.lookFromSeed(`seed ${i}`)
    assert.equal(rules.get(`ph${look.preset.pair}`), `--ph-a:${look.a};--ph-b:${look.b};--ph-fg:${look.fg}`)
    assert.equal(rules.get(`pa${look.preset.angle}`), `--ph-angle:${look.angle}deg`)
  }
  assert.equal(ca.lookFromColor('#336699').preset, undefined)
  /* Значки генератора: 16 штук, id уникальны, все координаты внутри сетки 24×24 */
  const glyphIds = ca.COVER_GLYPHS.map((g) => g.id)
  assert.equal(glyphIds.length, 16)
  assert.equal(new Set(glyphIds).size, 16)
  assert.ok(glyphIds.includes(ca.DEFAULT_COVER_GLYPH) && glyphIds.includes('none'))
  for (const g of ca.COVER_GLYPHS) {
    assert.equal(g.parts.length === 0, g.id === 'none', g.id)
    for (const part of g.parts) {
      assert.match(part.d, /^M/, g.id)
      /* Абсолютные команды: каждое число — координата или радиус в пределах 0..24 */
      for (const n of part.d.match(/-?\d*\.?\d+/g) ?? []) assert.ok(Math.abs(Number(n)) <= 24, `${g.id}: ${n}`)
    }
  }
  assert.equal(ca.coverGlyph('heart').id, 'heart')
  assert.equal(ca.coverGlyph('nope'), null)
  /* Размер значка: 25–60 %, мусор — по умолчанию */
  assert.equal(ca.clampIconScale(0.1), 0.25)
  assert.equal(ca.clampIconScale(0.9), 0.6)
  assert.equal(ca.clampIconScale(0.456), 0.46)
  assert.equal(ca.clampIconScale('x'), ca.ICON_SCALE_DEFAULT)
  assert.equal(ca.clampIconScale(NaN), ca.ICON_SCALE_DEFAULT)
  /* Свой символ: до двух видимых знаков, эмодзи целиком, без пробелов и управляющих */
  assert.equal(ca.coverSymbol('  AB c '), 'AB')
  assert.equal(ca.coverSymbol('Я'), 'Я')
  assert.equal(ca.coverSymbol('\u0007\n '), '')
  assert.equal(ca.coverSymbol(null), '')
  assert.equal(ca.coverSymbol('👨‍👩‍👧x y'), '👨‍👩‍👧x')
  assert.equal(ca.coverSymbol('🇺🇦🎵🎶'), '🇺🇦🎵')
  /* Запомненные настройки генератора: битое — к умолчаниям, чужое отбрасывается */
  assert.deepEqual(ca.parseCoverGenPrefs(null), ca.DEFAULT_COVER_GEN_PREFS)
  assert.deepEqual(ca.parseCoverGenPrefs('{oops'), ca.DEFAULT_COVER_GEN_PREFS)
  assert.deepEqual(ca.parseCoverGenPrefs('[1]'), ca.DEFAULT_COVER_GEN_PREFS)
  const prefs = ca.parseCoverGenPrefs(JSON.stringify({ icon: { kind: 'glyph', id: 'moon' }, scale: 0.55, color: '#ABC', angle: 45 }))
  assert.deepEqual(prefs, { icon: { kind: 'glyph', id: 'moon' }, scale: 0.55, color: '#aabbcc', angle: 45 })
  const bad = ca.parseCoverGenPrefs(JSON.stringify({ icon: { kind: 'glyph', id: 'skull' }, scale: 7, color: 'red', angle: 13 }))
  assert.deepEqual(bad, { ...ca.DEFAULT_COVER_GEN_PREFS, scale: 0.6 })
  assert.deepEqual(ca.parseCoverGenPrefs(JSON.stringify({ icon: { kind: 'text', text: '  ★☆✦ ' } })).icon, { kind: 'text', text: '★☆' })
  assert.deepEqual(ca.parseCoverGenPrefs(JSON.stringify({ icon: { kind: 'text', text: '   ' } })).icon, ca.DEFAULT_COVER_GEN_PREFS.icon)
}

{
  /* Резервная копия настроек: формат, строгая проверка, частичный импорт, картинки не входят */
  const bf = await moduleAt('src/lib/backupFormat.ts')
  const now = new Date(2026, 11, 24, 12, 0, 0)
  const current = {
    settings: {
      theme: 'light', uiScale: 125, volume: 40, crossfade: 5, eq: 'rock', discordRpc: true, streamerMode: false,
      appBackdrop: { mode: 'image', file: 'bg-1.png', url: 'blob:x', blur: 8 },
      particles: { enabled: true, rules: [{ track: 'a' }], custom: [{ id: 'p', source: { type: 'image', file: 'p1.png' } }] },
      libraryPath: 'D:/music', recentTracks: ['x'],
    },
    profile: { avatarShape: 'square', card: { mode: 'image', file: 'card.png' }, name: 'Aurum', avatar: 'a.png' },
    effects: { presets: [{ id: 'u1', name: 'Мой', effects: [] }] },
    os: { autostart: true },
  }
  const built = bf.buildBackup(current, { appVersion: '2.1.1', platform: 'windows', now })
  assert.equal(built.format, 'playly-settings-backup')
  assert.deepEqual(built.sections.plugins, {})
  assert.equal(bf.backupFileName(now), 'playly-backup-2026-12-24.json')
  /* Пользовательские данные в копию не попадают, blob-url тоже */
  assert.equal('libraryPath' in built.sections.app.settings, false)
  assert.equal('name' in built.sections.app.profile, false)
  assert.equal(built.sections.app.settings.appBackdrop.url, undefined)
  assert.equal(built.sections.app.settings.particles.rules, undefined)
  assert.equal(built.sections.app.settings.language, null)
  const round = bf.parseBackup(JSON.stringify(built))
  assert.equal(round.ok, true)
  assert.equal(round.backup.data.settings.theme, 'light')
  assert.equal(round.backup.data.settings.volume, 40)
  assert.equal(round.backup.data.os.autostart, true)
  assert.deepEqual(round.backup.data.effects.presets, current.effects.presets)
  assert.equal(round.backup.meta.platform, 'windows')
  assert.deepEqual(round.backup.ignored, [])
  assert.deepEqual(round.backup.invalid, [])
  assert.deepEqual(round.backup.groups, bf.BACKUP_GROUPS)

  const wrap = (app, extra = {}) => JSON.stringify({ format: 'playly-settings-backup', formatVersion: 1, appVersion: '2.1.1', sections: { app }, ...extra })
  const err = (text) => { const r = bf.parseBackup(text); return r.ok ? 'ok' : r.error }
  assert.equal(err(JSON.stringify({ ...built, format: 'other' })), 'notBackup')
  assert.equal(err(JSON.stringify({ ...built, formatVersion: 2 })), 'newerFormat')
  assert.equal(err(JSON.stringify({ ...built, formatVersion: '1' })), 'notBackup')
  assert.equal(err('{oops'), 'notJson')
  assert.equal(err(null), 'notJson')
  assert.equal(err('[1,2]'), 'notBackup')
  assert.equal(err(wrap({ settings: { volume: 1 } }) + ' '.repeat(bf.MAX_BACKUP_BYTES)), 'tooBig')
  assert.equal(err(wrap({ settings: { evil: 1 } })), 'empty')

  /* __proto__ / constructor: не загрязняют прототип и не попадают в данные */
  const proto = bf.parseBackup(
    '{"format":"playly-settings-backup","formatVersion":1,"__proto__":{"polluted":1},"sections":{"app":{"settings":' +
      '{"volume":10,"__proto__":{"polluted":2},"appIcon":{"constructor":{"prototype":{"polluted":3}},"kind":"default"}}}}}',
  )
  assert.equal(proto.ok, true)
  assert.equal({}.polluted, undefined)
  assert.equal(Object.prototype.polluted, undefined)
  assert.ok(proto.backup.ignored.includes('__proto__'))
  assert.ok(proto.backup.ignored.includes('settings.__proto__'))
  assert.ok(proto.backup.ignored.includes('settings.appIcon.constructor'))
  assert.equal(Object.hasOwn(proto.backup.data.settings.appIcon, 'constructor'), false)

  /* Неверные типы — в invalid, лишние ключи — в ignored, числа зажимаются, строки чистятся */
  const mixedObj = {
    format: 'playly-settings-backup', formatVersion: 1, exec: 'calc.exe',
    sections: {
      run: 1, plugins: { x: {} },
      app: {
        settings: { volume: 500, uiScale: 'big', theme: 'neon', isMuted: 'yes', crossfade: -3, language: 'ru', evil: 'x' },
        profile: { avatarShape: 'circle', greeting: { text: '<script>alert(1)</script>' + 'я'.repeat(400) } },
        scripts: {},
      },
    },
  }
  const mixed = bf.parseBackup(JSON.stringify(mixedObj))
  assert.equal(mixed.ok, true)
  const m = mixed.backup
  assert.equal(m.data.settings.volume, 100)
  assert.equal(m.data.settings.crossfade, 0)
  assert.deepEqual(m.invalid.sort(), ['settings.isMuted', 'settings.theme', 'settings.uiScale'])
  for (const k of ['exec', 'sections.run', 'plugins.x', 'scripts', 'settings.evil']) assert.ok(m.ignored.includes(k), k)
  const greet = m.data.profile.greeting.text
  assert.equal(greet.includes('<'), false)
  assert.ok(greet.length <= 200)

  /* Слишком глубокая вложенность обрезается */
  let deep = { kind: 'default' }
  for (let i = 0; i < 12; i++) deep = { inner: deep }
  const deepRes = bf.parseBackup(wrap({ settings: { volume: 5, appIcon: deep } }))
  assert.equal(deepRes.ok, true)
  assert.ok(deepRes.backup.ignored.some((x) => x.endsWith('(depth)')))

  /* Имена картинок: только простые, пути и url снимаются */
  const refs = bf.parseBackup(wrap({ settings: { appBackdrop: { mode: 'image', file: '../../evil.exe', path: 'C:/x', url: 'http://x' } } }))
  assert.deepEqual(refs.backup.data.settings.appBackdrop, { mode: 'image', file: null })
  assert.equal(bf.SAFE_FILE_RE.test('bg 1.png'), false)
  assert.equal(bf.SAFE_FILE_RE.test('bg-1.png'), true)

  /* Частичный импорт: только выбранные группы; картинок нет — ссылки снимаются, правила частиц свои */
  const data = round.backup.data
  assert.deepEqual(bf.fileRefs(data).map(bf.refKey).sort(), ['background/bg-1.png', 'particles/p1.png', 'profile/card.png'])
  const onlyPlay = bf.planApply(data, ['playback'], { particlesRules: [], present: new Set() })
  assert.deepEqual(Object.keys(onlyPlay.settings).sort(), ['crossfade', 'volume'])
  assert.ok(onlyPlay.removeSettings.includes('isMuted'))
  assert.deepEqual(onlyPlay.profile, {})
  assert.equal(onlyPlay.effectsPresets, null)
  assert.equal(onlyPlay.autostart, null)
  const look = bf.planApply(data, ['appearance', 'profile', 'system'], { particlesRules: [{ track: 'mine' }], present: new Set(['profile/card.png']) })
  assert.deepEqual(look.settings.appBackdrop, { mode: 'none', file: null, blur: 8 })
  assert.deepEqual(look.settings.particles.rules, [{ track: 'mine' }])
  assert.deepEqual(look.settings.particles.custom[0].source, { type: 'shape', shape: 'dot', color: '#ffffff' })
  assert.deepEqual(look.profile.card, { mode: 'image', file: 'card.png' })
  assert.equal(look.autostart, true)
  assert.equal('volume' in look.settings, false)
}

console.log('Regression checks passed: equalizer, lyrics, lyrics draft, scaling, app icon, versions, startup update preference, library matching, custom translations, built-in languages, log format, greeting gradient, track effects, cover placeholders.')
