#!/usr/bin/env node
/*
 * Smoke/E2E-тест пакетов Playly для Linux в чистых контейнерах Docker — с любой ОС, где есть Docker:
 *   node scripts/test-linux.mjs --distro ubuntu-22.04 --pkg deb          .deb в Ubuntu 22.04
 *   node scripts/test-linux.mjs --distro ubuntu-22.04 --pkg appimage --runs 2
 *   node scripts/test-linux.mjs --list                                   дистрибутивы из таблицы
 *
 * Пакеты берутся из release-linux/ (npm run build:linux), монтируются только для чтения.
 * Образ инструментов (playly-test-<дистрибутив>: Xvfb, D-Bus, PulseAudio, playerctl… и тестовые звуки
 * /testdata) кешируется; каждый прогон — новый контейнер docker run --rm. Проверки — scripts/linux/test/runner.py,
 * таблица дистрибутивов — scripts/linux/test/distros.json.
 * Результаты: <out>/<distro>-<pkg>-<n>.json и логи в <out>/<distro>-<pkg>-<n>/ (по умолчанию E:/tmp/claude/linux/results,
 * меняется --out или PLAYLY_TEST_OUT). tauri-driver собирается один раз в образе playly-linux-build и лежит
 * в --bin (E:/tmp/claude/linux/bin). Код выхода не 0, если хоть одна проверка не прошла.
 */
