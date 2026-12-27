# 水质模拟发数后台 (`water-sim-backend`)

独立于主业务展示系统的轻量级传感器模拟与报文注入工程。**不含任何 B1/B2/B3/C 业务代码**，专注按 `docs/报文格式规范.md` 持续生成标准水质遥测 JSON 及解析异常测试报文。

## 两种典型运行方式

### 1. 阿里云服务器部署（直连本机 EMQX，已替代并停用旧 Node-RED 看板）

#### 一键部署（推荐，含本机 Portal 改连 EMQX）

在仓库根目录执行：

```powershell
powershell -ExecutionPolicy Bypass -File .\deploy\deploy-sim-backend.ps1
```

脚本会弹出密码框输入服务器 root SSH 密码（不保存），然后自动完成：

1. 读取并验证 `/root/emqx-credentials.txt` 中的 `water-sim` / `water-app` 密码（不显示密码）；
2. 上传 `sim-backend` 到 `/opt/water-sim`，构建并启动 `water-sim-backend` 容器（`MQTT` 模式直连本机 `127.0.0.1:1883`）；
3. 配置 nginx `:8445` 反代并复用现有 Basic Auth（`/etc/nginx/.htpasswd-water` 等已有文件）；
4. 停用旧水质监测看板（停止 `nodered` 容器并下线 nginx `water-dashboard` 的 `:8443` 站点）；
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
- 上线后旧 Node-RED 看板不再使用：`nodered` 容器保持停止、`/etc/nginx/sites-enabled/water-dashboard` 不启用。
- 控制台页面顶部提供 **EMQX 控制台** 跳转入口（`https://logic-yjb.top:8444/`）；「报文投递通道配置」卡片内可设置 **统一上报间隔（1–3600 秒）**，通过 `POST /api/sim/interval`（`{"reportIntervalSeconds":N}`）立即应用到所有站点并重新调度定时发数；`GET /api/sim/status` 返回当前 `reportIntervalSeconds`。
- 控制台按 **「站点管理」/「报文管理」** 两个板块分类：站点管理包含传输通道、上报间隔、站点与设备调度；报文管理包含异常预设/自定义注入与实时发包审计。
- **一个站点支持多台采样设备**：新增/编辑站点时可增删设备编号（`deviceCodes` 数组，至少 1 台）；定时发数与「发 1 轮」会为该站点每台设备各生成一条报文（同站多设备的时间戳按站点单调递增，避免 `stationCode + collectTime` 去重键冲突）；报文注入可选择目标站点下的具体设备。

### 2. 本地与 C 展示系统双进程联调（免公网 1883）

在仓库根目录依次执行：

1. 启动 C 业务展示系统：`.\start-portal.ps1`（默认监听 `http://127.0.0.1:8080/`）
2. 启动独立模拟发数后台：`.\start-sim.ps1`（默认监听 `http://127.0.0.1:8090/`，通过 `HTTP_RELAY` 将完全一致的标准报文推送到业务端 `/api/ingest/message`）
3. 浏览器打开模拟后台切换 6 种场景或点击 `E01–E07 / D01 / W03` 异常测试按钮，即可在 C 智慧水利大屏上实时观察指标曲线、告警升级与异常审计。
