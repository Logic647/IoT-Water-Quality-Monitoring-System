# 阿里云 ECS 部署 EMQX 实操手册

> 目标：在阿里云服务器上跑起 EMQX，让三名成员的电脑都能连上并发/收报文
> 版本：EMQX 社区版 **5.9.4**（Docker 部署）｜ 适用系统：Alibaba Cloud Linux 3、CentOS 7+、Ubuntu 20.04+
> 预计耗时：15–25 分钟

---

## 0. 前置条件

| 项 | 要求 | 说明 |
|---|---|---|
| ECS 实例 | 2 核 2 GB 起，磁盘 ≥ 40 GB | 1 核 1 GB 也能跑，但需加 2 GB swap |
| 系统盘镜像 | 推荐 Ubuntu 22.04 或 Alibaba Cloud Linux 3 | CentOS 7 已停止维护，仍可用 |
| 公网 IP | 有固定公网 IP 或 EIP | 代码里填这个 IP |
| 登录方式 | SSH 密钥或密码，root 或 sudo 用户 | |
| 带宽 | 1 Mbps 够课程用 | 报文很小（≈300 B/条），60 s 周期下几乎不占带宽 |

---

## 1. 安全组 / 防火墙放行

### 1.1 阿里云安全组（控制台操作）

**ECS 控制台 → 实例 → 点实例 ID → 安全组 → 配置规则 → 入方向 → 手动添加**

| 端口 | 协议 | 授权对象 | 用途 | 是否必开 |
|---|---|---|---|---|
| **1883** | TCP | `0.0.0.0/0` | MQTT 明文连接（模拟器/主程序） | **必开** |
| 18083 | TCP | **你的IP/32** | EMQX Dashboard 管理台 | 建议仅自己 IP |
| 8083 | TCP | `0.0.0.0/0` | MQTT over WebSocket（Dashboard 调试工具） | 可选 |
| 8883 | TCP | `0.0.0.0/0` | MQTT over TLS | 本期不用 |
| 8084 | TCP | `0.0.0.0/0` | MQTT over WSS | 本期不用 |
| 22 | TCP | **你的IP/32** | SSH | 必开 |

> ⚠️ **18083 千万不要对全网开放**：管理员入口，弱口令=服务器被接管。
> 推荐更安全的做法：不放行 18083，改用 SSH 隧道（见 §6.1）。
>
> 如果你用的是**轻量应用服务器**，位置在：控制台 → 服务器 → 防火墙 → 添加规则，端口表同上。

### 1.2 系统内防火墙（CentOS/ALinux 常见）

```bash
# firewalld 开机自启时会拦截，需放行
sudo firewall-cmd --permanent --add-port=1883/tcp
sudo firewall-cmd --permanent --add-port=18083/tcp
sudo firewall-cmd --reload
# Ubuntu + ufw 同理
# sudo ufw allow 1883/tcp && sudo ufw allow 18083/tcp
```

> Docker 发布端口时通常会写入 iptables 而绕过 firewalld，但**安全组仍然生效**——安全组是云上第一道也是最重要的一道。

---

## 2. 上传部署文件

在你的电脑（Windows/Git Bash）执行，把 `deploy/emqx` 整个目录传上去：

```bash
# 替换成你的服务器 IP
scp -r deploy/emqx root@47.x.x.x:/opt/emqx-deploy
```

或者登录服务器后手写三个文件（`docker-compose.yml`、`.env.example`、`setup_emqx.sh`），内容见本仓库 `deploy/emqx/`。

---

## 3. 一键部署

```bash
ssh root@47.x.x.x
cd /opt/emqx-deploy
bash setup_emqx.sh
```

脚本会依次：安装 Docker（阿里云镜像源）→ 写镜像加速与日志轮转 → 生成 `.env`（随机强密码）→ 拉取镜像 → 启动 → 等待健康检查 → 打印 Dashboard 地址与密码。

看到下面这段就成功了：

```
 Dashboard : http://47.x.x.x:18083   （登录名 admin）
 密码      : Wqxxxxxxxxxx2026
 MQTT      : mqtt://47.x.x.x:1883
```

> **立刻把密码记到你的笔记里**。`.env` 里有明文，但 `docker compose down -v` 删卷后会重新初始化。

### 3.1 手动部署（不用脚本）

```bash
# 1) 装 Docker（Ubuntu）
curl -fsSL https://get.docker.com | bash -s docker --mirror Aliyun
systemctl enable --now docker

# 2) 进入部署目录，配置密码
cd /opt/emqx-deploy
cp .env.example .env && vi .env        # 改 EMQX_DASHBOARD_PASSWORD

# 3) 启动
docker compose up -d
docker logs -f emqx                     # Ctrl+C 退出日志
```

