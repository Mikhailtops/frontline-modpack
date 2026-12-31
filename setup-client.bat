@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"

set "PACK_URL=https://raw.githubusercontent.com/Mikhailtops/frontline-modpack/main/pack.toml"
set "BOOTSTRAP_JAR=packwiz-installer-bootstrap.jar"

if not exist "%BOOTSTRAP_JAR%" (
    echo Скачиваю packwiz-installer-bootstrap.jar...
    powershell -NoProfile -ExecutionPolicy Bypass -Command "Invoke-WebRequest -Uri 'https://github.com/packwiz/packwiz-installer-bootstrap/releases/download/v0.0.3/packwiz-installer-bootstrap.jar' -OutFile '%BOOTSTRAP_JAR%'"
)

echo "%PACK_URL%" | findstr "<USER>" >nul
if not errorlevel 1 (
    echo [WARN] Замените ^<USER^> в PACK_URL перед распространением клиентам.
    pause
    exit /b 1
)

java -jar "%BOOTSTRAP_JAR%" -g "%PACK_URL%"
pause
