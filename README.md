# 物联网水质监测系统（IoT Water Quality Monitoring System）

面向《面向对象程序设计实训》题目 2（基于物联网的水质监测系统），采用 **「模拟发数后台」与「业务汇总展示前端」完全解耦的独立双工程架构**：

| 工程 / 目录 | 角色定位 | 技术栈 | 默认端口 / 部署形态 |
|---|---|---|---|
| [`sim-backend/`](sim-backend/README.md) | **独立水质模拟发数后台**（纯传感器仿真 + 异常报文注入，零业务代码） | Java 17 + Paho MQTT + Jackson + 零依赖运维控制台 | `:8090`（推荐 Docker 部署于阿里云服务器直连本机 EMQX `127.0.0.1:1883`；本地也支持 `HTTP_RELAY` 免 1883 联调） |
| `src/`（主工程） | **A 接入解析 + B1/B2/B3 判定预警 + C 持久化汇总与业务 API**（`WaterMonitorPortalApp` + `PortalApiServer`，完全不含模拟器代码） | Java 17 + Jackson + Paho MQTT + MySQL JDBC + JDK `HttpServer` (REST + SSE) | `:8080`（消费 EMQX / HTTP 转发 / 人工补录并对外提供只读聚合与处置 API） |
| `frontend/` | **成员 C 正式展示前端 · 智慧流域水质监控指挥中心** | React 18 + TypeScript + Vite 6 + ECharts 5 | 开发 `:5173`（代理 `/api`）；生产构建 `frontend/dist` 由 `:8080` 直接静态托管 |

---

## 快速本地双进程联调（免公网 1883）

1. **启动 C 业务汇总展示中心（含自动构建 React + ECharts 前端）**：
   ```powershell
   .\start-portal.ps1
   ```
   浏览器打开 `http://127.0.0.1:8080/` 查看深色智慧水利监控大屏（初始等待外部数据接入）。

2. **另开终端启动独立水质模拟发数后台**：
   ```powershell
   .\start-sim.ps1
   ```
   浏览器打开 `http://127.0.0.1:8090/`，默认以 `HTTP_RELAY` 将符合 [`docs/报文格式规范.md`](docs/报文格式规范.md) 的标准 JSON 报文实时推向业务端 `/api/ingest/message`。在后台切换 6 种场景或点击 `E01–E07 / D01 / W01 / W03` 异常测试预设，即可在 `:8080` 大屏实时观测流域态势图、五项指标趋势曲线、告警升级与质控审计。

3. **前端独立开发热更新（可选）**：
   ```powershell
   cd frontend
   npm install
   npm run dev   # http://localhost:5173/ ，自动反向代理 /api 至 127.0.0.1:8080
   ```

---

## 阿里云服务器部署模拟后台（直连 EMQX）

详见 [`sim-backend/README.md`](sim-backend/README.md) 与 [`deploy/部署记录-阿里云.md`](deploy/部署记录-阿里云.md)：
- 使用 `sim-backend/Dockerfile` 与 `sim-backend/docker-compose.yml`（`mem_limit: 160m`，`network_mode: host`），以 `water-sim` 身份直连宿主机 EMQX `127.0.0.1:1883`；
- 配合 `sim-backend/nginx-water-sim.conf` 通过 HTTPS + Basic Auth 暴露模拟后台（旧 Node-RED 看板与 `:8443` 站点已停用下线）；
- 业务展示端通过 `config/app.properties`（复制自 `config/app.properties.example`）开启 `mqtt.enabled=true` 即可从公网 EMQX `121.199.68.192:1883`（需在阿里云放行 TCP 1883）实时消费数据。

## 公网访问（已部署到阿里云服务器）

- **展示系统**：<https://water.logic-yjb.top/> （nginx 443 反代本机 `127.0.0.1:18080` 的 `water-portal` systemd 服务，Basic Auth 用户 `water`，密码见服务器 `/root/emqx-dashboard-web.txt`）
- **模拟后台控制台**：<https://logic-yjb.top:8445/>（页面顶部有 **EMQX 控制台**跳转入口，并支持统一设置上报间隔 1–3600 秒）
- **更新展示系统部署**（在仓库根目录执行，会弹窗输入服务器 root SSH 密码）：
  ```powershell
  powershell -ExecutionPolicy Bypass -File .\deploy\deploy-portal.ps1
  ```
  服务器文件位于 `/opt/water-portal`，月报等文件产物位于 `/opt/water-portal/data`；服务日志：`journalctl -u water-portal -f`。

## 数据库存储（MySQL）

成员 C 的持久化已接入服务器 MySQL 的 `water` 库，启动时自动创建 6 张表并读写：

| 表名 | 内容 |
|---|---|
| `wm_station` | 站点档案 |
| `wm_device` | 采样设备档案 |
| `wm_standard` | 四类水体水质标准 |
| `wm_record` | 监测记录（五项指标、类别、是否超标、评分 + 索引列） |
| `wm_alert` | 告警记录（等级、状态、升级链、触发快照） |
| `wm_disposal` | 告警处置记录 |

- 实现类：`src/main/java/com/watermonitor/presentation/storage/JdbcPersistenceServiceImpl.java`（实现 `PersistenceService`，与本地文件实现可切换）。
- 启用方式：配置 `db.enabled=true` / 环境变量 `WATER_DB_ENABLED=true`，配合 `db.url`、`db.username`、`db.password`（或 `WATER_DB_URL`、`WATER_DB_USER`、`WATER_DB_PASSWORD`）。
- 未启用时仍使用本地文件持久化（`data/` 目录，便于本地离线调试）；首次启用且数据库为空时，会自动把本地文件历史数据导入 MySQL。
- 详细表结构与字段说明见 [`docs/数据库设计.md`](docs/数据库设计.md)。