---

## 4. 验证部署

在服务器上执行：

```bash
# ① 容器在跑且健康
docker ps --filter name=emqx

# ② 节点状态
docker exec emqx /opt/emqx/bin/emqx ctl status

# ③ 端口在监听
ss -lntp | grep -E '1883|18083'

# ④ 本机自测 MQTT（容器内自带客户端，不需要额外装工具）
docker exec emqx /opt/emqx/bin/emqx ctl broker stats | head -20
```

在你自己的电脑上执行（Windows Git Bash 自带 `curl`）：

```bash
# Dashboard 是否可达
curl -I http://47.x.x.x:18083
# MQTT 1883 端口是否通（能连上会显示 Connected，Ctrl+C 退出）
curl -v telnet://47.x.x.x:1883
```

> `curl -v telnet://` 在 Git Bash 下可用；连上后没有任何输出是正常的（MQTT 服务端在等客户端先说话）。

---

## 5. Dashboard 首次登录

1. 浏览器打开 `http://<公网IP>:18083`
2. 用户名 `admin`，密码为 §3 打印的值（默认 `public` 的行为已由 `EMQX_DASHBOARD__DEFAULT_PASSWORD` 覆盖）
3. 首次登录会**强制修改密码**，设置一个你记得住的强密码（≥ 8 位，含大小写与数字）

**Language 可切中文**：右上角头像 → Settings → Language → 简体中文。

> 若密码含 `#`、`:`、`=`，`.env` 里必须用单引号包住整体再转义，例如
> `EMQX_DASHBOARD_PASSWORD='"Mw#2026"'`。否则 HOCON 会把 `#` 后当注释截断。

---

## 6. 配置认证与 ACL（必做）

EMQX 5.x 默认**未配置认证 = 允许匿名接入**。公网 1883 裸奔时，任何人扫到端口就能发数据、订走全部数据。必须做下面两步。

### 6.1 建议：把 18083 收进 SSH 隧道

不在安全组放行 18083，本地执行：

```bash
ssh -L 18083:127.0.0.1:18083 root@47.x.x.x
```

然后浏览器访问 `http://127.0.0.1:18083` —— 管理台只经加密隧道可达，公网完全看不到。

### 6.1b 或者：nginx 反代到独立端口（HTTPS + Basic Auth）

如果不想每次开隧道，也可以让 nginx 在 443 以外的端口反代（**注意 EMQX 5.9 的 Dashboard 不支持子路径 `base_path`，只能整站反代**）：

```nginx
# /etc/nginx/sites-available/emqx-dashboard
map $http_upgrade $connection_upgrade { default upgrade; '' close; }   # 放在 http 上下文

server {
    listen 8443 ssl;
    server_name your.domain.com;
    ssl_certificate     /etc/letsencrypt/live/your.domain.com/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/your.domain.com/privkey.pem;

    auth_basic "EMQX Dashboard";
    auth_basic_user_file /etc/nginx/.htpasswd-emqx;   # printf 'user:%s\n' "$(openssl passwd -apr1 '密码')" > 该文件

    location / {
        proxy_pass http://127.0.0.1:18083;
        proxy_http_version 1.1;
        proxy_set_header Host $host;
        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection $connection_upgrade;
        proxy_read_timeout 3600s;
    }
}
```

放行 8443 后访问 `https://your.domain.com:8443`，先过 Basic Auth，再过 EMQX 自己的 admin 登录（两道门）。

### 6.2 创建密码认证

**Dashboard → 访问控制 → 客户端认证 → 创建**

| 配置项 | 值 |
|---|---|
| 认证方式 | `Password-Based` |
| 数据源 | `Built-in Database`（内置数据库，账号存在本地，重启不丢） |
| 用户 ID 类型 | `username` |
| 密码加密方式 | `sha256` + `salt` 后缀 |
| 是否启用 | 是 |

保存后切到 **用户管理** 标签，点「添加」，建两个账号：

| 用户名 | 密码 | 用途 | 权限 |
|---|---|---|---|
| `water-sim` | 自定义强密码 | 模拟器（成员 A） | 只能 publish `water/+/quality` |
| `water-app` | 自定义强密码 | 主程序（成员 A/B/C 联调用） | 订阅 `water/#` |

> 也可以只建一个 `water-app` 给全组用；分工上建议分开，方便在 Dashboard 里看谁在发数据。

### 6.3 配置授权（ACL）

**Dashboard → 访问控制 → 授权 → 创建**

| 配置项 | 值 |
|---|---|
| 数据源 | `Built-in Database` |
| 默认动作 | `拒绝`（No Match → deny） |

然后添加两条规则：

