@echo off
chcp 65001 >nul
setlocal
set "FL_SELF=%~f0"
set "FL_DIR=%~dp0"
powershell -STA -NoProfile -ExecutionPolicy Bypass -Command "$c = [IO.File]::ReadAllText($env:FL_SELF, [Text.Encoding]::UTF8); $m = '::PS_PAYLOAD' + '_BEGIN::'; $i = $c.IndexOf($m); if ($i -lt 0) { Write-Host '[ERR] Payload missing'; exit 1 }; Invoke-Expression $c.Substring($i + $m.Length)"
exit /b %ERRORLEVEL%
::PS_PAYLOAD_BEGIN::

Add-Type -AssemblyName System.Windows.Forms
Add-Type -AssemblyName System.Drawing
Add-Type -AssemblyName System.IO.Compression.FileSystem
[System.Windows.Forms.Application]::EnableVisualStyles()
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$SCRIPT_DIR   = $env:FL_DIR.TrimEnd('\')
$PACK_URL     = "https://raw.githubusercontent.com/Mikhailtops/frontline-modpack/main/pack.toml"
$ICON_URL     = "https://raw.githubusercontent.com/Mikhailtops/frontline-modpack/main/server-assets/frontline-icon.png"
$BOOTSTRAP_URL= "https://github.com/packwiz/packwiz-installer-bootstrap/releases/download/v0.0.3/packwiz-installer-bootstrap.jar"
$FORGE_URL    = "https://maven.minecraftforge.net/net/minecraftforge/forge/1.20.1-47.4.10/forge-1.20.1-47.4.10-installer.jar"
$MC_VER       = "1.20.1"
$FORGE_VER    = "47.4.10"
$utf8NoBom    = New-Object System.Text.UTF8Encoding($false)

# Auto-detect installed launchers on Windows
$launchers = New-Object System.Collections.Generic.List[hashtable]
$candidates = @(
    @{ Name = "FreesmLauncher";     Type = "prism";    Path = Join-Path $env:APPDATA "FreesmLauncher\instances" }
    @{ Name = "Prism Launcher";     Type = "prism";    Path = Join-Path $env:APPDATA "PrismLauncher\instances" }
    @{ Name = "MultiMC";            Type = "prism";    Path = Join-Path $env:APPDATA "MultiMC\instances" }
    @{ Name = "Modrinth App";       Type = "modrinth"; Path = Join-Path $env:APPDATA "ModrinthApp\profiles" }
    @{ Name = "ATLauncher";         Type = "at";       Path = Join-Path $env:APPDATA "ATLauncher\instances" }
    @{ Name = "CurseForge";         Type = "cf";       Path = Join-Path $env:USERPROFILE "curseforge\minecraft\Instances" }
    @{ Name = "Official / TLauncher (.minecraft)"; Type = "vanilla"; Path = Join-Path $env:APPDATA ".minecraft" }
)
foreach ($cand in $candidates) {
    $parent = Split-Path -Parent $cand.Path
    if ((Test-Path -LiteralPath $cand.Path) -or (Test-Path -LiteralPath $parent)) {
        $launchers.Add($cand)
    }
}
if ($launchers.Count -eq 0) {
    $launchers.Add(@{ Name = "Обычная папка (.minecraft)"; Type = "vanilla"; Path = Join-Path $env:APPDATA ".minecraft" })
}

# Build Dark Military WinForms UI
$bgMain   = [Drawing.Color]::FromArgb(16, 23, 19)
$bgPanel  = [Drawing.Color]::FromArgb(22, 32, 26)
$fgMain   = [Drawing.Color]::FromArgb(230, 239, 233)
$fgMuted  = [Drawing.Color]::FromArgb(143, 163, 151)
$accGreen = [Drawing.Color]::FromArgb(16, 185, 129)
$accAmber = [Drawing.Color]::FromArgb(245, 158, 11)

$form = New-Object Windows.Forms.Form
$form.Text = "Frontline — Установщик клиента и сервера (MC 1.20.1 / Forge 47.4.10)"
$form.Size = New-Object Drawing.Size(600, 560)
$form.StartPosition = "CenterScreen"
$form.FormBorderStyle = "FixedDialog"
$form.MaximizeBox = $false
$form.BackColor = $bgMain
$form.ForeColor = $fgMain
$form.Font = New-Object Drawing.Font("Segoe UI", 9.5)

$titleLbl = New-Object Windows.Forms.Label
$titleLbl.Text = "FRONTLINE // УСТАНОВЩИК"
$titleLbl.Font = New-Object Drawing.Font("Consolas", 16, [Drawing.FontStyle]::Bold)
$titleLbl.ForeColor = $accGreen
$titleLbl.Location = New-Object Drawing.Point(20, 14)
$titleLbl.Size = New-Object Drawing.Size(540, 28)
$form.Controls.Add($titleLbl)

$subLbl = New-Object Windows.Forms.Label
$subLbl.Text = "Автоопределение лаунчера, создание инстанса с иконкой, синхронизация Packwiz и настройка сервера"
$subLbl.ForeColor = $fgMuted
$subLbl.Location = New-Object Drawing.Point(22, 43)
$subLbl.Size = New-Object Drawing.Size(540, 20)
$form.Controls.Add($subLbl)

# Client Group
$grpClient = New-Object Windows.Forms.GroupBox
$grpClient.Text = " Клиент игрока "
$grpClient.ForeColor = $accAmber
$grpClient.BackColor = $bgPanel
$grpClient.Location = New-Object Drawing.Point(20, 72)
$grpClient.Size = New-Object Drawing.Size(544, 130)
$form.Controls.Add($grpClient)

$chkClient = New-Object Windows.Forms.CheckBox
$chkClient.Text = "Установить клиент Frontline (сборка + конфиги + иконка)"
$chkClient.ForeColor = $fgMain
$chkClient.Checked = $true
$chkClient.Location = New-Object Drawing.Point(14, 24)
$chkClient.Size = New-Object Drawing.Size(510, 22)
$grpClient.Controls.Add($chkClient)

$lblLauncher = New-Object Windows.Forms.Label
$lblLauncher.Text = "Лаунчер:"
$lblLauncher.ForeColor = $fgMuted
$lblLauncher.Location = New-Object Drawing.Point(14, 56)
$lblLauncher.Size = New-Object Drawing.Size(70, 20)
$grpClient.Controls.Add($lblLauncher)

$cmbLauncher = New-Object Windows.Forms.ComboBox
$cmbLauncher.DropDownStyle = "DropDownList"
$cmbLauncher.BackColor = $bgMain
$cmbLauncher.ForeColor = $fgMain
$cmbLauncher.Location = New-Object Drawing.Point(92, 53)
$cmbLauncher.Size = New-Object Drawing.Size(346, 24)
foreach ($l in $launchers) { [void]$cmbLauncher.Items.Add("$($l.Name)  [$($l.Path)]") }
$cmbLauncher.SelectedIndex = 0
$grpClient.Controls.Add($cmbLauncher)

$lblInstName = New-Object Windows.Forms.Label
$lblInstName.Text = "Название:"
$lblInstName.ForeColor = $fgMuted
$lblInstName.Location = New-Object Drawing.Point(14, 90)
$lblInstName.Size = New-Object Drawing.Size(70, 20)
$grpClient.Controls.Add($lblInstName)

$txtInstName = New-Object Windows.Forms.TextBox
$txtInstName.Text = "Frontline"
$txtInstName.BackColor = $bgMain
$txtInstName.ForeColor = $fgMain
$txtInstName.Location = New-Object Drawing.Point(92, 87)
$txtInstName.Size = New-Object Drawing.Size(210, 24)
$grpClient.Controls.Add($txtInstName)

$lblRam = New-Object Windows.Forms.Label
$lblRam.Text = "RAM (МБ):"
$lblRam.ForeColor = $fgMuted
$lblRam.Location = New-Object Drawing.Point(320, 90)
$lblRam.Size = New-Object Drawing.Size(68, 20)
$grpClient.Controls.Add($lblRam)

$numRam = New-Object Windows.Forms.NumericUpDown
$numRam.Minimum = 4096
$numRam.Maximum = 16384
$numRam.Increment = 512
$numRam.Value = 6144
$numRam.BackColor = $bgMain
$numRam.ForeColor = $fgMain
$numRam.Location = New-Object Drawing.Point(392, 87)
$numRam.Size = New-Object Drawing.Size(76, 24)
$grpClient.Controls.Add($numRam)

# Server Group
$grpServer = New-Object Windows.Forms.GroupBox
$grpServer.Text = " Выделенный сервер (опционально) "
$grpServer.ForeColor = $accAmber
$grpServer.BackColor = $bgPanel
$grpServer.Location = New-Object Drawing.Point(20, 212)
$grpServer.Size = New-Object Drawing.Size(544, 114)
$form.Controls.Add($grpServer)

$chkServer = New-Object Windows.Forms.CheckBox
$chkServer.Text = "Установить выделенный Forge сервер 1.20.1-47.4.10"
$chkServer.ForeColor = $fgMain
$chkServer.Checked = $false
$chkServer.Location = New-Object Drawing.Point(14, 24)
$chkServer.Size = New-Object Drawing.Size(510, 22)
$grpServer.Controls.Add($chkServer)

$txtSrvDir = New-Object Windows.Forms.TextBox
$txtSrvDir.Text = "C:\servers\frontline"
$txtSrvDir.BackColor = $bgMain
$txtSrvDir.ForeColor = $fgMain
$txtSrvDir.Location = New-Object Drawing.Point(14, 54)
$txtSrvDir.Size = New-Object Drawing.Size(424, 24)
$grpServer.Controls.Add($txtSrvDir)

$btnBrowseSrv = New-Object Windows.Forms.Button
$btnBrowseSrv.Text = "Обзор..."
$btnBrowseSrv.FlatStyle = "Flat"
$btnBrowseSrv.BackColor = [Drawing.Color]::FromArgb(35, 52, 43)
$btnBrowseSrv.ForeColor = $fgMain
$btnBrowseSrv.Location = New-Object Drawing.Point(446, 52)
$btnBrowseSrv.Size = New-Object Drawing.Size(84, 27)
$btnBrowseSrv.Add_Click({
    $fbd = New-Object Windows.Forms.FolderBrowserDialog
    $fbd.SelectedPath = $txtSrvDir.Text
    if ($fbd.ShowDialog() -eq "OK") { $txtSrvDir.Text = $fbd.SelectedPath }
})
$grpServer.Controls.Add($btnBrowseSrv)

$chkMap = New-Object Windows.Forms.CheckBox
$chkMap.Text = "Распаковать Mattupolis в world\ (если архив лежит рядом с установщиком)"
$chkMap.ForeColor = $fgMuted
$chkMap.Checked = $true
$chkMap.Location = New-Object Drawing.Point(14, 84)
$chkMap.Size = New-Object Drawing.Size(516, 22)
$grpServer.Controls.Add($chkMap)

# Log box
$txtLog = New-Object Windows.Forms.TextBox
$txtLog.Multiline = $true
$txtLog.ScrollBars = "Vertical"
$txtLog.ReadOnly = $true
$txtLog.BackColor = [Drawing.Color]::FromArgb(10, 14, 12)
$txtLog.ForeColor = [Drawing.Color]::FromArgb(190, 220, 200)
$txtLog.Font = New-Object Drawing.Font("Consolas", 8.5)
$txtLog.Location = New-Object Drawing.Point(20, 336)
$txtLog.Size = New-Object Drawing.Size(544, 130)
$form.Controls.Add($txtLog)

# Install Button
$btnGo = New-Object Windows.Forms.Button
$btnGo.Text = "УСТАНОВИТЬ"
$btnGo.FlatStyle = "Flat"
$btnGo.Font = New-Object Drawing.Font("Consolas", 11, [Drawing.FontStyle]::Bold)
$btnGo.BackColor = $accGreen
$btnGo.ForeColor = [Drawing.Color]::FromArgb(10, 14, 12)
$btnGo.Location = New-Object Drawing.Point(20, 476)
$btnGo.Size = New-Object Drawing.Size(544, 34)
$form.Controls.Add($btnGo)

function Log([string]$msg) {
    $txtLog.AppendText("[$((Get-Date).ToString('HH:mm:ss'))] $msg`r`n")
    [Windows.Forms.Application]::DoEvents()
}

function Ensure-File([string]$dst, [string]$url, [string]$localFallback) {
    if (Test-Path -LiteralPath $dst) { return }
    if ($localFallback -and (Test-Path -LiteralPath $localFallback)) {
        Copy-Item -LiteralPath $localFallback -Destination $dst -Force
        return
    }
    Invoke-WebRequest -Uri $url -OutFile $dst
}

$btnGo.Add_Click({
    if (-not $chkClient.Checked -and -not $chkServer.Checked) {
        [Windows.Forms.MessageBox]::Show("Отметь хотя бы один вариант: клиент или сервер.", "Frontline")
        return
    }
    $btnGo.Enabled = $false
    try {
        # Check Java 17
        $javaCmd = Get-Command "java" -ErrorAction SilentlyContinue
        if (-not $javaCmd) {
            Log "[ОШИБКА] Java не найдена! Установи Eclipse Temurin Java 17: https://adoptium.net/temurin/releases/?version=17"
            [Windows.Forms.MessageBox]::Show("Java 17 не найдена в PATH! Установи Eclipse Temurin Java 17 (x64).", "Frontline")
            return
        }
        Log "[OK] Java найдена: $($javaCmd.Source)"

        # Install Client
        if ($chkClient.Checked) {
            $sel = $launchers[$cmbLauncher.SelectedIndex]
            $instName = $txtInstName.Text.Trim()
            if (-not $instName) { $instName = "Frontline" }
            $ram = [int]$numRam.Value

            if ($sel.Type -eq "prism") {
                $instDir = Join-Path $sel.Path $instName
                $mcDir   = Join-Path $instDir ".minecraft"
                New-Item -ItemType Directory -Force -Path $mcDir | Out-Null
                # Save icon
                $iconDir = Join-Path (Split-Path -Parent $sel.Path) "icons"
                New-Item -ItemType Directory -Force -Path $iconDir | Out-Null
                $iconFile = Join-Path $iconDir "frontline.png"
                Ensure-File $iconFile $ICON_URL (Join-Path $SCRIPT_DIR "server-assets\frontline-icon.png")
                # Also write instance.cfg & mmc-pack.json
                $cfgLines = @(
                    "InstanceType=OneSix"
                    "name=$instName"
                    "iconKey=frontline"
                    "OverrideMemory=true"
                    "MinMemAlloc=4096"
                    "MaxMemAlloc=$ram"
                    "OverrideCommands=true"
                    "PreLaunchCommand=`"`$INST_JAVA`" -jar packwiz-installer-bootstrap.jar -g $PACK_URL"
                    "notes=Frontline (MC $MC_VER / Forge $FORGE_VER)"
                )
                [IO.File]::WriteAllText((Join-Path $instDir "instance.cfg"), ($cfgLines -join "`n") + "`n", $utf8NoBom)
                $mmc = @"
{
  "components": [
    { "cachedName": "LWJGL 3", "cachedVersion": "3.3.1", "dependencyOnly": true, "uid": "org.lwjgl3", "version": "3.3.1" },
    { "cachedName": "Minecraft", "cachedRequires": [{"equals": "3.3.1", "uid": "org.lwjgl3"}], "cachedVersion": "$MC_VER", "important": true, "uid": "net.minecraft", "version": "$MC_VER" },
    { "cachedName": "Forge", "cachedRequires": [{"equals": "$MC_VER", "uid": "net.minecraft"}], "cachedVersion": "$FORGE_VER", "uid": "net.minecraftforge", "version": "$FORGE_VER" }
  ],
  "formatVersion": 1
}
"@
                [IO.File]::WriteAllText((Join-Path $instDir "mmc-pack.json"), $mmc, $utf8NoBom)
                $syncDir = $mcDir
                Log "[OK] Создан инстанс '$instName' с иконкой в $($sel.Name)!"
            } elseif ($sel.Type -eq "vanilla") {
                $syncDir = $sel.Path
                New-Item -ItemType Directory -Force -Path $syncDir | Out-Null
                Ensure-File (Join-Path $syncDir "frontline-icon.png") $ICON_URL (Join-Path $SCRIPT_DIR "server-assets\frontline-icon.png")
                Log "[OK] Папка .minecraft подготовлена. После синхронизации выбери профиль Forge $MC_VER-$FORGE_VER."
            } else {
                $syncDir = Join-Path $sel.Path $instName
                New-Item -ItemType Directory -Force -Path $syncDir | Out-Null
                Ensure-File (Join-Path $syncDir "icon.png") $ICON_URL (Join-Path $SCRIPT_DIR "server-assets\frontline-icon.png")
                Log "[OK] Создана папка '$instName' в $($sel.Name). (Укажи в лаунчере Forge $MC_VER-$FORGE_VER)"
            }

            $boot = Join-Path $syncDir "packwiz-installer-bootstrap.jar"
            Log "Скачиваю packwiz-installer-bootstrap.jar..."
            Ensure-File $boot $BOOTSTRAP_URL $null
            Log "Синхронизирую клиентскую сборку Frontline (может занять 1–3 мин)..."
            Push-Location -LiteralPath $syncDir
            & java -jar $boot -g $PACK_URL
            Pop-Location
            if ($LASTEXITCODE -ne 0) {
                Log "[ОШИБКА] Ошибка packwiz (код $LASTEXITCODE). Проверь интернет."
            } else {
                Log "[OK] Клиент Frontline готов!"
            }
        }

        # Install Server
        if ($chkServer.Checked) {
            $srv = $txtSrvDir.Text.Trim()
            New-Item -ItemType Directory -Force -Path $srv | Out-Null
            Log "Готовлю сервер в: $srv"

            # Copy helper scripts from repo if present
            foreach ($s in @("setup-server.bat","start-server.bat","backup-world.bat")) {
                $src = Join-Path $SCRIPT_DIR $s
                if (Test-Path -LiteralPath $src) {
                    Copy-Item -LiteralPath $src -Destination (Join-Path $srv $s) -Force
                } else {
                    Invoke-WebRequest -Uri "https://raw.githubusercontent.com/Mikhailtops/frontline-modpack/main/$s" -OutFile (Join-Path $srv $s)
                }
            }

            # Optional Mattupolis extraction
            if ($chkMap.Checked) {
                $zip = Get-ChildItem -LiteralPath $SCRIPT_DIR -Filter "Mattupolis*.zip" -ErrorAction SilentlyContinue | Select-Object -First 1
                $worldDir = Join-Path $srv "world"
                if ($zip -and -not (Test-Path -LiteralPath (Join-Path $worldDir "level.dat"))) {
                    Log "Распаковываю $($zip.Name) в world\ (30–60 сек)..."
                    $tmp = Join-Path $srv "_mattupolis_tmp"
                    if (Test-Path $tmp) { Remove-Item $tmp -Recurse -Force }
                    [IO.Compression.ZipFile]::ExtractToDirectory($zip.FullName, $tmp)
                    $inner = Get-ChildItem -LiteralPath $tmp -Directory | Where-Object { Test-Path (Join-Path $_.FullName "level.dat") } | Select-Object -First 1
                    if ($inner) {
                        New-Item -ItemType Directory -Force -Path $worldDir | Out-Null
                        Get-ChildItem -LiteralPath $inner.FullName -Force | Move-Item -Destination $worldDir -Force
                        Log "[OK] Карта Mattupolis установлена в world\!"
                    }
                    Remove-Item $tmp -Recurse -Force -ErrorAction SilentlyContinue
                } elseif (Test-Path -LiteralPath (Join-Path $worldDir "level.dat")) {
                    Log "[SKIP] Папка world\ уже содержит карту."
                } else {
                    Log "[INFO] Архив Mattupolis*.zip рядом не найден — пропуск."
                }
            }

            # Forge + packwiz sync + configs
            $boot = Join-Path $srv "packwiz-installer-bootstrap.jar"
            Ensure-File $boot $BOOTSTRAP_URL $null
            $forgeLib = Join-Path $srv "libraries\net\minecraftforge\forge\$MC_VER-$FORGE_VER"
            if (-not (Test-Path -LiteralPath $forgeLib)) {
                $instJar = Join-Path $srv "forge-$MC_VER-$FORGE_VER-installer.jar"
                Log "Скачиваю и устанавливаю Forge $MC_VER-$FORGE_VER (1–3 мин)..."
                Ensure-File $instJar $FORGE_URL $null
                Push-Location -LiteralPath $srv
                & java -jar $instJar --installServer
                Pop-Location
            }
            Log "Синхронизирую серверную сборку (packwiz -s server)..."
            Push-Location -LiteralPath $srv
            & java -jar $boot -g -s server $PACK_URL
            Pop-Location
            [IO.File]::WriteAllText((Join-Path $srv "eula.txt"), "# Auto-accepted by Frontline-Setup`neula=true`n", $utf8NoBom)
            if (-not (Test-Path -LiteralPath (Join-Path $srv "user_jvm_args.txt"))) {
                [IO.File]::WriteAllText((Join-Path $srv "user_jvm_args.txt"), "-Xms6G`n-Xmx8G`n-XX:+UseG1GC`n-XX:MaxGCPauseMillis=200`n", $utf8NoBom)
            }
            if (-not (Test-Path -LiteralPath (Join-Path $srv "server.properties"))) {
                [IO.File]::WriteAllText((Join-Path $srv "server.properties"), "online-mode=false`nserver-port=25565`npvp=true`ndifficulty=normal`nview-distance=10`nsimulation-distance=8`nmax-players=6`nmotd=Frontline - 3 Factions`n", $utf8NoBom)
            }
            Log "[OK] Сервер готов! Для запуска открой $srv\start-server.bat"
        }

        Log "=== УСТАНОВКА ЗАВЕРШЕНА ==="
        [Windows.Forms.MessageBox]::Show("Установка завершена! Подробности в логе окна.", "Frontline")
    } catch {
        Log "[ОШИБКА] $($_.Exception.Message)"
        [Windows.Forms.MessageBox]::Show("Ошибка: $($_.Exception.Message)", "Frontline")
    } finally {
        $btnGo.Enabled = $true
    }
})

[void]$form.ShowDialog()
