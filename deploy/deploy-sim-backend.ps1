# 部署独立水质模拟后台到阿里云服务器，并把本机 Portal 切换为直连 EMQX。
# 用法（在仓库根目录）：
#   powershell -ExecutionPolicy Bypass -File .\deploy\deploy-sim-backend.ps1
# 说明：
#   - 会弹出密码框，仅本次使用，不写入文件/日志；
#   - 从服务器 /root/emqx-credentials.txt 读取并验证 MQTT 凭据（不打印密码）；
#   - 上传 sim-backend 到 /opt/water-sim，构建并启动 Docker；
#   - 配置 nginx :8445 反代（若证书与 .htpasswd-water 存在）；
#   - 停用旧水质监测看板（Node-RED 容器与 8443 nginx 站点）；
#   - 写本机 config/app.properties（已被 .gitignore 忽略），开启直连 EMQX。

[CmdletBinding()]
param(
    [string]$Server = "121.199.68.192",
    [string]$User = "root",
    [string]$HostKey = "SHA256:lMeRitAxPU/6VAFodjt2QpOXdKgJxOibx3jXf0WPs3g"
)

$ErrorActionPreference = "Stop"
try {
    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
    $OutputEncoding = [System.Text.Encoding]::UTF8
} catch { }
$repo = Split-Path -Parent $PSScriptRoot
$utf8 = New-Object System.Text.UTF8Encoding($false)

function Find-Tool {
    param([string]$Name, [string[]]$Fallbacks = @())
    $cmd = Get-Command $Name -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    foreach ($path in $Fallbacks) {
        if (Test-Path $path) { return $path }
    }
    throw "找不到工具：$Name"
}

function Read-SshPassword {
    Add-Type -AssemblyName System.Windows.Forms
    Add-Type -AssemblyName System.Drawing
    $form = New-Object System.Windows.Forms.Form
    $form.Text = "部署 water-sim 到 $Server"
    $form.Size = New-Object System.Drawing.Size(430, 175)
    $form.StartPosition = [System.Windows.Forms.FormStartPosition]::CenterScreen
    $form.TopMost = $true
    $form.FormBorderStyle = [System.Windows.Forms.FormBorderStyle]::FixedDialog
    $form.MaximizeBox = $false

    $label = New-Object System.Windows.Forms.Label
    $label.Text = "请输入服务器 root SSH 密码（仅用于本次部署，不会保存）："
    $label.AutoSize = $true
    $label.Location = New-Object System.Drawing.Point(16, 18)

    $box = New-Object System.Windows.Forms.TextBox
    $box.PasswordChar = '*'
    $box.Width = 385
    $box.Location = New-Object System.Drawing.Point(16, 48)

    $ok = New-Object System.Windows.Forms.Button
    $ok.Text = "确定"
    $ok.DialogResult = [System.Windows.Forms.DialogResult]::OK
    $ok.Location = New-Object System.Drawing.Point(232, 90)

    $cancel = New-Object System.Windows.Forms.Button
    $cancel.Text = "取消"
    $cancel.DialogResult = [System.Windows.Forms.DialogResult]::Cancel
    $cancel.Location = New-Object System.Drawing.Point(318, 90)

    $form.Controls.AddRange(@($label, $box, $ok, $cancel))
    $form.AcceptButton = $ok
    $form.CancelButton = $cancel
    $result = $form.ShowDialog()
    $value = $box.Text
    $form.Dispose()
    if ($result -ne [System.Windows.Forms.DialogResult]::OK -or [string]::IsNullOrEmpty($value)) {
        throw "已取消部署或未输入密码"
    }
    return $value
}

$plink = Find-Tool "plink.exe" @("G:\PuTTY\plink.exe", "C:\Program Files\PuTTY\plink.exe")
$pscp = Find-Tool "pscp.exe" @("G:\PuTTY\pscp.exe", "C:\Program Files\PuTTY\pscp.exe")
$python = Find-Tool "python.exe" @("G:\Python38\python.exe")

