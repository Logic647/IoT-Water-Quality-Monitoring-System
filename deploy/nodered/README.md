# Node-RED 水质看板

> 服务器：阿里云轻量 `121.199.68.192` ｜ 部署日期：2026-11-28
> 访问：`https://logic-yjb.top:8443/dashboard/0`（nginx Basic Auth，用户 `water`）

---

## 1. 组成

| 组件 | 说明 |
|---|---|
| Node-RED 4.0 | 容器 `nodered`，`/opt/nodered-deploy/docker-compose.yml`，数据卷 `nodered-deploy_nodered_data` |
| Dashboard 2.0 | `@flowfuse/node-red-dashboard` 1.37.0，挂载路径 `/dashboard` |
| 数据源 | EMQX `water/+/quality`，QoS1，账号 `water-app`（只读订阅） |
| 对外 | nginx `8443` → `127.0.0.1:1880`，Basic Auth + 现有证书 |

容器只监听 `127.0.0.1:1880`，不直接暴露公网；`mem_limit=400m`，实测约 75 MB。

## 2. 页面结构

| 区块 | 控件 | 数据 |
|---|---|---|
| 快捷入口 | `ui-markdown` | 链接到 EMQX 控制台 `https://logic-yjb.top:8444`（节点 `md-link-emqx`） |
| 运行概况 | `ui-text` | 累计条数 / 活跃站点 / 最近更新时间（单行） |
| 五项指标趋势 | `ui-chart`（line） | 5 个序列：pH、溶解氧、浊度、氨氮、水温；12 小时窗口 |
| 最新监测记录 | `ui-table`（append，最多 50 行） | 每条记录一行，列：站点/采集时间/5 项指标/来源 |

## 3. 数据流

```
[演示源] inject 10s → function「生成演示报文」(water-sim 身份) → mqtt out
                                                                    │
EMQX  water/{站点}/quality  ◄──────────────────────────────────────┘
   └─ mqtt in (water-app, datatype=json)
        └─ function「解析 → 表格/图表/概况」
             ├─ out1 → ui-table   [{payload:[row]}]
             ├─ out2 → ui-chart   5 条 {topic:指标名, payload:数值, time:采集时刻ms}
             └─ out3 → ui-text    {payload:"累计接收 N 条 | 活跃站点 M 个 | 最近更新 ..."}
```

**演示源说明**：`inj-demo` 每 10 秒轮换 3 个站点（ST-RV-001 / ST-LK-002 / ST-DW-001）生成带随机波动的报文，以 `water-sim` 身份发布到 EMQX，`source` 字段为 `DEMO`。这样表格、图表、EMQX 控制台的流量统计都能看到真实链路。

> 成员 A 的模拟器接入后，**双击 `inj-demo` 节点 → 设为 Disable**（或删掉该节点）即可，不要两路同时发。

## 3.1 两个 MQTT 客户端

| ClientID | 账号 | 方向 |
|---|---|---|
| `node-red-sim-01` | `water-sim` | 发布 `water/+/quality`（演示源） |
| `node-red-water-01` | `water-app` | 订阅 `water/+/quality`（看板） |

两个身份都受 ACL 约束，能在 EMQX 控制台的「客户端」页看到。

要点：
- 图表**多序列**靠 `msg.topic` 区分（Dashboard 2.0 的 `categoryType=msg`, `category=topic`）
- 横轴用 `msg.time`（由 `collectTime` 转毫秒），不是服务器收包时间
- 表格 `autocols=true`，列名直接取对象 key（中文列名）

## 4. 修改与重新部署

```bash
# 1) 本地改 deploy/nodered/flows.json
# 2) 上传（注意用 node-red 用户写，/data 属主是 1000）
ssh root@121.199.68.192 "docker exec -i -u node-red nodered sh -c 'cat > /data/flows.json'" < deploy/nodered/flows.json
# 3) 重启生效
ssh root@121.199.68.192 'docker restart nodered'
# 4) 验证
ssh root@121.199.68.192 'docker logs nodered | tail -20'
```

也可以直接在浏览器打开 `https://logic-yjb.top:8443/` 用编辑器改（同一套 Basic Auth），改完点 Deploy。

## 5. 凭据说明（重要）

`settings.js` 里设了 **`credentialSecret: false`**，所以凭据以**明文**保存在容器内 `/data/flows_cred.json`：

```json
{"mqtt-broker-emqx":{"user":"water-app","password":"..."},
 "mqtt-broker-sim":{"user":"water-sim","password":"..."}}
```

- 换 EMQX 密码后，必须同步改这个文件并重启，否则 MQTT 节点会反复 `not_authorized`
- 不要把这个文件提交到仓库；仓库里的 `flows.json` **不含**任何密码
- 想换成加密存储：删掉 `credentialSecret: false` 让 Node-RED 生成密钥，然后在编辑器里重填密码并 Deploy

## 6. 常用运维

```bash
cd /opt/nodered-deploy
docker compose ps
docker logs -f nodered
docker restart nodered
docker compose down          # 停止（数据卷保留）
docker stats --no-stream nodered
```

