# Удаление Playly (install.rs, do_uninstall): ждём, пока Playly закроется, и убираем его файлы.
# Записи в реестре к этому моменту уже удалены самим Playly.
$ErrorActionPreference = 'SilentlyContinue'
$exe = $env:PLAYLY_EXE
if (![IO.Path]::IsPathRooted($exe)) { exit 1 }
$running = if ([int]$env:PLAYLY_PID -gt 0) { Get-Process -Id ([int]$env:PLAYLY_PID) -ErrorAction SilentlyContinue }
if ($running) { $running | Wait-Process -Timeout 30 }

$shell = New-Object -ComObject WScript.Shell
$programs = if ($env:PLAYLY_PROGRAMS) { $env:PLAYLY_PROGRAMS } else { [Environment]::GetFolderPath('Programs') }
$desktop = if ($env:PLAYLY_DESKTOP_DIR) { $env:PLAYLY_DESKTOP_DIR } else { [Environment]::GetFolderPath('Desktop') }
# Только свои ярлыки: те, что ведут на этот Playly.exe
foreach ($link in @((Join-Path $programs 'Playly.lnk'), (Join-Path $desktop 'Playly.lnk'), (Join-Path $desktop 'Playly Custom.lnk'))) {
    if (Test-Path -LiteralPath $link) {
        try { if ($shell.CreateShortcut($link).TargetPath -ieq $exe) { Remove-Item -LiteralPath $link -Force } } catch {}
    }
}

$files = @($exe) + (@('old.exe', 'update.exe', 'update.playly-tmp', 'failed.exe', 'install.tmp') | ForEach-Object { [IO.Path]::ChangeExtension($exe, $_) })
for ($i = 0; $i -lt 60; $i++) {
    $left = @($files | Where-Object { Test-Path -LiteralPath $_ })
    if ($left.Count -eq 0) { break }
    $left | ForEach-Object { Remove-Item -LiteralPath $_ -Force -ErrorAction SilentlyContinue }
    Start-Sleep -Milliseconds 250
}
# Папку — только если в ней больше ничего нет
$dir = Split-Path -LiteralPath $exe
if ((Test-Path -LiteralPath $dir) -and !(Get-ChildItem -LiteralPath $dir -Force | Select-Object -First 1)) {
    Remove-Item -LiteralPath $dir -Force
}

# Настройки и медиатека — если человек так решил. WebView2 отпускает свою папку чуть позже Playly
if ($env:PLAYLY_DATA) {
    foreach ($data in $env:PLAYLY_DATA.Split([char]'|')) {
        for ($i = 0; $i -lt 60 -and (Test-Path -LiteralPath $data); $i++) {
            Remove-Item -LiteralPath $data -Recurse -Force -ErrorAction SilentlyContinue
            if (Test-Path -LiteralPath $data) { Start-Sleep -Milliseconds 250 }
        }
    }
}
