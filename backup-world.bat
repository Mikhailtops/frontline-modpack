@echo off
chcp 65001 >nul
setlocal
set "FL_DIR=%~dp0"
set "MAX_BACKUPS=3"
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
  "$ErrorActionPreference='Stop'; $dir=$env:FL_DIR.TrimEnd('\'); $world=Join-Path $dir 'world'; if(-not (Test-Path -LiteralPath $world)){ Write-Host '[BACKUP] world/ not found, skip.'; exit 0 }; $bdir=Join-Path $dir 'backups'; New-Item -ItemType Directory -Path $bdir -Force | Out-Null; $ts=(Get-Date).ToString('yyyy-MM-dd_HH-mm-ss'); $zip=Join-Path $bdir ('world_' + $ts + '.zip'); Write-Host ('[BACKUP] Archiving world/ -> backups\' + (Split-Path -Leaf $zip) + ' ...'); Compress-Archive -LiteralPath $world -DestinationPath $zip -CompressionLevel Fastest -Force; $max=[int]$env:MAX_BACKUPS; $old=Get-ChildItem -LiteralPath $bdir -Filter 'world_*.zip' | Sort-Object LastWriteTime -Descending | Select-Object -Skip $max; foreach($f in $old){ Remove-Item -LiteralPath $f.FullName -Force; Write-Host ('[BACKUP] Pruned ' + $f.Name) }; Write-Host '[BACKUP] Done.'"
exit /b %ERRORLEVEL%
