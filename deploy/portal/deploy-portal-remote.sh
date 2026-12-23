#!/usr/bin/env bash
# 在阿里云服务器上执行：安装 /opt/water-portal-upload 里的 Portal 产物，启动 systemd 服务，
# 申请 water.logic-yjb.top 证书并配置 nginx（443 + Basic Auth）。
# 由 deploy/deploy-portal.ps1 通过 SSH 调用；脚本本身不包含任何密码。
set -euo pipefail

APP=/opt/water-portal
UP=/opt/water-portal-upload
DOMAIN=water.logic-yjb.top
PORT=18080
SERVICE=water-portal

echo "=== 1) 预检 ==="
if [ ! -f "$UP/app/classes/com/watermonitor/integration/WaterMonitorPortalApp.class" ]; then
    echo "ERROR: 上传包缺少编译后的 classes"; exit 1
fi
if [ ! -f "$UP/app/dist/index.html" ]; then
    echo "ERROR: 上传包缺少前端 dist/index.html"; exit 1
fi
if [ -f "$UP/portal.env" ]; then :; else
    echo "ERROR: 上传包缺少 portal.env"; exit 1
fi
if [ -n "$(ls -A "$UP/app/lib" 2>/dev/null)" ]; then :; else
    echo "ERROR: 上传包缺少依赖 lib"; exit 1
fi
JAVA_BIN="$(command -v java || true)"
if [ -z "$JAVA_BIN" ]; then
    echo "ERROR: 服务器未找到 java"; exit 1
fi
if [ "$JAVA_BIN" != "/usr/bin/java" ] && [ -f /usr/bin/java ]; then
    JAVA_BIN=/usr/bin/java
fi
echo "java: $JAVA_BIN"

# 端口被其他进程占用时拒绝部署（本服务已在运行时允许重启）
if ss -lnt | awk '{print $4}' | grep -qE "(^|:)${PORT}$"; then
    if ! systemctl is-active --quiet "$SERVICE"; then
        echo "ERROR: 本机端口 $PORT 已被其他进程占用："
        ss -lntp | grep ":${PORT} " || true
        exit 1
    fi
fi

if [ -f /etc/nginx/.htpasswd-emqx ]; then :; else
    echo "ERROR: 缺少 /etc/nginx/.htpasswd-emqx，无法配置 Basic Auth"; exit 1
fi
if ! systemctl is-active --quiet mysql; then
    echo "MySQL 未运行，尝试启动..."
    systemctl start mysql || true
fi
if ! systemctl is-active --quiet mysql; then
    echo "ERROR: MySQL 服务未运行，无法启用数据库持久化"; exit 1
fi
if [ -f /root/water-db-credentials.txt ]; then :; else
    echo "ERROR: 缺少 /root/water-db-credentials.txt"; exit 1
fi

echo "=== 2) 创建运行用户与数据目录 ==="
id -u waterportal >/dev/null 2>&1 || useradd --system --no-create-home --shell /usr/sbin/nologin waterportal
mkdir -p "$APP/data"

echo "=== 3) 替换应用文件（保留 data 与 .env） ==="
systemctl stop "$SERVICE" 2>/dev/null || true
rm -rf "$APP/app.new" "$APP/app.old"
cp -a "$UP/app" "$APP/app.new"
if [ -d "$APP/app" ]; then
    mv "$APP/app" "$APP/app.old"
fi
mv "$APP/app.new" "$APP/app"
rm -rf "$APP/app.old"
install -m 600 -o root -g root "$UP/portal.env" "$APP/.env"
python3 - <<'PY'
import os, pathlib, re, subprocess, sys

# 从服务器凭据文件提取 waterapp 密码并写入 .env（不打印密码），并验证 MySQL 可登录
creds = pathlib.Path('/root/water-db-credentials.txt')
text = creds.read_text(encoding='utf-8', errors='replace')
candidates = []
for line in text.splitlines():
    if re.search(r'(密码|pass(?:word|wd)?|pwd)', line, re.I):
        m = re.search(r'[:=：]\s*([^\s"\'`]+)', line)
        if m:
            v = m.group(1).strip().strip('"\'`').rstrip(';；,，')
            if v and not v.lower().startswith(('jdbc:', 'mysql:')) and v not in candidates:
                candidates.append(v)

env = dict(os.environ)
pw = None
last_msg = ''
for cand in candidates:
    env['MYSQL_PWD'] = cand
    r = subprocess.run(['mysql', '-h127.0.0.1', '-P3306', '-uwaterapp', '-N', '-e', 'SELECT 1'],
                       capture_output=True, text=True, env=env)
    if r.returncode == 0:
        pw = cand
        break
    last_msg = r.stderr.strip().splitlines()[0] if r.stderr.strip() else 'unknown error'

if pw is None:
    if not candidates:
        sys.stderr.write('ERROR: 无法从 /root/water-db-credentials.txt 解析 waterapp 密码\n')
    else:
        sys.stderr.write('ERROR: 凭据文件中的候选密码均无法登录 MySQL（waterapp）：' + last_msg + '\n')
    sys.exit(1)

env_path = pathlib.Path('/opt/water-portal/.env')
lines = [l for l in env_path.read_text(encoding='utf-8').splitlines()
         if not l.startswith('WATER_DB_PASSWORD=')]
val = pw
if any(ch in pw for ch in ' \t"\'\\'):
    val = '"' + pw.replace('\\', '\\\\').replace('"', '\\"') + '"'