看板数据是否真的进来了（服务端断言，不用开浏览器）：

```bash
curl -s http://127.0.0.1:1880/dashboard/_debug/datastore/tbl-records | head -c 300
curl -s http://127.0.0.1:1880/dashboard/_debug/datastore/chart-metrics | head -c 300
```

## 7. 已验证（2026-11-28）

| 项 | 结果 |
|---|---|
| MQTT 连接 | EMQX 客户端列表出现 `node-red-water-01`（`water-app`，connected） |
| 表格数据 | 3 个站点记录写入 datastore |
| 图表数据 | 5 个序列 × 多点，`category` 为 pH/溶解氧/浊度/氨氮/水温 |
| 前端资源 | JS bundle 200（2.2 MB）、CSS 200、socket.io 握手正常 |
| 反向代理 | 无口令 401、正确口令 200、`/dashboard/0` 200 |
| 现有站点 | watch / powerctl 均 200，未受影响 |

> 视觉截图未完成：本机 Edge 无头渲染崩溃（环境问题），改用 datastore + 资源加载 + socket 握手做等价验证。首次用浏览器打开时请顺手确认三个区块的排版。

## 8. 如何增加站点

看板是**主题驱动**的：只要有人往 `water/{新站号}/quality` 发合法报文，表格里就会自动多一行，不需要改看板。

### 方式一：外部客户端发布（最接近真实，推荐）

用 `water-sim` 账号连 `121.199.68.192:1883`，向新主题发布：

```bash
python deploy/tools/mqtt_smoke_test.py --host 121.199.68.192 --port 1883 \
  --username water-sim --password '<密码>' --publish normal --station ST-RS-003
```

报文只要符合 [`docs/报文格式规范.md`](../../docs/报文格式规范.md)，站号自动成为表格里的「站点」列。已实测：发布 `ST-RS-003` 后 4 秒内出现在表格。

### 方式二：改内置演示源（不动外部程序）

1. 浏览器打开 `https://logic-yjb.top:8443/`（Node-RED 编辑器，用 `water` 口令）
2. 双击 **`站点清单（在这里加站点）`** 节点（change 节点，画布下部偏左）
3. 在规则里编辑这段 JSON 数组，加一条即可：

```json
[
  {"code": "ST-RV-001", "base": {"ph": 7.2, "do": 6.8, "tb": 12,  "nh": 0.42, "wt": 18.3}},
  {"code": "ST-LK-002", "base": {"ph": 8.1, "do": 5.4, "tb": 85,  "nh": 1.10, "wt": 21.0}},
  {"code": "ST-DW-001", "base": {"ph": 7.0, "do": 7.8, "tb": 2,   "nh": 0.18, "wt": 16.2}},
  {"code": "ST-RS-003", "base": {"ph": 7.6, "do": 6.4, "tb": 28,  "nh": 0.66, "wt": 19.8}}
]
```

4. 点右上角 **Deploy**（`inj-stations` 会在部署后重新写入清单，10 秒内开始轮转）

字段含义：`code` 站点编号（规则 `ST-{RV|LK|RS|DW}-{3位}`，RV 河道 / LK 湖泊 / RS 水库 / DW 饮用水源地）；`base` 是该站的基准值，`ph` 酸碱度、`do` 溶解氧、`tb` 浊度、`nh` 氨氮、`wt` 水温，运行时会在此基础上加随机波动。

> 没有「基线值」也可以只给 `code`，此时 `base` 为 undefined，生成的指标是 `NaN`——所以**必须写全 base**。

### 方式三：接入成员 A 的模拟器

模拟器就绪后，双击 `演示数据（10s，接真实模拟器时禁用）` 节点 → **Disable**，避免两路同时发；站点清单改由模拟器/站点档案提供。

### 注意：图表目前不区分站点

表格能自动分站点，但**趋势折线是按「指标」聚合的**：`pH` 一条线里混了所有站点的值。3 个站点轮转时这条线会在 7.2 / 8.1 之间来回跳。

- 只看单站时：把演示清单暂时改成只留一个站点
- 需要"多站点同期对比"：得给图表加站点筛选下拉，或改成 `站点-指标` 组合序列（后者会有 5×N 条线，建议配合筛选）

## 9. EMQX 控制台入口

看板顶部「快捷入口」里的链接指向 `https://logic-yjb.top:8444/`，由 nginx 反代到 `127.0.0.1:18083`（配置文件 `/etc/nginx/sites-available/emqx-dashboard`）。

- **只有一道登录**：EMQX 的 `admin` + `/opt/emqx-deploy/.env` 里的密码
- 早期版本在 8444 上叠了 nginx Basic Auth（`water`），导致"两道门两套密码"极易输错，已移除；`/api/v5/login` 改为 nginx 限流 12 次/分钟防爆破
- 不想暴露 8444：停用该 site，改用 SSH 隧道 `ssh -L 18083:127.0.0.1:18083 root@121.199.68.192`，此时应禁用 `md-link-emqx` 节点