$tmpDir = Join-Path ([IO.Path]::GetTempPath()) ("water-sim-deploy-" + [Guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $tmpDir | Out-Null
$pwFile = Join-Path $tmpDir "ssh-password.txt"

try {
    Write-Host "=== 1) 输入服务器 SSH 密码 ===" -ForegroundColor Cyan
    $sshPass = Read-SshPassword
    [IO.File]::WriteAllText($pwFile, $sshPass, $utf8)
    $sshPass = $null

    function Invoke-Plink {
        param([string]$Command, [switch]$Capture)
        $argsLine = @("-batch", "-hostkey", $HostKey, "-pwfile", $pwFile,
                      "-l", $User, $Server, $Command)
        if ($Capture) {
            $out = & $plink @argsLine 2>&1
            if ($LASTEXITCODE -ne 0) {
                throw "SSH 命令失败（退出码 $LASTEXITCODE）：$($out -join "`n")"
            }
            return ($out -join "`n")
        } else {
            & $plink @argsLine
            if ($LASTEXITCODE -ne 0) {
                throw "SSH 命令失败（退出码 $LASTEXITCODE）"
            }
        }
    }

    function Send-File {
        param([string]$LocalPath, [string]$RemotePath)
        & $pscp -batch -hostkey $HostKey -pwfile $pwFile -q $LocalPath "${User}@${Server}:${RemotePath}"
        if ($LASTEXITCODE -ne 0) {
            throw "上传失败：$LocalPath -> $RemotePath"
        }
    }

    Write-Host "=== 2) 测试 SSH 与读取 MQTT 凭据 ===" -ForegroundColor Cyan
    $hostInfo = Invoke-Plink -Command "hostname && docker --version" -Capture
    Write-Host $hostInfo

    $credText = Invoke-Plink -Command "cat /root/emqx-credentials.txt" -Capture
    $credFile = Join-Path $tmpDir "emqx-credentials.txt"
    [IO.File]::WriteAllText($credFile, $credText, $utf8)
    $credText = $null

    $parseOut = & $python (Join-Path $repo "deploy\tools\parse_emqx_creds.py") $credFile
    if ($LASTEXITCODE -ne 0) { throw "解析凭据文件失败" }
    $parsed = $parseOut | ConvertFrom-Json

    function Find-MqttPassword {
        param([string]$MqttUser, $Candidates)
        $checker = Join-Path $repo "deploy\tools\mqtt_check_login.py"
        foreach ($candidate in @($Candidates)) {
            if ([string]::IsNullOrWhiteSpace([string]$candidate)) { continue }
            $candidateFile = Join-Path $tmpDir "mqtt-candidate.txt"
            [IO.File]::WriteAllText($candidateFile, [string]$candidate, $utf8)
            & $python $checker $Server 1883 $MqttUser $candidateFile 2>$null | Out-Null
            $ok = ($LASTEXITCODE -eq 0)
            Remove-Item $candidateFile -Force -ErrorAction SilentlyContinue
            if ($ok) { return [string]$candidate }
        }
        return $null
    }

    $simPass = Find-MqttPassword "water-sim" $parsed.sim
    $appPass = Find-MqttPassword "water-app" $parsed.app
    if (-not $simPass -or -not $appPass) {
        throw "无法从 /root/emqx-credentials.txt 解析并验证 water-sim / water-app 密码"
    }
    Write-Host "MQTT 凭据已验证：water-sim / water-app 均登录成功（密码不显示）" -ForegroundColor Green

    Write-Host "=== 3) 上传 sim-backend ===" -ForegroundColor Cyan
    Invoke-Plink -Command "rm -rf /opt/water-sim-upload /opt/water-sim.new /tmp/water-sim-install.sh && mkdir -p /opt/water-sim-upload"
    & $pscp -batch -hostkey $HostKey -pwfile $pwFile -q -r (Join-Path $repo "sim-backend") "${User}@${Server}:/opt/water-sim-upload"
    if ($LASTEXITCODE -ne 0) { throw "上传 sim-backend 目录失败" }
    Invoke-Plink -Command "rm -rf /opt/water-sim.new && mv /opt/water-sim-upload/sim-backend /opt/water-sim.new && rm -rf /opt/water-sim.new/target /opt/water-sim-upload"

    $dotEnvValue = if ($simPass -match '^[A-Za-z0-9_@%+=:,./!?*#-]+$') {
        $simPass
    } else {
        "'" + $simPass.Replace("'", "\'") + "'"
    }
    $envFile = Join-Path $tmpDir "water-sim.env"
    [IO.File]::WriteAllText($envFile, "MQTT_SIM_PASS=$dotEnvValue`n", $utf8)
    Send-File $envFile "/opt/water-sim.new/.env"
    $remoteScriptLocal = Join-Path $tmpDir "water-sim-install.sh"
    $remoteText = [IO.File]::ReadAllText((Join-Path $repo "deploy\deploy-sim-backend-remote.sh"), [Text.Encoding]::UTF8).Replace("`r`n", "`n").Replace("`r", "`n")
    [IO.File]::WriteAllText($remoteScriptLocal, $remoteText, $utf8)
    Send-File $remoteScriptLocal "/tmp/water-sim-install.sh"

    Write-Host "=== 4) 服务器安装、启动 Docker、nginx 与停用旧看板 ===" -ForegroundColor Cyan
    Invoke-Plink -Command "chmod 600 /opt/water-sim.new/.env && bash /tmp/water-sim-install.sh"

    Write-Host "=== 5) 更新本机 config/app.properties（直连 EMQX） ===" -ForegroundColor Cyan
    $configDir = Join-Path $repo "config"
    if (-not (Test-Path $configDir)) { New-Item -ItemType Directory -Path $configDir | Out-Null }
    $configFile = Join-Path $configDir "app.properties"

    $props = [ordered]@{}
    if (Test-Path $configFile) {
        foreach ($line in Get-Content $configFile -Encoding UTF8) {
            if ($line -match '^\s*#' -or $line -notmatch '=') { continue }
            $idx = $line.IndexOf('=')
            $k = $line.Substring(0, $idx).Trim()
            $v = $line.Substring($idx + 1).Trim()
            if ($k) { $props[$k] = $v }
        }
    }
    $defaults = [ordered]@{
        "portal.bindHost" = "127.0.0.1"
        "portal.port" = "8080"
        "portal.staticRoot" = "frontend/dist"
        "data.dir" = "data"
        "station.intervalSeconds" = "10"
        "mqtt.enabled" = "false"
        "mqtt.broker" = "tcp://${Server}:1883"
        "mqtt.clientId" = "app-water-portal"
        "mqtt.app.username" = "water-app"
        "mqtt.app.password" = ""
    }
    foreach ($key in $defaults.Keys) {
        if (-not $props.Contains($key) -or [string]::IsNullOrWhiteSpace([string]$props[$key])) {
            $props[$key] = $defaults[$key]
        }
    }
    $props["mqtt.enabled"] = "true"
    $props["mqtt.broker"] = "tcp://${Server}:1883"
    $props["mqtt.app.username"] = "water-app"
    $props["mqtt.app.password"] = $appPass

    $lines = @("# 由 deploy/deploy-sim-backend.ps1 更新；本文件含密码，已被 .gitignore 忽略，请勿提交")
    $lines += $props.GetEnumerator() | ForEach-Object { "$($_.Key)=$($_.Value)" }
    [IO.File]::WriteAllLines($configFile, $lines, $utf8)
    Write-Host "已写入：$configFile（mqtt.enabled=true，broker=tcp://${Server}:1883）" -ForegroundColor Green

    Write-Host "=== 6) 本机验证 ===" -ForegroundColor Cyan
    $code = & curl.exe -k -s -o NUL -w "%{http_code}" --max-time 8 "https://logic-yjb.top:8445/" 2>$null
    Write-Host "模拟后台 HTTPS 入口 https://logic-yjb.top:8445/ -> HTTP $code（401/200 表示已可达；000 需在阿里云防火墙放行 TCP 8445）"

    Write-Host ""
    Write-Host "部署完成。" -ForegroundColor Green
    Write-Host "  - 模拟后台容器：water-sim-backend（:8090，经 nginx :8445 Basic Auth 对外）"
    Write-Host "  - 旧水质监测看板：Node-RED 容器已停止、nginx :8443 站点已下线"
    Write-Host "  - 本机 Portal：config/app.properties 已开启直连 EMQX，直接运行 .\start-portal.ps1"
    Write-Host "  - 模拟后台后台上报：https://logic-yjb.top:8445/（Basic Auth 用户 water）"
}
finally {
    if (Test-Path $tmpDir) {
        Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
    }
}