lines.append('WATER_DB_PASSWORD=' + val)
env_path.write_text('\n'.join(lines) + '\n', encoding='utf-8')
print('MySQL 连接验证通过，已写入 WATER_DB_PASSWORD（密码不显示）')
PY
chmod 600 "$APP/.env"
chmod -R a+rX "$APP/app"

# 首次部署时灌入本地上传的历史样例数据；之后保留服务器上已有数据
if [ ! -f "$APP/data/records.jsonl" ] && [ -d "$UP/seed-data" ]; then
    cp -a "$UP/seed-data/." "$APP/data/"
    echo "已导入初始历史数据"
fi
chown -R waterportal:waterportal "$APP/data"
chmod 750 "$APP/data"

echo "=== 4) 安装并启动 systemd 服务 ==="
UNIT_SRC="$UP/water-portal.service"
if [ -f "$UNIT_SRC" ]; then
    sed "s#^ExecStart=/usr/bin/java#ExecStart=${JAVA_BIN}#" "$UNIT_SRC" > /etc/systemd/system/${SERVICE}.service
    chmod 644 /etc/systemd/system/${SERVICE}.service
else
    echo "ERROR: 缺少 water-portal.service"; exit 1
fi
systemctl daemon-reload
systemctl enable "$SERVICE" >/dev/null 2>&1 || true
systemctl restart "$SERVICE"

echo "=== 5) 等待本地 Portal 就绪 ==="
READY=0
for _ in $(seq 1 30); do
    if curl -fsS --max-time 2 "http://127.0.0.1:${PORT}/api/overview" >/tmp/water-portal-overview.json 2>/dev/null; then
        READY=1
        break
    fi
    sleep 1
done
if [ "$READY" != "1" ]; then
    echo "ERROR: Portal 本地健康检查失败，最近日志："
    journalctl -u "$SERVICE" -n 50 --no-pager || true
    exit 1
fi
echo "本地 /api/overview 已响应："
python3 - <<'PY' || head -c 500 /tmp/water-portal-overview.json
import json
d = json.load(open('/tmp/water-portal-overview.json', encoding='utf-8'))
keys = ('stationTotal', 'onlineCount', 'mqttConnected', 'mqttStatus', 'activeAlertCount', 'recordTotal')
print({k: d.get(k) for k in keys if k in d})
PY
echo "Portal 存储后端日志："
journalctl -u "$SERVICE" -n 40 --no-pager 2>/dev/null | grep -E "存储后端|导入 MySQL|MySQL" | tail -5 || true
echo "MySQL water 库数据表："
MYSQL_PWD="$(sed -n 's/^WATER_DB_PASSWORD=//p' "$APP/.env" | head -n1 | sed 's/^"//; s/"$//')" \
    mysql -h127.0.0.1 -P3306 -uwaterapp -N -e \
    "SELECT table_name, table_rows FROM information_schema.tables WHERE table_schema='water' AND table_name LIKE 'wm_%' ORDER BY table_name;" \
    2>/dev/null | sed 's/^/  /' || true

echo "=== 6) 申请 HTTPS 证书（$DOMAIN） ==="
if [ -f "/etc/letsencrypt/live/${DOMAIN}/fullchain.pem" ]; then
    echo "证书已存在，跳过申请"
else
    resolvectl flush-caches 2>/dev/null || true
    RESOLVED="$(getent ahostsv4 "$DOMAIN" | awk '{print $1}' | head -n1 || true)"
    if [ -z "$RESOLVED" ]; then
        echo "ERROR: 域名 $DOMAIN 尚未解析。请先在阿里云 DNS 添加 A 记录（主机记录 water -> 121.199.68.192），生效后重跑部署。"
        exit 1
    fi
    echo "域名解析：$DOMAIN -> $RESOLVED"
    if ! certbot plugins 2>/dev/null | grep -qi "nginx"; then
        echo "ERROR: certbot 缺少 nginx 插件，无法自动申请证书"; exit 1
    fi
    certbot certonly --nginx -d "$DOMAIN" --non-interactive --agree-tos --register-unsafely-without-email --keep-until-expiring
fi
if [ -f "/etc/letsencrypt/live/${DOMAIN}/fullchain.pem" ]; then :; else
    echo "ERROR: 未获得 $DOMAIN 的证书"; exit 1
fi

echo "=== 7) 安装 nginx 站点（443） ==="
install -m 644 "$UP/nginx-water-portal.conf" /etc/nginx/sites-available/water-portal
ln -sf /etc/nginx/sites-available/water-portal /etc/nginx/sites-enabled/water-portal
if ! nginx -t; then
    echo "ERROR: nginx 配置校验失败，撤销站点并退出"
    rm -f /etc/nginx/sites-enabled/water-portal
    exit 1
fi
if systemctl is-active --quiet nginx; then
    systemctl reload nginx
else
    systemctl start nginx
fi
sleep 1

echo "=== 8) 最终验证 ==="
echo "本机经 nginx 访问（无凭据应返回 401）："
curl -sk -o /dev/null -w "  https://${DOMAIN}/ -> HTTP %{http_code}\n" --max-time 5 \
    --resolve "${DOMAIN}:443:127.0.0.1" "https://${DOMAIN}/" || true
echo "证书："
echo | timeout 8 openssl s_client -connect 127.0.0.1:443 -servername "$DOMAIN" 2>/dev/null \
    | openssl x509 -noout -subject -dates -ext subjectAltName 2>/dev/null || true
echo "服务状态："
systemctl --no-pager --lines=0 status "$SERVICE" | head -8 || true
free -m | head -2
echo "=== DONE ==="
echo "访问地址：https://${DOMAIN}/  （Basic Auth 用户 water，密码见服务器 /root/emqx-dashboard-web.txt）"
