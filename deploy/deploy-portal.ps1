# 部署成员 C Portal（静态前端 + 业务 API/SSE）到阿里云服务器并绑定 https://water.logic-yjb.top/
# 用法（在仓库根目录）：
#   powershell -ExecutionPolicy Bypass -File .\deploy\deploy-portal.ps1
# 说明：
#   - 弹窗输入服务器 root SSH 密码，仅本次使用，不保存、不打印；
#   - 从服务器 /root/emqx-credentials.txt 解析并验证 water-app MQTT 密码（不打印密码）；
#   - 本地编译主工程 Java、打包前端 dist，与依赖 JAR 一起上传到 /opt/water-portal-upload；
#   - 服务器上以 systemd 服务 water-portal 运行于 127.0.0.1:18080（数据存 /opt/water-portal/data）；
#   - 自动申请 water.logic-yjb.top 的 Let's Encrypt 证书并配置 nginx 443 + Basic Auth；
#   - 要求 water.logic-yjb.top 的 A 记录已指向 121.199.68.192（阿里云 DNS：主机记录 water）。

[CmdletBinding()]
param(
    [string]$Server = "121.199.68.192",
    [string]$User = "root",
    [string]$HostKey = "SHA256:lMeRitAxPU/6VAFodjt2QpOXdKgJxOibx3jXf0WPs3g",
    [string]$Domain = "water.logic-yjb.top"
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
    $form.Text = "部署 Portal 到 $Server"
    $form.Size = New-Object System.Drawing.Size(440, 180)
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
    $box.Width = 395
    $box.Location = New-Object System.Drawing.Point(16, 48)

    $ok = New-Object System.Windows.Forms.Button
    $ok.Text = "确定"
    $ok.DialogResult = [System.Windows.Forms.DialogResult]::OK
    $ok.Location = New-Object System.Drawing.Point(242, 92)

    $cancel = New-Object System.Windows.Forms.Button
    $cancel.Text = "取消"
    $cancel.DialogResult = [System.Windows.Forms.DialogResult]::Cancel
    $cancel.Location = New-Object System.Drawing.Point(328, 92)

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

function Format-SystemdEnvValue {
    param([string]$Value)
    if ($Value -match '[\r\n]') { throw "环境变量值包含换行，无法写入 .env" }
    if ($Value -match '^[A-Za-z0-9_@%+=:,./!?*#~^&\[\]{}-]+$') { return $Value }
    $escaped = $Value.Replace('\', '\\').Replace('"', '\"')
    return '"' + $escaped + '"'
}

$plink = Find-Tool "plink.exe" @("G:\PuTTY\plink.exe", "C:\Program Files\PuTTY\plink.exe")
$pscp = Find-Tool "pscp.exe" @("G:\PuTTY\pscp.exe", "C:\Program Files\PuTTY\pscp.exe")
$python = Find-Tool "python.exe" @("G:\Python38\python.exe")
$javac = Find-Tool "javac.exe"
$m2 = Join-Path $env:USERPROFILE ".m2\repository"

$jars = @(
    "$m2\com\fasterxml\jackson\core\jackson-databind\2.17.2\jackson-databind-2.17.2.jar",
    "$m2\com\fasterxml\jackson\core\jackson-core\2.17.2\jackson-core-2.17.2.jar",
    "$m2\com\fasterxml\jackson\core\jackson-annotations\2.17.2\jackson-annotations-2.17.2.jar",
    "$m2\com\fasterxml\jackson\datatype\jackson-datatype-jsr310\2.17.2\jackson-datatype-jsr310-2.17.2.jar",
    "$m2\org\eclipse\paho\org.eclipse.paho.client.mqttv3\1.2.5\org.eclipse.paho.client.mqttv3-1.2.5.jar",
    "$m2\com\mysql\mysql-connector-j\8.4.0\mysql-connector-j-8.4.0.jar",
    "$m2\com\google\protobuf\protobuf-java\3.25.1\protobuf-java-3.25.1.jar"
)
foreach ($j in $jars) {
    if (-not (Test-Path $j)) {
        throw "缺少依赖 JAR：$j （请先执行 mvn dependency:resolve 或从已有构建缓存补齐）"
    }
}

$tmpDir = Join-Path ([IO.Path]::GetTempPath()) ("water-portal-deploy-" + [Guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $tmpDir | Out-Null
$pwFile = Join-Path $tmpDir "ssh-password.txt"

try {
    Write-Host "=== 1) 检查域名解析 ===" -ForegroundColor Cyan
    $dohRaw = & curl.exe -s --noproxy "*" -m 10 "https://dns.alidns.com/resolve?name=$Domain&type=A"
    $dnsOk = $false
    try {
        $doh = $dohRaw | ConvertFrom-Json
        if ($doh.Answer | Where-Object { $_.data -eq $Server }) { $dnsOk = $true }
    } catch { }
    if (-not $dnsOk) {
        throw "域名 $Domain 尚未解析到 $Server。请先在阿里云 DNS 控制台为 logic-yjb.top 添加记录：类型 A、主机记录 water、记录值 $Server、TTL 600；生效后重新运行本脚本。"
    }
    Write-Host "DNS 已就绪：$Domain -> $Server" -ForegroundColor Green

    Write-Host "=== 2) 输入服务器 SSH 密码并读取 MQTT 凭据 ===" -ForegroundColor Cyan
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

    $hostInfo = Invoke-Plink -Command "hostname && java -version 2>&1 | head -1 && nginx -v 2>&1" -Capture
    Write-Host $hostInfo

    $credText = Invoke-Plink -Command "cat /root/emqx-credentials.txt" -Capture
    $credFile = Join-Path $tmpDir "emqx-credentials.txt"
    [IO.File]::WriteAllText($credFile, $credText, $utf8)
    $credText = $null

    $parseOut = & $python (Join-Path $repo "deploy\tools\parse_emqx_creds.py") $credFile
    if ($LASTEXITCODE -ne 0) { throw "解析凭据文件失败" }
    $parsed = $parseOut | ConvertFrom-Json

    $checker = Join-Path $repo "deploy\tools\mqtt_check_login.py"
    $appPass = $null
    foreach ($candidate in @($parsed.app)) {
        if ([string]::IsNullOrWhiteSpace([string]$candidate)) { continue }
        $candidateFile = Join-Path $tmpDir "mqtt-candidate.txt"
        [IO.File]::WriteAllText($candidateFile, [string]$candidate, $utf8)
        & $python $checker $Server 1883 "water-app" $candidateFile 2>$null | Out-Null
        $ok = ($LASTEXITCODE -eq 0)
        Remove-Item $candidateFile -Force -ErrorAction SilentlyContinue
        if ($ok) { $appPass = [string]$candidate; break }
    }
    if (-not $appPass) {
        throw "无法从 /root/emqx-credentials.txt 解析并验证 water-app 密码"
    }
    Write-Host "MQTT 凭据已验证：water-app 登录成功（密码不显示）" -ForegroundColor Green

    Write-Host "=== 3) 本地编译主工程并组装上传包 ===" -ForegroundColor Cyan
    $stage = Join-Path $tmpDir "upload"
    $classesDir = Join-Path $stage "app\classes"
    $libDir = Join-Path $stage "app\lib"
    $distDir = Join-Path $stage "app\dist"
    $seedDir = Join-Path $stage "seed-data"
    New-Item -ItemType Directory -Force -Path $classesDir, $libDir, $seedDir | Out-Null

    $sources = Get-ChildItem -Path (Join-Path $repo "src\main\java") -Recurse -Filter "*.java" | ForEach-Object { $_.FullName }
    Write-Host "编译 $($sources.Count) 个 Java 源文件..."
    & $javac --release 17 -encoding UTF-8 -cp ($jars -join ";") -d $classesDir $sources
    if ($LASTEXITCODE -ne 0) { throw "javac 编译失败，退出码 $LASTEXITCODE" }
    foreach ($j in $jars) {
        Copy-Item $j (Join-Path $libDir (Split-Path -Leaf $j)) -Force
    }

    $frontendDir = Join-Path $repo "frontend"
    $distIndex = Join-Path $frontendDir "dist\index.html"
    if (-not (Test-Path $distIndex)) {
        Write-Host "未找到前端构建产物，正在执行 npm install && npm run build..."
        Push-Location $frontendDir
        try {
            if (-not (Test-Path (Join-Path $frontendDir "node_modules"))) {
                & npm install
                if ($LASTEXITCODE -ne 0) { throw "npm install 失败，退出码 $LASTEXITCODE" }
            }
            & npm run build
            if ($LASTEXITCODE -ne 0) { throw "npm run build 失败，退出码 $LASTEXITCODE" }
        } finally { Pop-Location }
    }
    Copy-Item (Join-Path $frontendDir "dist") $distDir -Recurse -Force

    $dataDir = Join-Path $repo "data"
    if (Test-Path (Join-Path $dataDir "records.jsonl")) {
        Copy-Item (Join-Path $dataDir "*") $seedDir -Recurse -Force
        Write-Host "已准备初始历史数据（仅在服务器首次部署时导入）" -ForegroundColor Yellow
    }

    $envLines = @(
        "WATER_BIND_HOST=127.0.0.1",
        "WATER_PORT=18080",
        "WATER_STATIC_ROOT=/opt/water-portal/app/dist",
        "WATER_DATA_DIR=/opt/water-portal/data",
        "STATION_INTERVAL_SECONDS=10",
        "MQTT_ENABLED=true",
        "MQTT_BROKER=tcp://127.0.0.1:1883",
        "MQTT_CLIENT_ID=app-water-portal-server",
        "MQTT_APP_USER=water-app",
        "MQTT_APP_PASS=$(Format-SystemdEnvValue $appPass)",
        "WATER_DB_ENABLED=true",
        "WATER_DB_URL=jdbc:mysql://127.0.0.1:3306/water?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true&rewriteBatchedStatements=true",
        "WATER_DB_USER=waterapp"
    )
    $envFile = Join-Path $tmpDir "portal.env"
    [IO.File]::WriteAllLines($envFile, $envLines, $utf8)

    Write-Host "=== 4) 上传部署包 ===" -ForegroundColor Cyan
    Invoke-Plink -Command "rm -rf /opt/water-portal-upload && mkdir -p /opt/water-portal-upload"
    & $pscp -batch -hostkey $HostKey -pwfile $pwFile -q -r (Join-Path $stage "app") "${User}@${Server}:/opt/water-portal-upload"
    if ($LASTEXITCODE -ne 0) { throw "上传 app 失败" }
    if (Test-Path (Join-Path $seedDir "records.jsonl")) {
        & $pscp -batch -hostkey $HostKey -pwfile $pwFile -q -r $seedDir "${User}@${Server}:/opt/water-portal-upload"
        if ($LASTEXITCODE -ne 0) { throw "上传 seed-data 失败" }
    }
    Send-File $envFile "/opt/water-portal-upload/portal.env"
    Send-File (Join-Path $repo "deploy\portal\water-portal.service") "/opt/water-portal-upload/water-portal.service"
    Send-File (Join-Path $repo "deploy\portal\nginx-water-portal.conf") "/opt/water-portal-upload/nginx-water-portal.conf"

    Write-Host "=== 5) 服务器安装、启动并配置 HTTPS ===" -ForegroundColor Cyan
    $remoteScript = [IO.File]::ReadAllText((Join-Path $repo "deploy\portal\deploy-portal-remote.sh"), [Text.Encoding]::UTF8).Replace("`r`n", "`n")
    $remoteB64 = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($remoteScript))
    Invoke-Plink -Command "echo $remoteB64 | base64 -d > /tmp/water-portal-install.sh && bash /tmp/water-portal-install.sh"

    Write-Host "=== 6) 公网入口探测 ===" -ForegroundColor Cyan
    $code = & curl.exe -k -s --noproxy "*" -o NUL -w "%{http_code}" --max-time 10 --resolve "${Domain}:443:${Server}" "https://$Domain/" 2>$null
    Write-Host "https://$Domain/ -> HTTP $code（401 表示 nginx + Basic Auth 已生效；200 表示关闭了认证）"

    Write-Host ""
    Write-Host "部署完成。" -ForegroundColor Green
    Write-Host "  访问地址  ：https://$Domain/"
    Write-Host "  Basic Auth：用户名 water，密码见服务器 /root/emqx-dashboard-web.txt"
    Write-Host "  服务器服务：systemctl status water-portal（127.0.0.1:18080）"
    Write-Host "  数据目录  ：/opt/water-portal/data"
}
finally {
    if (Test-Path $tmpDir) {
        Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
    }
}