import { spawnSync } from 'node:child_process'
import { existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { join, resolve } from 'node:path'

const root = resolve(import.meta.dirname, '..')
const harness = join(root, 'scripts', 'linux', 'test')
const table = JSON.parse(readFileSync(join(harness, 'distros.json'), 'utf8'))
delete table._comment

/* ===== Аргументы ===== */
const argv = process.argv.slice(2)
const opt = (name, def) => {
  const i = argv.indexOf(`--${name}`)
  return i >= 0 && argv[i + 1] && !argv[i + 1].startsWith('--') ? argv[i + 1] : def
}
const flag = (name) => argv.includes(`--${name}`)
if (flag('list')) {
  for (const [id, d] of Object.entries(table)) console.log(`${id.padEnd(22)} ${d.image.padEnd(22)} ${d.pkgs.join(', ').padEnd(16)} ${d.tested ? 'tested' : 'untested'}`)
  process.exit(0)
}
const distro = opt('distro', 'ubuntu-22.04')
const pkg = opt('pkg', 'deb')
const runs = Number(opt('runs', '1'))
const outDir = resolve(opt('out', process.env.PLAYLY_TEST_OUT || 'E:/tmp/claude/linux/results'))
const binDir = resolve(opt('bin', process.env.PLAYLY_TEST_BIN || 'E:/tmp/claude/linux/bin'))
const pkgDir = resolve(opt('pkg-dir', join(root, 'release-linux')))
const alive = opt('alive', '15')

const fail = (msg) => {
  console.error(`\n✖ ${msg}\n`)
  process.exit(2)
}
const d = table[distro]
if (!d) fail(`Нет дистрибутива ${distro}. Есть: ${Object.keys(table).join(', ')}`)
if (!['deb', 'rpm', 'appimage'].includes(pkg)) fail('--pkg: deb, rpm или appimage')
if (!d.pkgs.includes(pkg)) fail(`${distro}: пакет ${pkg} не проверяется (есть: ${d.pkgs.join(', ')})`)
if (!(runs >= 1)) fail('--runs: число от 1')
if (spawnSync('docker', ['info'], { stdio: 'ignore' }).status !== 0) fail('Docker не запущен')

const ext = { deb: '.deb', rpm: '.rpm', appimage: '.AppImage' }[pkg]
const pkgFile = existsSync(pkgDir) && readdirSync(pkgDir).find((f) => f.endsWith(ext))
if (!pkgFile) fail(`В ${pkgDir} нет *${ext} — сначала npm run build:linux`)
mkdirSync(outDir, { recursive: true })

/* ===== tauri-driver: один раз собирается в образе сборки (Ubuntu 22.04, glibc 2.35 — идёт и на новых дистрибутивах) ===== */
const tauriDriver = join(binDir, 'tauri-driver')
if (!existsSync(tauriDriver)) {
  console.log('\n▶ Сборка tauri-driver (один раз)…\n')
  mkdirSync(binDir, { recursive: true })
  const r = spawnSync('docker', ['run', '--rm', '-v', `${binDir}:/out`, '-v', 'playly-tdriver-cargo:/root/.cargo/registry',
    'playly-linux-build', 'bash', '-c', 'cargo install tauri-driver --locked --root /tmp/td && cp /tmp/td/bin/tauri-driver /out/'],
  { stdio: 'inherit' })
  if (r.status !== 0 || !existsSync(tauriDriver)) fail('Не удалось собрать tauri-driver (нужен образ playly-linux-build: npm run build:linux)')
}

/* ===== WebKitWebDriver для AppImage: той же версии, что WebKitGTK внутри AppImage (образ сборки) =====
 * Драйвер дистрибутива другой версии не понимает протокол автоматизации вшитого WebKit. */
if (pkg === 'appimage') {
  const wkd = join(binDir, 'WebKitWebDriver-appimage')
  const verFile = `${wkd}.version`
  const q = spawnSync('docker', ['run', '--rm', 'playly-linux-build', 'dpkg-query', '-W', '-f=${Version}', 'libwebkit2gtk-4.1-0'], { encoding: 'utf8' })
  const want = (q.stdout || '').trim()
  if (!want) fail('Не удалось узнать версию WebKitGTK в образе playly-linux-build (нужен npm run build:linux)')
  const have = existsSync(verFile) ? readFileSync(verFile, 'utf8').trim() : ''
  if (!existsSync(wkd) || have !== want) {
    console.log(`\n▶ WebKitWebDriver ${want} для AppImage (один раз)…\n`)
    mkdirSync(binDir, { recursive: true })
    const r = spawnSync('docker', ['run', '--rm', '-v', `${binDir}:/out`, 'playly-linux-build', 'bash', '-c',
      `apt-get update -qq && (apt-get install -y -qq --no-install-recommends webkit2gtk-driver=${want} || apt-get install -y -qq --no-install-recommends webkit2gtk-driver)` +
      ` && cp /usr/bin/WebKitWebDriver /out/WebKitWebDriver-appimage && dpkg-query -W -f='\${Version}' webkit2gtk-driver`],
    { stdio: ['ignore', 'pipe', 'inherit'], encoding: 'utf8' })
    if (r.status !== 0 || !existsSync(wkd)) fail('Не удалось достать WebKitWebDriver из образа playly-linux-build')
    const got = r.stdout.trim().split('\n').pop()
    if (got !== want) console.log(`  ⚠ драйвер ${got}, WebKitGTK в AppImage ${want}`)
    writeFileSync(verFile, want)
  }
}

/* ===== Образ инструментов: чистый дистрибутив + только средства теста; звуки — из отдельной стадии с ffmpeg ===== */
const installTools = {
  apt: (p) => `ENV DEBIAN_FRONTEND=noninteractive\nRUN apt-get update && apt-get install -y --no-install-recommends ${p}`,
  dnf: (p) => `RUN dnf install -y ${p} && dnf clean all`,
  zypper: (p) => `RUN zypper --non-interactive refresh && zypper --non-interactive install --no-recommends ${p} && zypper clean -a`,
  pacman: (p) => `RUN pacman -Syu --noconfirm --needed ${p} && pacman -Scc --noconfirm`,
}[d.family]
const dockerfile = `# Сгенерирован scripts/test-linux.mjs для ${distro}
FROM ubuntu:22.04 AS testdata
RUN apt-get update && apt-get install -y --no-install-recommends ffmpeg && rm -rf /var/lib/apt/lists/*
COPY gen-testdata.sh /gen-testdata.sh
RUN sed -i 's/\r$//' /gen-testdata.sh && sh /gen-testdata.sh /testdata

FROM ${d.image}
${installTools(d.tools.join(' '))}
RUN useradd -m -s /bin/sh tester && mkdir -p /etc/sudoers.d && echo 'tester ALL=(ALL) NOPASSWD: ALL' > /etc/sudoers.d/tester && chmod 440 /etc/sudoers.d/tester
COPY --from=testdata /testdata /testdata
`
const image = `playly-test-${distro}`
console.log(`\n▶ Образ инструментов ${image}…\n`)
const b = spawnSync('docker', ['build', '-t', image, '-f', '-', harness], { input: dockerfile, stdio: ['pipe', 'inherit', 'inherit'] })
if (b.status !== 0) fail(`Не удалось собрать ${image}`)

/* ===== Прогоны: каждый — новый контейнер ===== */
const prep = 'mkdir -p /tmp/harness && for f in /harness/*; do sed "s/\r$//" "$f" > "/tmp/harness/$(basename "$f")"; done && exec sh /tmp/harness/entry.sh'
const results = []
for (let n = 1; n <= runs; n++) {
  const name = `${distro}-${pkg}-${n}`
  const logs = join(outDir, name)
  rmSync(logs, { recursive: true, force: true })
  mkdirSync(logs, { recursive: true })
  console.log(`\n▶ Прогон ${n}/${runs}: ${distro} + ${pkgFile}\n`)
  const t = Date.now()
  const r = spawnSync('docker', [
    'run', '--rm', '--name', `playly-test-${name}-${process.pid}`,
    '--shm-size', '512m', '--ulimit', 'core=0', // без дампов падений: WSL складывал их на C: по 3-6 ГБ
    '-e', `PLAYLY_TEST_DISTRO=${distro}`, '-e', `PLAYLY_TEST_PKG=${pkg}`, '-e', `PLAYLY_TEST_FILE=/pkg/${pkgFile}`,
    '-e', `PLAYLY_TEST_ALIVE=${alive}`,
    '-v', `${pkgDir}:/pkg:ro`, '-v', `${harness}:/harness:ro`, '-v', `${binDir}:/tools:ro`, '-v', `${logs}:/results`,
    image, 'sh', '-c', prep,
  ], { stdio: 'inherit', timeout: 30 * 60 * 1000 })
  const resFile = join(logs, 'result.json')
  let res
  if (existsSync(resFile)) {
    res = JSON.parse(readFileSync(resFile, 'utf8'))
  } else {
    res = { distro, pkg, checks: [{ id: 'container', name: 'container run', status: 'fail', detail: `нет result.json, код ${r.status}` }] }
  }
  res.run = n
  res.containerExit = r.status
  res.wallSec = Math.round((Date.now() - t) / 1000)
  writeFileSync(join(outDir, `${name}.json`), JSON.stringify(res, null, 2))
  results.push(res)
}

/* ===== Таблица: строка на проверку, столбец на прогон ===== */
const short = (detail) => {
  if (detail == null || detail === '') return ''
  if (typeof detail === 'string') return detail
  const pick = detail.error || detail.problems || detail.harnessError || detail.absent && 'absent' || detail.errorLines || detail.notFound
  return typeof pick === 'string' ? pick : pick ? JSON.stringify(pick) : ''
}
const ids = [...new Set(results.flatMap((r) => r.checks.map((c) => c.id)))]
const mark = { pass: 'PASS', fail: 'FAIL', skip: 'skip' }
console.log(`\n${distro} + ${pkg}: ${pkgFile}\n`)
console.log(`${'check'.padEnd(22)}${results.map((r) => `run ${r.run}`.padEnd(8)).join('')}detail (last run)`)
for (const id of ids) {
  const cells = results.map((r) => {
    const c = r.checks.find((x) => x.id === id)
    return (c ? mark[c.status] : '-').padEnd(8)
  })
  const last = [...results].reverse().map((r) => r.checks.find((x) => x.id === id)).find(Boolean)
  const note = last && last.status !== 'pass' ? short(last.detail) : ''
  console.log(`${id.padEnd(22)}${cells.join('')}${note.replace(/\s+/g, ' ').slice(0, 110)}`)
}
const failed = results.some((r) => r.checks.some((c) => c.status === 'fail') || !r.checks.length)
console.log(`\nРезультаты: ${outDir}\${distro}-${pkg}-<n>.json (логи — в одноимённых папках)`)
console.log(failed ? '\n✖ Есть проваленные проверки\n' : '\n✔ Все проверки прошли (skip — не провал)\n')
process.exit(failed ? 1 : 0)
