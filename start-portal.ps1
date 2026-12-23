param(
    [int]$Port = 8080,
    [switch]$RebuildFrontend
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$classesDir = Join-Path $root "target\classes"
$frontendDir = Join-Path $root "frontend"
$distIndex = Join-Path $frontendDir "dist\index.html"
$m2 = Join-Path $env:USERPROFILE ".m2\repository"

if ($RebuildFrontend -or -not (Test-Path $distIndex)) {
    Write-Host "[Portal] 检测到前端未构建，正在构建 React + ECharts 大屏..." -ForegroundColor Cyan
    Push-Location $frontendDir
    try {
        if (-not (Test-Path (Join-Path $frontendDir "node_modules"))) {
            & npm install
            if ($LASTEXITCODE -ne 0) { throw "npm install 失败，退出码 $LASTEXITCODE" }
        }
        & npm run build
        if ($LASTEXITCODE -ne 0) { throw "npm run build 失败，退出码 $LASTEXITCODE" }
    } finally {
        Pop-Location
    }
}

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
        throw "缺少依赖 JAR：$j （请先执行 mvn dependency:resolve）"
    }
}

$cp = ($jars -join ";")
New-Item -ItemType Directory -Force -Path $classesDir | Out-Null

$sources = Get-ChildItem -Path (Join-Path $root "src\main\java") -Recurse -Filter "*.java" | ForEach-Object { $_.FullName }
Write-Host "[Portal] 正在编译主业务后端 ($($sources.Count) 个 Java 源文件)..." -ForegroundColor Cyan
& javac --release 17 -encoding UTF-8 -cp $cp -d $classesDir $sources
if ($LASTEXITCODE -ne 0) {
    throw "javac 编译失败，退出码 $LASTEXITCODE"
}

$env:WATER_PORT = "$Port"
$env:WATER_STATIC_ROOT = (Join-Path $frontendDir "dist")

Write-Host "[Portal] 启动智慧流域水质监控指挥中心 -> http://127.0.0.1:$Port/" -ForegroundColor Green
Write-Host "[Portal] 提示：本服务不含内置模拟器，如需本地仿真数据请另开终端运行 .\start-sim.ps1" -ForegroundColor Yellow
& java -cp "$classesDir;$cp" com.watermonitor.integration.WaterMonitorPortalApp
if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}