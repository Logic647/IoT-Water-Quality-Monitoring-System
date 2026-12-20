# 一键 SSH 隧道（Windows PowerShell）
# 用法：右键「使用 PowerShell 运行」，或在终端里执行  powershell -ExecutionPolicy Bypass -File ssh-tunnel.ps1
# 作用：本地 13306 -> 服务器 MySQL 3306；本地 18083 -> 服务器 EMQX 控制台
# 关闭窗口即断开

param(
    [string]$Server = "121.199.68.192",
    [string]$User   = "root",
    [int]$DbPort    = 13306,
    [int]$EmqxPort  = 18083
)

$ErrorActionPreference = "Stop"

function Test-LocalPort([int]$p) {
    try {
        $c = New-Object System.Net.Sockets.TcpClient
        $c.Connect("127.0.0.1", $p)
        $c.Close()
        return $true
    } catch { return $false }
}

Write-Host "=== 检查本地端口占用 ===" -ForegroundColor Cyan
foreach ($p in @($DbPort, $EmqxPort)) {
    if (Test-LocalPort $p) {
        Write-Host "端口 $p 已被占用，请换端口（脚本参数 -DbPort / -EmqxPort）" -ForegroundColor Red
        exit 1
    } else {
        Write-Host "端口 $p 空闲 ✓"
    }
}

Write-Host ""
Write-Host "=== 建立隧道 $User@$Server ===" -ForegroundColor Cyan
Write-Host "  数据库    : 127.0.0.1:$DbPort  ->  服务器 127.0.0.1:3306"
Write-Host "  EMQX 控制台: 127.0.0.1:$EmqxPort ->  服务器 127.0.0.1:18083"
Write-Host "  接下来会提示输入服务器密码；输入后没有输出属于正常"
Write-Host ""

# 后台等 3 秒后自检，同时前台跑 ssh
$probe = Start-Job -ScriptBlock {
    param($p)
    Start-Sleep -Seconds 6
    try {
        $c = New-Object System.Net.Sockets.TcpClient
        $c.Connect("127.0.0.1", $p)
        $c.Close()
        "OK"
    } catch { "FAIL" }
} -ArgumentList $DbPort

ssh -N -L "${DbPort}:127.0.0.1:3306" -L "${EmqxPort}:127.0.0.1:18083" "$User@$Server"

# ssh 退出后才走到这里
Write-Host ""
$res = Receive-Job -Job $probe -Wait 2>$null
if ($res -eq "OK") {
    Write-Host "隧道曾成功建立（现已断开）。数据库客户端请连 127.0.0.1:$DbPort" -ForegroundColor Green
} else {
    Write-Host "隧道未建立成功。常见原因：" -ForegroundColor Yellow
    Write-Host "  1) 密码错误 → 先在 cmd 里手动执行 ssh $User@$Server 验证"
    Write-Host "  2) 服务器 22 端口被拦 → 检查阿里云防火墙"
    Write-Host "  3) 本地代理/VPN（如 Clash TUN）干扰 → 关闭后重试"
}
Remove-Job -Job $probe -Force 2>$null
Write-Host ""
Write-Host "按任意键关闭..."
$null = $Host.UI.RawUI.ReadKey("NoEcho,IncludeKeyDown")
