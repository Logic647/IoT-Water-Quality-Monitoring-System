param(
    [int]$Port = 8090,
    [string]$Transport = "HTTP_RELAY",
    [string]$RelayUrl = "http://127.0.0.1:8080/api/ingest/message"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$simRoot = Join-Path $root "sim-backend"
$classesDir = Join-Path $simRoot "target\classes"
$m2 = Join-Path $env:USERPROFILE ".m2\repository"

$jars = @(
    "$m2\com\fasterxml\jackson\core\jackson-databind\2.17.2\jackson-databind-2.17.2.jar",
    "$m2\com\fasterxml\jackson\core\jackson-core\2.17.2\jackson-core-2.17.2.jar",
    "$m2\com\fasterxml\jackson\core\jackson-annotations\2.17.2\jackson-annotations-2.17.2.jar",
    "$m2\org\eclipse\paho\org.eclipse.paho.client.mqttv3\1.2.5\org.eclipse.paho.client.mqttv3-1.2.5.jar"
)

foreach ($j in $jars) {
    if (-not (Test-Path $j)) {
        throw "缺少依赖 JAR：$j （请先执行 cd sim-backend && mvn dependency:resolve）"
    }
}

$cp = ($jars -join ";")
New-Item -ItemType Directory -Force -Path $classesDir | Out-Null

$sources = Get-ChildItem -Path (Join-Path $simRoot "src\main\java") -Recurse -Filter "*.java" | ForEach-Object { $_.FullName }
Write-Host "[Sim] 正在编译独立模拟后台 ($($sources.Count) 个 Java 源文件)..." -ForegroundColor Cyan
& javac --release 17 -encoding UTF-8 -cp $cp -d $classesDir $sources
if ($LASTEXITCODE -ne 0) {
    throw "javac 编译失败，退出码 $LASTEXITCODE"
}

$env:SIM_PORT = "$Port"
if (-not $env:SIM_TRANSPORT) { $env:SIM_TRANSPORT = $Transport }
if (-not $env:SIM_HTTP_RELAY_URL) { $env:SIM_HTTP_RELAY_URL = $RelayUrl }
$env:SIM_WEB_ROOT = (Join-Path $simRoot "web")
$env:SIM_CONFIG = (Join-Path $simRoot "config\sim.properties")

Write-Host "[Sim] 启动水质模拟发数后台 -> http://127.0.0.1:$Port/ (模式=$($env:SIM_TRANSPORT))" -ForegroundColor Green
& java -Xms32m -Xmx96m -cp "$classesDir;$cp" com.watermonitor.sim.SimServerApp
if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}