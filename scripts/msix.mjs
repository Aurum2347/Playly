#!/usr/bin/env node
/*
 * Пакет Playly для Microsoft Store (.msix):
 *   npm run msix                                   собрать Store-версию и упаковать её в release-store/
 *   npm run msix -- --skip-build                   не собирать, взять уже собранный src-tauri/target-store/release/app.exe
 *   npm run msix -- --skip-build --exe=<путь>      упаковать любой готовый .exe (например, для проверки манифеста)
 *   npm run msix -- --name=… --publisher=… --publisher-name=…   данные пакета из Partner Center
 *
 * 1. Проверяет, что версия одинаковая во всех местах.
 * 2. Собирает Playly с PLAYLY_STORE=1 (без своей установки и автообновлений — их делает Store)
 *    в отдельную папку src-tauri/target-store, чтобы не смешивать с обычной сборкой.
 * 3. Складывает Playly.exe, AppxManifest.xml и Assets/ в release-store/staging и пакует makeappx.
 *    Пакет не подписывается: при загрузке в Partner Center его подписывает сам Store.
 *
 * Данные пакета (Identity) берутся со страницы Product identity в Partner Center;
 * по умолчанию стоят заглушки. Их можно задать и переменными окружения
 * PLAYLY_MSIX_NAME, PLAYLY_MSIX_PUBLISHER, PLAYLY_MSIX_PUBLISHER_NAME.
 */
import { spawnSync } from 'node:child_process'
import { copyFileSync, existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { join, resolve } from 'node:path'

const root = resolve(import.meta.dirname, '..')

const fail = (msg) => {
  console.error(`\n✖ ${msg}\n`)
  process.exit(1)
}
const warn = (msg) => console.warn(`\n⚠ ${msg}`)

if (process.platform !== 'win32') fail('Пакет для Microsoft Store собирается только на Windows')

/* ===== Аргументы ===== */
const args = process.argv.slice(2)
const flag = (name) => args.includes(name)
/* И --exe=путь, и --exe путь */
const option = (name) => {
  const eq = args.find((a) => a.startsWith(`${name}=`))
  if (eq) return eq.slice(name.length + 1)
  const i = args.indexOf(name)
  return i >= 0 && args[i + 1] && !args[i + 1].startsWith('--') ? args[i + 1] : undefined
}
const skipBuild = flag('--skip-build')
const exeArg = option('--exe')
if (exeArg && !skipBuild) fail('--exe работает только вместе с --skip-build')

/* ===== Версия: должна совпадать везде ===== */
const read = (...p) => readFileSync(join(root, ...p), 'utf8')
const version = JSON.parse(read('src-tauri', 'tauri.conf.json')).version
const versions = {
  'src-tauri/tauri.conf.json': version,
  'src-tauri/Cargo.toml': read('src-tauri', 'Cargo.toml').match(/^version\s*=\s*"([^"]+)"/m)?.[1],
  'package.json': JSON.parse(read('package.json')).version,
  'src/lib/version.ts': read('src', 'lib', 'version.ts').match(/APP_VERSION\s*=\s*'([^']+)'/)?.[1],
}
const mismatched = Object.entries(versions).filter(([, v]) => v !== version)
if (mismatched.length) {
  fail(
    `Версия не совпадает (в tauri.conf.json — ${version}):\n` +
      mismatched.map(([f, v]) => `    ${f}: ${v ?? 'не найдена'}`).join('\n') +
      '\n  Поменяйте её во всех четырёх файлах и запустите снова.'
  )
}
/* В MSIX версия из четырёх чисел до 65535; четвёртое Store требует нулём */
const parts = version.split('.')
if (parts.length !== 3 || parts.some((p) => !/^\d+$/.test(p) || Number(p) > 65535)) {
  fail(`Версия ${version} не подходит для MSIX: нужно три числа вида 2.0.9 (каждое не больше 65535)`)
}
const msixVersion = `${version}.0`

/* ===== Данные пакета (Identity) ===== */
const identity = {
  name: option('--name') ?? process.env.PLAYLY_MSIX_NAME ?? 'Aurum2347.Playly',
  publisher: option('--publisher') ?? process.env.PLAYLY_MSIX_PUBLISHER ?? 'CN=Aurum2347',
  publisherName: option('--publisher-name') ?? process.env.PLAYLY_MSIX_PUBLISHER_NAME ?? 'Aurum2347',
}
/* Хоть одно значение не задано — значит, в пакете заглушка */
const placeholders =
  !(option('--name') ?? process.env.PLAYLY_MSIX_NAME) ||
  !(option('--publisher') ?? process.env.PLAYLY_MSIX_PUBLISHER) ||
  !(option('--publisher-name') ?? process.env.PLAYLY_MSIX_PUBLISHER_NAME)
