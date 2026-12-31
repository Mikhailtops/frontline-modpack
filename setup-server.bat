@echo off
chcp 65001 >nul
setlocal
set "FL_SELF=%~f0"
set "FL_DIR=%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -Command "$c = [IO.File]::ReadAllText($env:FL_SELF, [Text.Encoding]::UTF8); $m = '::PS_PAYLOAD' + '_BEGIN::'; $i = $c.IndexOf($m); if ($i -lt 0) { Write-Host '[ОШИБКА] Не найден блок скрипта.'; exit 1 }; Invoke-Expression $c.Substring($i + $m.Length)"
set "FL_RC=%ERRORLEVEL%"
echo.
pause
exit /b %FL_RC%
::PS_PAYLOAD_BEGIN::

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$WORK_DIR        = $env:FL_DIR.TrimEnd('\')
Set-Location -LiteralPath $WORK_DIR

$MC_VERSION      = "1.20.1"
$FORGE_VERSION   = "47.4.10"
$PACK_URL        = "https://raw.githubusercontent.com/Mikhailtops/frontline-modpack/main/pack.toml"
$BOOTSTRAP_JAR   = "packwiz-installer-bootstrap.jar"
$BOOTSTRAP_URL   = "https://github.com/packwiz/packwiz-installer-bootstrap/releases/download/v0.0.3/packwiz-installer-bootstrap.jar"
$FORGE_INSTALLER = "forge-$MC_VERSION-$FORGE_VERSION-installer.jar"
$FORGE_URL       = "https://maven.minecraftforge.net/net/minecraftforge/forge/$MC_VERSION-$FORGE_VERSION/$FORGE_INSTALLER"
$JAVA_URL        = "https://adoptium.net/temurin/releases/?version=17&os=windows&arch=x64"

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)

Write-Host "================================================================" -ForegroundColor Cyan
Write-Host "  Frontline — Идемпотентная настройка сервера (Windows)" -ForegroundColor Cyan
Write-Host "  Minecraft $MC_VERSION / Forge $FORGE_VERSION (3 фракции)" -ForegroundColor Cyan
Write-Host "================================================================" -ForegroundColor Cyan

# 1. Java 17 check
$javaCmd = Get-Command "java" -ErrorAction SilentlyContinue
if (-not $javaCmd) {
    Write-Host "[ОШИБКА] Java не найдена в PATH! Установи Temurin Java 17: $JAVA_URL" -ForegroundColor Red
    exit 1
}
$psi = New-Object System.Diagnostics.ProcessStartInfo
$psi.FileName = $javaCmd.Source
$psi.Arguments = "-version"
$psi.RedirectStandardError = $true; $psi.RedirectStandardOutput = $true
$psi.UseShellExecute = $false; $psi.CreateNoWindow = $true
$proc = [System.Diagnostics.Process]::Start($psi)
$javaVerOut = $proc.StandardError.ReadToEnd() + "`n" + $proc.StandardOutput.ReadToEnd()
$proc.WaitForExit(5000) | Out-Null
$javaVer = if ($javaVerOut -match 'version\s+"([^"]+)"') { $Matches[1] } else { "неизвестна" }
if ($javaVer -match '^17(\.|$)') { Write-Host "[OK] Java 17 ($javaVer)" -ForegroundColor Green }
else { Write-Host "[WARN] Найдена Java $javaVer (рекомендуется Java 17: $JAVA_URL)" -ForegroundColor Yellow }

# 2. packwiz-installer-bootstrap.jar
if (-not (Test-Path -LiteralPath $BOOTSTRAP_JAR)) {
    Invoke-WebRequest -Uri $BOOTSTRAP_URL -OutFile $BOOTSTRAP_JAR
    Write-Host "[UPDATED] Скачан $BOOTSTRAP_JAR" -ForegroundColor Cyan
}

# 3. Forge server
$forgeLibDir = Join-Path $WORK_DIR "libraries\net\minecraftforge\forge\$MC_VERSION-$FORGE_VERSION"
if (-not (Test-Path -LiteralPath $forgeLibDir)) {
    if (-not (Test-Path -LiteralPath $FORGE_INSTALLER)) {
        Invoke-WebRequest -Uri $FORGE_URL -OutFile $FORGE_INSTALLER
    }
    & java -jar $FORGE_INSTALLER --installServer
    if ($LASTEXITCODE -ne 0) { exit 1 }
    Write-Host "[UPDATED] Установлен Forge $MC_VERSION-$FORGE_VERSION" -ForegroundColor Cyan
}

# 4. Packwiz sync (-s server)
if ($PACK_URL -match '<USER>') {
    Write-Host "[SKIP] PACK_URL ещё не задан (замени <USER> после публикации в GitHub)." -ForegroundColor Yellow
} else {
    & java -jar $BOOTSTRAP_JAR -g -s server $PACK_URL
    if ($LASTEXITCODE -ne 0) { exit 1 }
    Write-Host "[OK] Сборка синхронизирована (packwiz -s server)" -ForegroundColor Green
}

# 5. JVM args
$jvmArgsPath = Join-Path $WORK_DIR "user_jvm_args.txt"
if (-not (Test-Path -LiteralPath $jvmArgsPath)) {
    $lines = @(
        "-Xms6G", "-Xmx8G", "-XX:+UseG1GC", "-XX:+ParallelRefProcEnabled",
        "-XX:MaxGCPauseMillis=200", "-XX:+UnlockExperimentalVMOptions", "-XX:+DisableExplicitGC",
        "-XX:+AlwaysPreTouch", "-XX:G1NewSizePercent=30", "-XX:G1MaxNewSizePercent=40",
        "-XX:G1HeapRegionSize=8M", "-XX:G1ReservePercent=20", "-XX:G1HeapWastePercent=5",
        "-XX:G1MixedGCCountTarget=4", "-XX:InitiatingHeapOccupancyPercent=15",
        "-XX:G1MixedGCLiveThresholdPercent=90", "-XX:G1RSetUpdatingPauseTimePercent=5",
        "-XX:SurvivorRatio=32", "-XX:+PerfDisableSharedMem", "-XX:MaxTenuringThreshold=1"
    )
    [IO.File]::WriteAllText($jvmArgsPath, ($lines -join "`n") + "`n", $utf8NoBom)
    Write-Host "[UPDATED] Создан user_jvm_args.txt (-Xms6G -Xmx8G)" -ForegroundColor Cyan
}

# 6. EULA
$eulaPath = Join-Path $WORK_DIR "eula.txt"
if (-not (Test-Path -LiteralPath $eulaPath)) {
    [IO.File]::WriteAllText($eulaPath, "# Auto-accepted by Frontline setup-server.bat`neula=true`n", $utf8NoBom)
}

# 7. server.properties
$propsPath = Join-Path $WORK_DIR "server.properties"
if (-not (Test-Path -LiteralPath $propsPath)) {
    $props = @(
        "# Generated by Frontline setup-server.bat"
        "online-mode=false"
        "server-port=25565"
        "enable-command-block=false"
        "pvp=true"
        "difficulty=normal"
        "view-distance=10"
        "simulation-distance=8"
        "max-players=6"
        "motd=Frontline - 3 Factions"
    )
    [IO.File]::WriteAllText($propsPath, ($props -join "`n") + "`n", $utf8NoBom)
    Write-Host "[UPDATED] Создан server.properties (pvp=true)" -ForegroundColor Cyan
}

Write-Host "`n[OK] Настройка завершена. Положите карту города в world\ и запускайте start-server.bat." -ForegroundColor Green