| 规则 | 主体 | 动作 | 主题 |
|---|---|---|---|
| 1 | `water-sim` | 发布 | `water/+/quality` |
| 2 | `water-app` | 订阅 | `water/#` |

> 通配符：`+` 匹配单层，`#` 匹配多层。`water/+/quality` 不会匹配到 `water/a/b/quality`。
>
> **验证 ACL 生效**：用错误的主题发一条，应被拒绝。Dashboard → 监控 → 客户端 里能看到连接与订阅情况。

### 6.4 用 API 批量配置（可选，脚本化）

```bash
# 拿到 token（把 admin/密码 换成你的）
TOKEN=$(curl -s -X POST http://127.0.0.1:18083/api/v5/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"你的Dashboard密码"}' | sed -E 's/.*"token":"([^"]+)".*/\1/')

# 创建密码认证（返回体里的 id 下一步要用）
curl -s -X POST http://127.0.0.1:18083/api/v5/authentication \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"mechanism":"password_based","backend":"built_in_database","user_id_type":"username",
       "password_hash_algorithm":{"name":"sha256","salt_position":"suffix"}}'
```

> API 路径随小版本可能微调，用 Dashboard 点击配置最稳；脚本化仅供批量重建环境时参考。

---

## 7. 联调验证（三人各自执行一次）

### 7.1 用 Python 脚本（推荐，跨平台）

```bash
pip install paho-mqtt
# 订阅（保持窗口不关，看别人发的数据）
python deploy/tools/mqtt_smoke_test.py --host 47.x.x.x --username water-app --password 'xxx' --subscribe
# 另开窗口发布测试报文
python deploy/tools/mqtt_smoke_test.py --host 47.x.x.x --username water-sim --password 'xxx' --publish normal
```

脚本支持 `--publish normal|exceed|illegal` 三种样例，正好覆盖正常、超标、量程非法三条路径。

### 7.2 用 Dashboard 自带工具（不装任何东西）

**Dashboard → 工具 → WebSocket 客户端**：

1. 主机填 `127.0.0.1`（或在隧道场景下用 `127.0.0.1`），端口 `8083`，用户名 `water-app` 密码填上
2. 连接后订阅 `water/#`
3. 再连一个客户端用 `water-sim` 登录，向 `water/ST-RV-001/quality` 发布一条样例 JSON
4. 第一个窗口应立刻收到消息

### 7.3 用 Java 程序（最终形态）

见附录 A 的连接参数与 Maven 依赖。

---

## 8. 日常运维

```bash
cd /opt/emqx-deploy

docker compose ps                 # 状态
docker logs -f --tail 100 emqx    # 日志（Ctrl+C 退出）
docker logs emqx 2>&1 | grep -i error   # 只找错误
docker restart emqx               # 重启
docker compose down               # 停止（数据保留在卷里）
docker compose up -d              # 再启动

# 备份数据（内置库账号、ACL、保留消息都在里面）
docker run --rm -v emqx-deploy_emqx_data:/d -v "$PWD":/b alpine \
  tar czf /b/emqx-data-$(date +%F).tgz -C /d .

# 升级镜像（改 docker-compose.yml 里的 tag 后）
docker compose pull && docker compose up -d
```

**开机自启**：`restart: unless-stopped` 已生效，服务器重启后容器自动拉起（前提是 Docker 服务 `systemctl enable docker`，脚本已做）。

**磁盘**：EMQX 日志默认写到卷里且会增长，`compose` 已限制容器日志 50 MB × 3；EMQX 自身日志建议在 Dashboard 里设置轮转，或定期清理 `docker exec emqx sh -c 'rm -f /opt/emqx/log/*.log.*'`。

---

## 9. 常见问题

| 现象 | 原因 | 解决 |
|---|---|---|
| `docker compose up` 报 `please set EMQX_DASHBOARD_PASSWORD` | 没建 `.env` | `cp .env.example .env` 并填密码 |
| 容器反复重启，日志有 `hostname` / `node name` 报错 | `EMQX_NODE_NAME` 与 `hostname` 不一致 | 两者保持都是 `emqx@emqx` |
| 本地连 1883 超时，服务器本机可连 | 阿里云**安全组**没放行，或系统 firewalld 拦截 | §1 两步都做 |
| 连接被拒，日志 `not_authorized` | 没建认证账号，或 ACL 默认拒绝且规则不匹配 | §6 检查账号、主题通配符 |
| Dashboard 打不开 | 18083 未放行 / 未用 SSH 隧道 | §1、§6.1 |
| 客户端频繁掉线重连 | ClientID 冲突（两个进程用了同一个 ID） | ClientID 必须全局唯一，模拟器按站点生成 |
| 数据发出去但收不到 | 订阅端订阅的是 `water/+/quality` 而发布到了别的前缀 | 用 Dashboard 客户端订阅 `water/#` 逐层排查 |
| `docker compose` 命令不存在 | 只装了旧版 docker-compose | 装 `docker-compose-plugin`，或脚本会回退到 `docker-compose` |
| `docker compose pull` 报 `i/o timeout`（`registry-1.docker.io` 不通） | 国内网络访问 Docker Hub 受限 | 在 `/etc/docker/daemon.json` 配 `registry-mirrors`（可用 `https://docker.m.daocloud.io`、`https://docker.1ms.run`），`systemctl restart docker` 后重试；或用阿里云容器镜像服务的个人加速地址 |
| 学生机装不上 paho | 校园网代理/镜像源 | 换 `pip install -i https://mirrors.aliyun.com/pypi/simple paho-mqtt` |
| 内存不足被 OOM | 1 GB 实例 | 加 2 GB swap：`fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile` |

