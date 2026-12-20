#!/usr/bin/env bash
# EMQX 一键部署脚本（阿里云 ECS / Alibaba Cloud Linux 3 / CentOS 7+ / Ubuntu 20.04+）
# 用法：
#   scp -r deploy/emqx root@<服务器IP>:/opt/emqx-deploy
#   ssh root@<服务器IP> 'cd /opt/emqx-deploy && bash setup_emqx.sh'
#
# 脚本做什么：装 Docker → 生成 .env（随机强密码）→ 启动 EMQX → 等待健康 → 打印登录信息
set -euo pipefail

DEPLOY_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$DEPLOY_DIR"

log() { printf '\033[1;32m[INFO]\033[0m %s\n' "$*"; }
err() { printf '\033[1;31m[ERR ]\033[0m %s\n' "$*" >&2; }

[[ $EUID -eq 0 ]] || { err "请用 root 运行（sudo bash setup_emqx.sh）"; exit 1; }

# ---------- 1. 安装 Docker ----------
if ! command -v docker >/dev/null 2>&1; then
  log "未检测到 Docker，开始安装（使用阿里云镜像加速）"
  if command -v apt-get >/dev/null 2>&1; then
    apt-get update -y
    apt-get install -y ca-certificates curl gnupg
    install -m 0755 -d /etc/apt/keyrings
    curl -fsSL https://mirrors.aliyun.com/docker-ce/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
    chmod a+r /etc/apt/keyrings/docker.asc
    echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] \
https://mirrors.aliyun.com/docker-ce/linux/ubuntu $(. /etc/os-release && echo "$VERSION_CODENAME") stable" \
      > /etc/apt/sources.list.d/docker.list
    apt-get update -y
    apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
  else
    # Alibaba Cloud Linux / CentOS / RHEL
    if command -v dnf >/dev/null 2>&1; then PKG=dnf; else PKG=yum; fi
    $PKG install -y yum-utils
    yum-config-manager --add-repo https://mirrors.aliyun.com/docker-ce/linux/centos/docker-ce.repo
    $PKG install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
    systemctl enable --now docker
  fi
  systemctl enable --now docker || true
else
  log "Docker 已安装：$(docker --version)"
fi

# compose 插件兜底
if docker compose version >/dev/null 2>&1; then
  DC="docker compose"
elif command -v docker-compose >/dev/null 2>&1; then
  DC="docker-compose"
else
  err "未找到 docker compose 插件，请先安装 docker-compose-plugin"
  exit 1
fi

# Docker 镜像加速（阿里云用户可换成自己的专属加速地址）
if [[ ! -f /etc/docker/daemon.json ]]; then
  mkdir -p /etc/docker
  cat > /etc/docker/daemon.json <<'JSON'
{
  "registry-mirrors": [
    "https://docker.m.daocloud.io",
    "https://docker.1ms.run",
    "https://docker.1panel.live"
  ],
  "log-driver": "json-file",
  "log-opts": { "max-size": "50m", "max-file": "3" }
}
JSON
  systemctl restart docker
  log "已写入 Docker 镜像加速配置"
fi

# ---------- 2. 生成 .env ----------
if [[ ! -f .env ]]; then
  PASS="Wq$(head -c 18 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 10)2026"
  cp .env.example .env
  sed -i "s|^EMQX_DASHBOARD_PASSWORD=.*|EMQX_DASHBOARD_PASSWORD=${PASS}|" .env
  chmod 600 .env
  log ".env 已生成，Dashboard 密码：${PASS}  （请立即记录并妥善保存）"
  DASH_PASS="$PASS"
else
  DASH_PASS="$(grep -E '^EMQX_DASHBOARD_PASSWORD=' .env | cut -d= -f2- || true)"
  log ".env 已存在，沿用其中密码"
fi

# ---------- 3. 启动 ----------
log "拉取镜像并启动 EMQX ..."
$DC pull
$DC up -d

log "等待 EMQX 就绪（最多 120 秒）..."
for i in $(seq 1 24); do
  if docker exec emqx curl -fsS -m 5 http://127.0.0.1:18083/status >/dev/null 2>&1; then
    READY=1; break
  fi
  sleep 5
done
[[ "${READY:-0}" -eq 1 ]] || { err "EMQX 未在预期时间内就绪，请查看：docker logs emqx"; exit 1; }

# ---------- 4. 输出 ----------
PUBIP="$(curl -s --max-time 3 https://api.ipify.org || echo '<服务器公网IP>')"
IPV4="$(hostname -I 2>/dev/null | awk '{print $1}')"
cat <<EOF

============================================================
 EMQX 已启动（社区版 5.9.4）
============================================================
 Dashboard : http://${PUBIP}:18083   （登录名 admin）
 密码      : ${DASH_PASS}
 MQTT      : mqtt://${PUBIP}:1883
 内网地址  : ${IPV4:-未知}:1883
------------------------------------------------------------
 下一步（必须做，否则任何人可匿名接入）：
   1) 打开 Dashboard，按 README 第 6 节创建账号与 ACL
   2) 阿里云安全组放行 1883（必要时 8083/18083）
 常用命令：
   查看日志   docker logs -f emqx
   重启       docker restart emqx
   停止       docker compose down
   数据备份   docker run --rm -v emqx-deploy_emqx_data:/d -v \$PWD:/b alpine tar czf /b/emqx-data-\$(date +%F).tgz -C /d .
============================================================
EOF