if (!/^[A-Za-z0-9.-]{3,50}$/.test(identity.name)) {
  fail(`Имя пакета «${identity.name}» не подходит: 3–50 символов, только латиница, цифры, точка и дефис`)
}
if (!/^CN=/.test(identity.publisher)) fail(`Publisher «${identity.publisher}» должен начинаться с CN= (как в Partner Center)`)

const storeDir = join(root, 'src-tauri', 'target-store')
const storeExe = join(storeDir, 'release', 'app.exe')

/* ===== Сборка ===== */
if (!skipBuild) {
  console.log(`\n▶ Сборка Playly ${version} для Microsoft Store (PLAYLY_STORE=1)…\n`)
  const env = { ...process.env, PLAYLY_STORE: '1', CARGO_TARGET_DIR: storeDir }
  /* Только сам .exe: установщик и подпись обновлений Store-версии не нужны */
  const build = spawnSync('npx', ['tauri', 'build', '--no-bundle'], { cwd: root, env, stdio: 'inherit', shell: true })
  if (build.status !== 0) fail('Сборка не удалась — смотрите вывод выше')
}

const exe = exeArg ? resolve(exeArg) : storeExe
if (!existsSync(exe)) {
  fail(
    `Не найден ${exe}\n` +
      (skipBuild && !exeArg
        ? '  Соберите Store-версию (npm run msix без --skip-build)\n' +
          '  или для проверки пакета укажите любой .exe: --skip-build --exe=src-tauri/target/release/app.exe'
        : '  Сборка прошла, но .exe не появился — смотрите вывод выше')
  )
}
if (exeArg) warn(`Пакуется ${exe} — это может быть не Store-сборка. Такой пакет годится только для проверки, не для загрузки.`)

/* ===== Папка пакета: Playly.exe, AppxManifest.xml, Assets/ ===== */
const out = join(root, 'release-store')
const staging = join(out, 'staging')
rmSync(staging, { recursive: true, force: true })
mkdirSync(join(staging, 'Assets'), { recursive: true })
copyFileSync(exe, join(staging, 'Playly.exe'))

/* Картинки — из src-tauri/icons (их делает npx tauri icon, размеры там правильные) */
const iconsDir = join(root, 'src-tauri', 'icons')
const assets = ['Square44x44Logo.png', 'Square150x150Logo.png', 'StoreLogo.png']
for (const a of assets) {
  if (!existsSync(join(iconsDir, a))) fail(`Нет картинки ${join(iconsDir, a)} — пересоздайте иконки: npx tauri icon <картинка>`)
  copyFileSync(join(iconsDir, a), join(staging, 'Assets', a))
}
/* Широкая плитка необязательна; Square310x310 без неё ставить нельзя, поэтому обе — только парой */
const wide = ['Wide310x150Logo.png', 'Square310x310Logo.png']
const hasWide = wide.every((a) => existsSync(join(iconsDir, a)))
if (hasWide) for (const a of wide) copyFileSync(join(iconsDir, a), join(staging, 'Assets', a))

/* ===== AppxManifest.xml ===== */
const xml = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;')
const description = 'Playly — музыкальный плеер'
const defaultTile = hasWide
  ? `
        <uap:DefaultTile Wide310x150Logo="Assets\\Wide310x150Logo.png" Square310x310Logo="Assets\\Square310x310Logo.png" />`
  : ''
/* FullTrustApplication — обычное настольное приложение (нужна возможность runFullTrust);
   .playly открываются так же, как без Store: путь к файлу приходит аргументом командной строки */