---

## 10. 安全清单（交付前自检）

- [ ] 已创建密码认证，`water-sim` / `water-app` 可登录，匿名连接被拒
- [ ] ACL 默认拒绝，仅放行约定主题
- [ ] Dashboard 密码已从初始值改为强密码（≥ 8 位，非字典词）
- [ ] 18083 仅自己 IP 或走 SSH 隧道
- [ ] 安全组未开放 4370（集群端口）、3306 等无关端口
- [ ] `.env` 未提交到 Git（仓库 `.gitignore` 已排除）
- [ ] 密码只在小群内共享，写报告时**打码**
- [ ] 服务器时间正确（`timedatectl`，阿里云默认 NTP 正常）

---

## 附录 A：Java 端连接参数与依赖

### A.1 连接参数（写进配置文件，勿硬编码）

```properties
mqtt.broker=tcp://47.x.x.x:1883
mqtt.username=water-app
mqtt.password=<应用账号密码>
mqtt.clientId=app-water-lab01
mqtt.qos=1
mqtt.cleanStart=true
mqtt.keepAlive=60
mqtt.topics=water/+/quality
```

### A.2 Maven 依赖（pom.xml）

```xml
<dependencies>
  <!-- MQTT 客户端 -->
  <dependency>
    <groupId>org.eclipse.paho</groupId>
    <artifactId>org.eclipse.paho.client.mqttv3</artifactId>
    <version>1.2.5</version>
  </dependency>
  <!-- JSON 解析（与报文规范配套） -->
  <dependency>
    <groupId>com.fasterxml.jackson.core</groupId>
    <artifactId>jackson-databind</artifactId>
    <version>2.17.2</version>
  </dependency>
  <dependency>
    <groupId>com.fasterxml.jackson.datatype</groupId>
    <artifactId>jackson-datatype-jsr310</artifactId>
    <version>2.17.2</version>
  </dependency>
</dependencies>
```

### A.3 订阅骨架

```java
MqttClient client = new MqttClient("tcp://47.x.x.x:1883", "app-water-lab01", new MemoryPersistence());

MqttConnectOptions opt = new MqttConnectOptions();
opt.setUserName("water-app");
opt.setPassword("应用账号密码".toCharArray());
opt.setCleanSession(true);
opt.setKeepAliveInterval(60);
opt.setAutomaticReconnect(true);       // paho 自带指数退避重连

client.setCallback(new MqttCallbackExtended() {
    @Override public void connectComplete(boolean reconnect, String serverURI) {
        client.subscribe("water/+/quality", 1);   // 重连后自动重订阅
    }
    @Override public void messageArrived(String topic, MqttMessage msg) {
        String payload = new String(msg.getPayload(), StandardCharsets.UTF_8);
        // → 交给 MessageParser：校验 topic 与 stationCode 一致、量程、必填、去重
    }
    @Override public void connectionLost(Throwable cause) { /* 记日志即可，自动重连 */ }
    @Override public void deliveryComplete(IMqttDeliveryToken token) { }
});

client.connect(opt);
```

> `automaticReconnect(true)` 的重连间隔由 paho 内部管理（1 s 起，最长 128 s）。若课程要求"指数退避 1→2→4→…→60 s"自定义策略，改为 `false` 并手动在 `connectionLost` 里调度重连。

---

## 附录 B：部署信息登记表（填好发给组员）

| 项 | 值 |
|---|---|
| 公网 IP | |
| MQTT 地址 | `tcp://<IP>:1883` |
| 模拟器账号 | `water-sim` / |
| 应用账号 | `water-app` / |
| Dashboard | `http://127.0.0.1:18083`（SSH 隧道） |
| 订阅主题 | `water/+/quality` |
| 部署日期 | |
| 部署人（成员 A） | |
