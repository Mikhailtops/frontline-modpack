@echo off
chcp 65001 >nul
setlocal
title Frontline Server
cd /d "%~dp0"

set "PACK_URL=https://raw.githubusercontent.com/Mikhailtops/frontline-modpack/main/pack.toml"

echo [1/4] Создаю резервную копию мира (включены разрушения от взрывов)...
if exist "backup-world.bat" (
    call backup-world.bat
) else (
    echo [ВНИМАНИЕ] backup-world.bat не найден, бэкап пропущен.
)

echo [2/4] Синхронизирую сборку с GitHub (packwiz -s server)...
echo "%PACK_URL%" | findstr "<USER>" >nul
if not errorlevel 1 (
    echo [SKIP] PACK_URL ещё не задан — пропускаю синхронизацию с GitHub.
) else (
    java -jar packwiz-installer-bootstrap.jar -g -s server "%PACK_URL%"
    if errorlevel 1 (
        echo [ВНИМАНИЕ] Не удалось обновить сборку. Продолжаю запуск с текущими файлами...
    )
)

:: FL_SERVERCONFIG_SYNC_V1
echo [3/4] Проверяю defaultconfigs -^> world\serverconfig (только недостающие)...
if exist "world\serverconfig" (
    if exist "defaultconfigs" (
        powershell -NoProfile -ExecutionPolicy Bypass -Command "$def=(Resolve-Path 'defaultconfigs').Path; $srv=(Resolve-Path 'world\serverconfig').Path; Get-ChildItem -LiteralPath $def -Recurse -File | ForEach-Object { $rel=$_.FullName.Substring($def.Length+1); $dst=Join-Path $srv $rel; if(-not (Test-Path -LiteralPath $dst)){ New-Item -ItemType Directory -Path (Split-Path -Parent $dst) -Force | Out-Null; Copy-Item -LiteralPath $_.FullName -Destination $dst; Write-Host ('  [SYNC] ' + $rel) } }"
    )
)

echo [4/4] Запускаю Forge сервер...
if exist "run.bat" (
    call run.bat nogui
) else (
    echo [ОШИБКА] run.bat не найден! Сначала запусти setup-server.bat.
)
pause
