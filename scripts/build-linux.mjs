#!/usr/bin/env node
/*
 * Сборка Playly под Linux в Docker — с любой ОС, где есть Docker:
 *   npm run build:linux              .AppImage, .deb и .rpm в release-linux/
 *   npm run build:linux -- --check   только проверки Rust под Linux: cargo clippy -D warnings и cargo test
 *
 * Сборка идёт в Ubuntu 22.04 (scripts/linux/Dockerfile): пакеты запускаются и на дистрибутивах новее.
 * В контейнер попадают файлы рабочей копии (в том числе ещё не закоммиченные), кроме игнорируемых git.
 * Кеши npm, cargo и папка target лежат в томах Docker (playly-*) — повторная сборка идёт в разы быстрее.
 * Подпись обновлений: если задан TAURI_SIGNING_PRIVATE_KEY, рядом с AppImage появится .sig (так собирает
 * npm run release); без ключа — сборка для проверки.
 */
import { spawnSync } from 'node:child_process'
import { mkdirSync, readdirSync, rmSync } from 'node:fs'
import { join, resolve } from 'node:path'

const root = resolve(import.meta.dirname, '..')
const image = 'playly-linux-build'
const out = join(root, 'release-linux')
const checkOnly = process.argv.includes('--check')
const signed = Boolean(process.env.TAURI_SIGNING_PRIVATE_KEY)

const fail = (msg) => {
  console.error(`\n✖ ${msg}\n`)
  process.exit(1)
}
const docker = (args) => spawnSync('docker', args, { cwd: root, stdio: 'inherit' })

if (spawnSync('docker', ['info'], { stdio: 'ignore' }).status !== 0) fail('Docker не запущен')

console.log('\n▶ Образ для сборки…\n')
if (docker(['build', '-t', image, join(root, 'scripts', 'linux')]).status !== 0) fail('Не удалось собрать образ')

/* Внутри контейнера: копируем исходники (без node_modules и прочего из .gitignore) и собираем там */
const copy = [
  'set -e',
  'git config --global --add safe.directory /repo',
  /* android-app/ — остатки ветки android (не отслеживается здесь): в контейнер не берём */
  'cd /repo && git ls-files -z --cached --others --exclude-standard -- . \":(exclude)android-app\" | tar --null -cf - -T - | tar -xf - -C /build',
  /* Рабочая копия с Windows: переводы строк CRLF -> LF только у скриптов, которые исполняет Linux */
  "cd /build && find . -name '*.sh' -not -path './node_modules/*' -exec sed -i 's/\\r$//' {} +",
]
const build = checkOnly
  ? [
      'cd /build/src-tauri',
      'cargo clippy --locked --all-targets -- -D warnings',
      'cargo test --locked',
    ]
  : [
      /* Том target живёт между сборками: старые пакеты из bundle/ не должны попасть в release-linux/ */
      'rm -rf /build/src-tauri/target/release/bundle',
      'cd /build && npm ci --no-audit --no-fund',
      /* AppImage без своей libwayland-client: старая из Ubuntu 22.04 со свежей Mesa хоста (Fedora, openSUSE, Arch)
       * роняет WebKitWebProcess — "Could not create default EGL display: EGL_BAD_PARAMETER", окно пустое.
       * libwayland-client есть в любой системе с GTK3, берём системную. */
      'export LINUXDEPLOY_EXCLUDED_LIBRARIES="libwayland-client.so*"',
      /* Ключ подписи есть — собираем и файлы для автообновления AppImage (.sig) */
      signed
        ? `npx tauri build --config '{"bundle":{"createUpdaterArtifacts":true}}'`
        : 'npx tauri build',
      'B=/build/src-tauri/target/release/bundle',
      'if find $B/appimage -path "*AppDir*" -name "libwayland-client.so*" | grep -q .; then echo "AppImage несёт libwayland-client" >&2; exit 1; fi',
      'cp $B/appimage/*.AppImage $B/deb/*.deb $B/rpm/*.rpm /out/',
      'if ls $B/appimage/*.AppImage.sig >/dev/null 2>&1; then cp $B/appimage/*.AppImage.sig /out/; fi',
      'chmod +x /out/*.AppImage',
      'cd /out && sha256sum * > SHA256SUMS && ls -la /out',
    ]
const script = [...copy, ...build].join(' && ')

if (!checkOnly) {
  rmSync(out, { recursive: true, force: true })
  mkdirSync(out)
}

console.log(checkOnly ? '\n▶ Проверки Rust под Linux…\n' : '\n▶ Сборка Playly в контейнере…\n')
const env = signed ? ['-e', 'TAURI_SIGNING_PRIVATE_KEY', '-e', 'TAURI_SIGNING_PRIVATE_KEY_PASSWORD'] : []
const run = docker([
  'run', '--rm',
  ...env,
  '-v', `${root}:/repo:ro`,
  ...(checkOnly ? [] : ['-v', `${out}:/out`]),
  '-v', 'playly-npm:/root/.npm',
  '-v', 'playly-cargo:/root/.cargo/registry',
  /* Проверки — в своём томе: не мешают идущей рядом сборке релиза */
  '-v', `${checkOnly ? 'playly-target-check' : 'playly-target'}:/build/src-tauri/target`,
  image, 'bash', '-c', script,
])
if (run.status !== 0) fail(checkOnly ? 'Проверки не прошли — смотрите вывод выше' : 'Сборка не удалась — смотрите вывод выше')
if (!checkOnly) {
  const files = readdirSync(out)
  for (const ext of ['.AppImage', '.deb', '.rpm']) {
    if (!files.some((f) => f.endsWith(ext))) fail(`В ${out} нет ${ext}`)
  }
}
console.log(checkOnly ? '\n✔ Проверки прошли\n' : `\n✔ Готово: ${out}\n`)
