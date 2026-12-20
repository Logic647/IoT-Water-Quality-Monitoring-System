# 一键编译并启动 物联网水质监测系统 Web 版（无需全局安装 Maven）
# 用法：powershell -ExecutionPolicy Bypass -File .\start-web.ps1
param(
    [int]$Port = 8080,
    [string]$DataDir = "data",
    [switch]$OpenBrowser
)

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $Root

$M2 = Join-Path $env:USERPROFILE ".m2\repository"
$Jars = @(
    "$M2\com\fasterxml\jackson\core\jackson-annotations\2.17.2\jackson-annotations-2.17.2.jar",
    "$M2\com\fasterxml\jackson\core\jackson-core\2.17.2\jackson-core-2.17.2.jar",
    "$M2\com\fasterxml\jackson\core\jackson-databind\2.17.2\jackson-databind-2.17.2.jar",
    "$M2\com\fasterxml\jackson\datatype\jackson-datatype-jsr310\2.17.2\jackson-datatype-jsr310-2.17.2.jar",
    "$M2\org\eclipse\paho\org.eclipse.paho.client.mqttv3\1.2.5\org.eclipse.paho.client.mqttv3-1.2.5.jar"
)
foreach ($j in $Jars) {
    if (-not (Test-Path $j)) {
        Write-Error "缺少本地依赖 JAR：$j （请先运行 mvn dependency:resolve 或在 IDEA 中刷新 Maven 依赖）"
    }
}
$ClassPath = $Jars -join ";"

Write-Host "[1/2] 编译 Java 源码 (Java 17)..." -ForegroundColor Cyan
New-Item -ItemType Directory -Force -Path "target\classes" | Out-Null
$Sources = (Get-ChildItem -Recurse -Filter "*.java" "src\main\java").FullName
javac --release 17 -encoding UTF-8 -cp $ClassPath -d "target\classes" $Sources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$env:WATER_PORT = "$Port"
$env:WATER_DATA_DIR = $DataDir

if ($OpenBrowser) {
    Start-Job -ScriptBlock {
        param($p)
        Start-Sleep -Seconds 2
        Start-Process "http://127.0.0.1:$p/"
    } -ArgumentList $Port | Out-Null
}

Write-Host "[2/2] 启动 Web 服务 -> http://127.0.0.1:$Port/" -ForegroundColor Green
java -cp "target\classes;$ClassPath" com.watermonitor.integration.WaterMonitorWebApp
