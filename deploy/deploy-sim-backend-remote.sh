#!/usr/bin/env bash
# 在阿里云服务器上执行：安装已上传的 /opt/water-sim.new，启动容器，配置 nginx 并禁用 Node-RED inj-demo。
# 由 deploy/deploy-sim-backend.ps1 通过 SSH 调用；不包含任何密码。
set -euo pipefail

APP=/opt/water-sim
NEW=/opt/water-sim.new

if [ ! -d "$NEW" ]; then
    echo "ERROR: $NEW 不存在，上传可能失败"
    exit 1
fi
if [ ! -f "$NEW/.env" ]; then
    echo "ERROR: $NEW/.env 不存在"
    exit 1
fi

echo "=== 1) 停止旧容器并替换目录 ==="
if [ -d "$APP" ] && [ -f "$APP/docker-compose.yml" ]; then
    (cd "$APP" && docker compose down --remove-orphans) || true
fi
rm -rf "$APP.old"
if [ -d "$APP" ]; then
    mv "$APP" "$APP.old"
fi
mv "$NEW" "$APP"
chmod 600 "$APP/.env"
cd "$APP"

echo "=== 2) 构建并启动 water-sim-backend ==="
if ! docker compose up -d --build; then
    echo "ERROR: docker compose up 失败，回滚目录"
    rm -rf "$APP"
    if [ -d "$APP.old" ]; then mv "$APP.old" "$APP"; fi
    exit 1
fi

echo "=== 3) 等待控制台就绪 ==="
READY=0
for _ in $(seq 1 30); do
    if curl -fsS --max-time 2 http://127.0.0.1:8090/api/sim/status >/tmp/water-sim-status.json 2>/dev/null; then
        READY=1
        break
    fi
    sleep 1
done
if [ "$READY" = "1" ]; then
    echo "控制台就绪："
    head -c 500 /tmp/water-sim-status.json; echo
else
    echo "WARN: 8090 尚未响应，最近日志："
fi
docker compose ps || true
docker logs --tail 30 water-sim-backend || true

echo "=== 4) 配置 nginx 反代 8445 ==="
HTPASSWD=""
for f in /etc/nginx/.htpasswd-water /etc/nginx/.htpasswd-emqx /etc/nginx/.htpasswd-nodered /etc/nginx/.htpasswd /etc/nginx/water.htpasswd; do
    if [ -f "$f" ]; then HTPASSWD="$f"; break; fi
done
if [ -z "$HTPASSWD" ]; then
    HTPASSWD=$(grep -rhoE 'auth_basic_user_file[[:space:]]+[^;]+' /etc/nginx/sites-enabled /etc/nginx/sites-available 2>/dev/null | awk '{print $2}' | head -n1)
fi
if [ -f /etc/letsencrypt/live/logic-yjb.top/fullchain.pem ] && [ -n "$HTPASSWD" ] && [ -f "$HTPASSWD" ]; then
    sed "s#/etc/nginx/.htpasswd-water#$HTPASSWD#g" "$APP/nginx-water-sim.conf" > /etc/nginx/sites-available/water-sim
    chmod 644 /etc/nginx/sites-available/water-sim
    ln -sf /etc/nginx/sites-available/water-sim /etc/nginx/sites-enabled/water-sim
    if nginx -t >/tmp/water-sim-nginx-test.log 2>&1; then
        systemctl reload nginx
        echo "nginx 已启用 water-sim（:8445，Basic Auth 复用 $HTPASSWD）"
    else
        echo "WARN: nginx 配置校验失败，已撤销启用："
        cat /tmp/water-sim-nginx-test.log
        rm -f /etc/nginx/sites-enabled/water-sim
    fi
else
    echo "WARN: 缺少证书或可用的 htpasswd（证书=$(test -f /etc/letsencrypt/live/logic-yjb.top/fullchain.pem && echo yes || echo no)，htpasswd=${HTPASSWD:-无}），跳过 nginx 配置"
fi

echo "=== 5) 停用旧水质监测看板（Node-RED）并下线 8443 入口 ==="
if command -v docker >/dev/null 2>&1 && docker ps -a --format '{{.Names}}' | grep -qx nodered; then
    docker stop nodered >/dev/null 2>&1 || true
    docker update --restart=no nodered >/dev/null 2>&1 || true
    echo "已停止 nodered 容器（旧水质监测看板不再运行）"
else
    echo "未发现 nodered 容器，跳过"
fi
if [ -e /etc/nginx/sites-enabled/water-dashboard ]; then
    rm -f /etc/nginx/sites-enabled/water-dashboard
    if nginx -t >/tmp/water-dashboard-nginx-test.log 2>&1; then
        systemctl reload nginx
        echo "已下线旧看板 nginx 站点 water-dashboard（8443）"
    else
        echo "WARN: nginx 配置校验失败，恢复 water-dashboard 站点："
        cat /tmp/water-dashboard-nginx-test.log
        ln -sf /etc/nginx/sites-available/water-dashboard /etc/nginx/sites-enabled/water-dashboard
    fi
fi

echo "=== 6) 最终状态 ==="
echo "容器："
docker ps --filter name=water-sim-backend --format 'table {{.Names}}\t{{.Status}}\t{{.Ports}}' || true
echo "节点："
docker ps -a --filter name=nodered --format 'table {{.Names}}\t{{.Status}}' || true
echo "本机 8090 探测："
curl -s -o /dev/null -w 'HTTP %{http_code}\n' --max-time 3 http://127.0.0.1:8090/api/sim/status || true
echo "本机 8445 探测（应为 401）："
curl -k -s -o /dev/null -w 'HTTP %{http_code}\n' --max-time 3 https://127.0.0.1:8445/ || true
echo "本机 8443 探测（旧看板已下线，应为 000）："
curl -k -s -o /dev/null -w 'HTTP %{http_code}\n' --max-time 3 https://127.0.0.1:8443/ || true
echo "=== DONE ==="
