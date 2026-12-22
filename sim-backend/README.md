# 水质模拟发数后台 (`water-sim-backend`)

独立于主业务展示系统的轻量级传感器模拟与报文注入工程。**不含任何 B1/B2/B3/C 业务代码**，专注按 `docs/报文格式规范.md` 持续生成标准水质遥测 JSON 及解析异常测试报文。

## 两种典型运行方式

### 1. 阿里云服务器部署（直连本机 EMQX，替代 Node-RED `inj-demo`）

#### 一键部署（推荐，含本机 Portal 改连 EMQX）

在仓库根目录执行：

```powershell
powershell -ExecutionPolicy Bypass -File .\deploy\deploy-sim-backend.ps1
```

脚本会弹出密码框输入服务器 root SSH 密码（不保存），然后自动完成：

1. 读取并验证 `/root/emqx-credentials.txt` 中的 `water-sim` / `water-app` 密码（不显示密码）；
2. 上传 `sim-backend` 到 `/opt/water-sim`，构建并启动 `water-sim-backend` 容器（`MQTT` 模式直连本机 `127.0.0.1:1883`）；
3. 配置 nginx `:8445` 反代并复用现有 Basic Auth（`/etc/nginx/.htpasswd-water`）；
4. 禁用 Node-RED 的 `inj-demo`，避免与模拟后台重复发数；
5. 写本机 `config/app.properties`（已被 `.gitignore` 忽略），开启 `mqtt.enabled=true` 直连 `121.199.68.192:1883`。

> 若外网访问 `https://logic-yjb.top:8445/` 返回 000，请在阿里云轻量防火墙放行 TCP 8445（保持已有 8443/8444 规则）。
> 单独手动部署步骤：

```bash
# 在服务器 /opt/water-sim/ 目录：
cat > .env << 'EOF'
MQTT_SIM_PASS=<填写 /root/emqx-credentials.txt 中的 water-sim 密码>
EOF
chmod 600 .env
docker compose up -d --build
```

- 内存上限 `160m`（JVM `-Xms32m -Xmx96m`），适配 2C/1.6GB 轻量服务器。
- 使用 `network_mode: host` 直连宿主机 `127.0.0.1:1883`，仅在 `127.0.0.1:8090` 暴露控制台，配合 `nginx-water-sim.conf` 提供 HTTPS + Basic Auth 访问。
- 上线后请在 Node-RED 中禁用原演示节点 `inj-demo`，避免重复模拟发包。

### 2. 本地与 C 展示系统双进程联调（免公网 1883）

在仓库根目录依次执行：

1. 启动 C 业务展示系统：`.\start-portal.ps1`（默认监听 `http://127.0.0.1:8080/`）
2. 启动独立模拟发数后台：`.\start-sim.ps1`（默认监听 `http://127.0.0.1:8090/`，通过 `HTTP_RELAY` 将完全一致的标准报文推送到业务端 `/api/ingest/message`）
3. 浏览器打开模拟后台切换 6 种场景或点击 `E01–E07 / D01 / W03` 异常测试按钮，即可在 C 智慧水利大屏上实时观察指标曲线、告警升级与异常审计。
