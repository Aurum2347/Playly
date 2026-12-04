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
assert.equal(pkg.version, '2.1.0')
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
  for (const id of files) {
    const info = reg.getLang(id)
    const ref = info.base === 'ru' && info.kind === 'fun' ? ru : en
    const dict = JSON.parse(readFileSync(new URL(`${id}.json`, dir), 'utf8'))
    const cats = new Intl.PluralRules(reg.pluralLocale(id)).resolvedOptions().pluralCategories
    const problems = []
    const walk = (r, v, path) => {
      for (const k of Object.keys(v ?? {})) if (!(k in r)) problems.push(`лишний ключ ${path}${k}`)
      for (const [k, x] of Object.entries(r)) {
        const p = path + k
        if (p === 'config' || p === 'changelog.entries') continue
        const y = v?.[k]
        if (typeof x === 'string') {
          if (typeof y !== 'string' || !y.trim()) problems.push(`нет строки ${p}`)
          else if (ph(x) !== ph(y)) problems.push(`другие {переменные} в ${p}`)
        } else if (isPlural(x)) {
          if (!isPlural(y) && typeof y !== 'string') problems.push(`нет форм числа ${p}`)
          else if (isPlural(y)) for (const c of cats) if (!(c in y)) problems.push(`нет формы ${c} в ${p}`)
        } else if (Array.isArray(x)) {
          if (!Array.isArray(y) || y.length !== x.length) problems.push(`другой список ${p}`)
        } else walk(x, y, p + '.')
      }
    }
    walk(ref, dict, '')
    assert.deepEqual(problems.slice(0, 10), [], `перевод ${id}`)
    /* Встроенный перевод проходит и проверку своих переводов без единого замечания */
    const report = { accepted: 0, unknown: [], invalid: [], placeholders: [], internalIgnored: false }
    cl.sanitizeAgainst(ref, dict, report)
    assert.deepEqual([report.unknown, report.invalid, report.placeholders], [[], [], []], `перевод ${id}: sanitize`)
  }
}
console.log('Regression checks passed: equalizer, lyrics, scaling, app icon, versions, startup update preference, library matching, custom translations, built-in languages.')