const manifest = `<?xml version="1.0" encoding="utf-8"?>
<Package
  xmlns="http://schemas.microsoft.com/appx/manifest/foundation/windows10"
  xmlns:uap="http://schemas.microsoft.com/appx/manifest/uap/windows10"
  xmlns:rescap="http://schemas.microsoft.com/appx/manifest/foundation/windows10/restrictedcapabilities"
  IgnorableNamespaces="uap rescap">
  <Identity Name="${xml(identity.name)}" Publisher="${xml(identity.publisher)}" Version="${msixVersion}" ProcessorArchitecture="x64" />
  <Properties>
    <DisplayName>Playly</DisplayName>
    <PublisherDisplayName>${xml(identity.publisherName)}</PublisherDisplayName>
    <Logo>Assets\\StoreLogo.png</Logo>
  </Properties>
  <Dependencies>
    <TargetDeviceFamily Name="Windows.Desktop" MinVersion="10.0.17763.0" MaxVersionTested="10.0.26100.0" />
  </Dependencies>
  <Resources>
    <Resource Language="ru-RU" />
    <Resource Language="en-US" />
  </Resources>
  <Capabilities>
    <rescap:Capability Name="runFullTrust" />
  </Capabilities>
  <Applications>
    <Application Id="Playly" Executable="Playly.exe" EntryPoint="Windows.FullTrustApplication">
      <uap:VisualElements
        DisplayName="Playly"
        Description="${xml(description)}"
        BackgroundColor="transparent"
        Square150x150Logo="Assets\\Square150x150Logo.png"
        Square44x44Logo="Assets\\Square44x44Logo.png">${defaultTile}
      </uap:VisualElements>
      <Extensions>
        <uap:Extension Category="windows.fileTypeAssociation">
          <uap:FileTypeAssociation Name="playlypack">
            <uap:DisplayName>Playly track pack</uap:DisplayName>
            <uap:Logo>Assets\\Square44x44Logo.png</uap:Logo>
            <uap:SupportedFileTypes>
              <uap:FileType>.playly</uap:FileType>
            </uap:SupportedFileTypes>
          </uap:FileTypeAssociation>
        </uap:Extension>
      </Extensions>
    </Application>
  </Applications>
</Package>
`
writeFileSync(join(staging, 'AppxManifest.xml'), manifest)

/* ===== makeappx из Windows SDK (самый новый) ===== */
const findMakeAppx = () => {
  if (process.env.MAKEAPPX) return process.env.MAKEAPPX
  const bin = join(process.env['ProgramFiles(x86)'] ?? 'C:\\Program Files (x86)', 'Windows Kits', '10', 'bin')
  if (!existsSync(bin)) return undefined
  const byVersion = (a, b) => {
    const [x, y] = [a, b].map((v) => v.split('.').map(Number))
    for (let i = 0; i < 4; i++) if (x[i] !== y[i]) return y[i] - x[i]
    return 0
  }
  const sdk = readdirSync(bin)
    .filter((d) => /^\d+\.\d+\.\d+\.\d+$/.test(d) && existsSync(join(bin, d, 'x64', 'makeappx.exe')))
    .sort(byVersion)[0]
  return sdk ? join(bin, sdk, 'x64', 'makeappx.exe') : undefined
}
const makeappx = findMakeAppx()
if (!makeappx || !existsSync(makeappx)) {
  fail(
    'Не найден makeappx.exe. Поставьте Windows SDK (компонент «MSIX Packaging Tools»)\n' +
      '  или укажите путь к нему в переменной MAKEAPPX'
  )
}

/* ===== Упаковка (makeappx заодно проверяет манифест по схеме) ===== */
const msix = join(out, `Playly_${msixVersion}_x64.msix`)
console.log(`\n▶ Упаковка ${msix}…\n`)
const pack = spawnSync(makeappx, ['pack', '/d', staging, '/p', msix, '/o'], { cwd: root, stdio: 'inherit' })
if (pack.status !== 0 || !existsSync(msix)) fail('makeappx не смог собрать пакет — смотрите вывод выше')

if (placeholders) {
  warn(
    'В пакете заглушки Identity. Настоящие значения — в Partner Center, страница Product identity:\n' +
      '    Package/Identity/Name                  → --name=…            или PLAYLY_MSIX_NAME\n' +
      '    Package/Identity/Publisher (CN=…)      → --publisher=…       или PLAYLY_MSIX_PUBLISHER\n' +
      '    Package/Properties/PublisherDisplayName → --publisher-name=… или PLAYLY_MSIX_PUBLISHER_NAME\n' +
      '  С заглушками Store пакет не примет.'
  )
}

console.log(`\n✔ Готово: ${msix}
  Папка пакета (для локальной проверки): ${staging}

  Дальше:
    • Store: Partner Center → Playly → Submission → Packages, загрузите .msix (подпишет сам Store).
    • Проверка на этом ПК, вариант 1 (включите «Режим разработчика» в Параметрах Windows):
        powershell Add-AppxPackage -Register "${join(staging, 'AppxManifest.xml')}"
    • Вариант 2: подпишите .msix своим самоподписанным сертификатом, у которого Subject совпадает
      с Publisher (${identity.publisher}), доверьте сертификат и поставьте пакет двойным щелчком:
        signtool sign /fd SHA256 /a /f <cert.pfx> /p <пароль> "${msix}"\n`)
