# B3 + C 实现指南（带注释版）

> 面向：负责 **B3 告警与排名**、**C 展示与存储** 的同学
> 目标：不读完整个项目，也能知道每个接口“为什么这样设计、实现时先写什么、哪里容易错”
> 配套：[接口契约](接口契约.md) ｜ [报文格式规范](报文格式规范.md) ｜ [五人分工方案](../五人分工方案.md)

---

## 0. 先看整体数据流

```
A 解析出一条记录
      │ WaterQualityRecord（原始五项指标）
      ▼
B2 JudgeService.judge(record)
      │ JudgeResult（类别/是否超标/超标因子/评分）
      ▼
B3 AlarmEngine.handle(record, result)
      │ List<AlertRecord>（本条新产生的告警，可能为空）
      ▼
集成层组装 ProcessedRecord
      │
      ├──> C 内存仓库：记录表、趋势图、统计
      └──> C PersistenceService：records.jsonl、alerts.json

C StatisticsService.stationScores()
      │ List<StationScore>（纯分数，不含名次）
      ▼
B3 RankingService.rank(scores)
      │ List<RankingItem>（含名次/并列标记）
      ▼
C 排名表格 / CSV / 月报
```

记住两条边界：

- **B3 不写文件**：告警变化通过 `AlertListener` 告诉 C，由 C 持久化。
- **C 不算名次**：C 只算 `score`，名次规则在 B3，报告里分开写。

---

## 1. B3：告警与排名

### 1.1 三个类的关系

| 类 | 一句话 | 输入 | 输出 |
|---|---|---|---|
| `ConsecutiveExceedCounter` | 数连续超标了几条 | 站点 + 是否超标 | 当前连续条数 |
| `AlarmEngine` | 决定建不建、建一般还是严重、怎么确认/处置 | 记录 + 判定结果 | 新告警列表、告警状态 |
| `RankingService` | 按分数排名 | C 的 `StationScore` 列表 | `RankingItem` 列表 |

`ScoreRankingComparator` 是 `RankingService` 的排序工具，不单独对外。

### 1.2 `ConsecutiveExceedCounter` 怎么实现

内部只需要一个 `ConcurrentHashMap<String, Integer>`：

```java
public final class ConsecutiveExceedCounterImpl implements ConsecutiveExceedCounter {
    private final Map<String, Integer> counts = new ConcurrentHashMap<>();

    @Override
    public int onResult(String stationCode, boolean exceeded) {
        if (!exceeded) {
            counts.put(stationCode, 0);      // 正常数据清零
            return 0;
        }
        return counts.merge(stationCode, 1, Integer::sum);
    }

    @Override
    public int currentCount(String stationCode) {
        return counts.getOrDefault(stationCode, 0);
    }

    @Override
    public void reset(String stationCode) {
        counts.put(stationCode, 0);
    }

    @Override
    public void resetAll() {
        counts.clear();
    }
}
```

要点：

- 正常数据要 **置 0**，不是 `remove`。这样 `currentCount` 能区分“没有数据”和“刚恢复”。
- 用 `merge` 保证并发安全；MQTT 回调和手动录入可能同时到。
- 计数只按站点，不按设备。

单元测试：

```
超/超/超/正常/超 -> 1,2,3,0,1
A 站超 2 条、B 站正常 -> A=2, B=0
```

### 1.3 `AlarmEngine.handle` 怎么实现

推荐流程（伪代码）：

```java
@Override
public List<AlertRecord> handle(WaterQualityRecord record, JudgeResult result) {
    String code = record.getStationCode();

    // 1. 未超标：清零，直接返回
    if (!result.isExceeded()) {
        counter.onResult(code, false);
        return List.of();
    }

    // 2. 超标：先加计数
    int count = counter.onResult(code, true);

    // 3. 建告警（快照必须复制）
    AlertRecord alert = new AlertRecord();
    alert.setAlertId(nextAlertId());
    alert.setStationCode(code);
    alert.setStationName(lookupStationName(code));
    alert.setTriggerTime(record.getCollectTime());
    alert.setConsecutiveCount(count);
    alert.setTriggerRecord(copyForSnapshot(record));
    alert.setJudgeSnapshot(copyForSnapshot(result));
    alert.setExceedItems(new ArrayList<>(result.getExceedItems()));
    alert.setStatus(AlertStatus.PENDING_CONFIRM);
    alert.setCreateTime(LocalDateTime.now());

    // 4. 连续 3 条升级为严重
    if (count >= 3) {
        alert.setLevel(AlertLevel.SEVERE);
        AlertRecord parent = findLatestActiveGeneral(code);
        if (parent != null) {
            alert.setParentAlertId(parent.getAlertId());
            alert.setRootAlertId(parent.getRootAlertId() == null
                    ? parent.getAlertId() : parent.getRootAlertId());
        }
    } else {
        alert.setLevel(AlertLevel.GENERAL);
        alert.setRootAlertId(alert.getAlertId());
    }

    // 5. 入集合 + 通知
    alerts.add(alert);
    listeners.forEach(l -> l.onAlertCreated(alert));
    return List.of(alert);
}
```

需要你补充的私有方法：

```java
private AlertRecord findLatestActiveGeneral(String stationCode) {
    return alerts.stream()
            .filter(a -> stationCode.equals(a.getStationCode()))
            .filter(a -> a.getLevel() == AlertLevel.GENERAL)
            .filter(AlertRecord::isActive)
            .max(Comparator.comparing(AlertRecord::getTriggerTime))
            .orElse(null);
}
```

**为什么第 3 条只返回严重告警，不再返回一般告警？**

任务书说“连续三条升级为严重告警”。第 3 条本身是升级事件，不是“又一条一般告警”。
如果同时建两条，界面会出现两条告警、统计也会多算，测试用例会很难解释。

**升级链怎么挂？**

```
A1 一般  parent=null  root=A1
A2 一般  parent=A1    root=A1      ← 建议一般也挂，链更完整
A3 严重  parent=A2    root=A1      ← 契约强制
```

`findLatestActiveGeneral` 只找 **未闭环** 的一般告警；已处置的告警不再参与后续升级，
这对应 `AlertRecord` 类注释里的规则。

**快照为什么必须复制？**

`record` 在集成层里还会被 `setCategory/setExceeded` 回填；如果告警直接引用它，
历史告警的“触发时指标”会跟着变。建议写一个复制方法，只复制原始字段：

```java
private WaterQualityRecord copyForSnapshot(WaterQualityRecord src) {
    WaterQualityRecord copy = new WaterQualityRecord();
    copy.setMsgId(src.getMsgId());
    copy.setStationCode(src.getStationCode());
    copy.setDeviceCode(src.getDeviceCode());
    copy.setCollectTime(src.getCollectTime());
    copy.setSource(src.getSource());
    copy.setPh(src.getPh());
    copy.setDissolvedOxygen(src.getDissolvedOxygen());
    copy.setTurbidity(src.getTurbidity());
    copy.setAmmoniaNitrogen(src.getAmmoniaNitrogen());
    copy.setWaterTemperature(src.getWaterTemperature());
    return copy;
}
```

`JudgeResult` 同理，复制标量 + 新的 `ExceedItem` 列表。

### 1.4 告警状态机

```
                 confirm(operator)                dispose(disposal)
PENDING_CONFIRM ──────────────────> CONFIRMED ──────────────────> DISPOSED
       │                                  │
       └──────── 不允许直接 dispose ───────┘
```

实现：

```java
@Override
public void confirm(String alertId, String operator) {
    AlertRecord alert = findOrThrow(alertId);
    if (!alert.getStatus().canTransitTo(AlertStatus.CONFIRMED)) {
        throw new AlertStateException(alertId, alert.getStatus(), AlertStatus.CONFIRMED);
    }
    alert.setStatus(AlertStatus.CONFIRMED);
    alert.setConfirmedBy(operator);
    alert.setConfirmTime(LocalDateTime.now());
    listeners.forEach(l -> l.onAlertUpdated(alert));
}

@Override
public void dispose(String alertId, DisposalRecord disposal) {
    AlertRecord alert = findOrThrow(alertId);
    if (!alert.getStatus().canTransitTo(AlertStatus.DISPOSED)) {
        throw new AlertStateException(alertId, alert.getStatus(), AlertStatus.DISPOSED);
    }
    disposal.setAlertId(alertId);              // 以告警为准，防止前端传错
    if (disposal.getDisposalTime() == null) {
        disposal.setDisposalTime(LocalDateTime.now());
    }
    alert.setDisposal(disposal);
    alert.setStatus(AlertStatus.DISPOSED);
    listeners.forEach(l -> l.onAlertUpdated(alert));
}
```

注意：

- 确认人不要允许空字符串；空的话记“未知”或直接拒绝。
- 处置记录不能改历史告警的 `triggerRecord/judgeSnapshot`。
- 已处置告警再次确认/处置，必须抛 `AlertStateException`，这是测试用例。

### 1.5 告警查询与线程

- `query(AlertQuery)`：所有非空条件按“与”过滤，按 `triggerTime` 倒序。
- `findActiveByStation`：只返回 `status != DISPOSED`，倒序。
- `addListener`：监听器可能在 MQTT 线程被调用，Swing 界面必须
  `SwingUtilities.invokeLater`。
- 同一站点的 `handle` 建议加锁（`synchronized (stationLock(code))` 或按站点的 `ReentrantLock`），
  避免连续第 3 条被并发拆成两个一般告警。

### 1.6 排名怎么实现

`ScoreRankingComparator` 已经写好排序；`RankingService` 只做竞赛排名：

```java
@Override
public List<RankingItem> rank(Collection<StationScore> scores) {
    if (scores == null || scores.isEmpty()) {
        return List.of();
    }
    List<StationScore> sorted = scores.stream()
            .filter(Objects::nonNull)
            .sorted(ScoreRankingComparator.INSTANCE)
            .toList();

    List<RankingItem> result = new ArrayList<>();
    int lastRank = 0;
    Double lastScore = null;

    for (int i = 0; i < sorted.size(); i++) {
        StationScore s = sorted.get(i);
        boolean tied = s.getScore() != null
                && lastScore != null
                && Double.compare(s.getScore(), lastScore) == 0;
        int rank = tied ? lastRank : i + 1;

        result.add(new RankingItem(rank, s.getStationCode(), s.getStationName(),
                s.getScore(), s.getCategory(), s.getSampleCount(), tied));

        lastRank = rank;
        lastScore = s.getScore();
    }
    return result;
}
```

名次只由 `score` 决定；同分即并列，后续跳号：

```
分数：95, 90, 90, 80, null
名次： 1,  2,  2,  4,  5
tied： F,  T,  T,  F,  F
```

`ScoreRankingComparator` 里的“样本数多者先展示、站点编号升序”只影响同分站点的
**展示顺序**，不影响名次。这一点报告里要写清楚。

---

## 2. C：展示与存储

### 2.1 C 的内存结构建议

启动时：

```
PersistenceService.loadAll() -> SystemSnapshot
        │
        ├── List<WaterStation>      -> 左侧站点列表
        ├── List<SamplingDevice>    -> 设备面板
        ├── List<WaterQualityRecord>-> 中部数据表 / 趋势图
        ├── List<WaterQualityStandard> -> B2 标准配置
        ├── List<AlertRecord>       -> 告警列表
        └── List<DisposalRecord>    -> 处置记录
```

运行中：

- 实现 `ProcessedRecordListener`：把 `processed.getRecord()` 追加到内存记录列表，
  把 `processed.getNewAlerts()` 追加到告警列表，再 `SwingUtilities.invokeLater` 刷新表格。
- 实现 `AlertListener`：`onAlertCreated` 追加告警；`onAlertUpdated` 按 `alertId` 替换。
- 写文件只通过 `PersistenceService`，不要在界面代码里直接 `Files.write`。

### 2.2 `PersistenceService` 实现步骤

**第一步：Jackson 配置**

```java
ObjectMapper mapper = new ObjectMapper()
        .registerModule(new JavaTimeModule())
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
        .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

// LocalDateTime 统一 yyyy-MM-dd HH:mm:ss，不要用默认数组格式
SimpleModule module = new SimpleModule();
module.addSerializer(LocalDateTime.class, new LocalDateTimeSerializer(
        StorageLayout.DATE_TIME_FORMATTER));
module.addDeserializer(LocalDateTime.class, new LocalDateTimeDeserializer(
        StorageLayout.DATE_TIME_FORMATTER));
mapper.registerModule(module);
```

**第二步：读写 JSON 数组（原子写）**

```java
private <T> void writeArray(Path file, List<T> data) {
    try {
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        mapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), data);
        Files.move(tmp, file,
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE);
    } catch (IOException e) {
        throw new PersistenceException("写入失败：" + file, e);
    }
}
```

**第三步：JSON Lines 追加**

```java
@Override
public synchronized void appendRecord(WaterQualityRecord record) {
    Path file = getDataDirectory().resolve(StorageLayout.RECORDS_FILE);
    try {
        Files.createDirectories(file.getParent());
        String line = mapper.writeValueAsString(record) + System.lineSeparator();
        Files.writeString(file, line, StorageLayout.CHARSET,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    } catch (IOException e) {
        throw new PersistenceException("追加记录失败：" + file, e);
    }
}
```

**第四步：加载顺序**

```
standards -> stations -> devices -> records -> alerts -> disposals
```

- 文件不存在：返回空列表，不抛异常。
- 文件损坏：抛 `PersistenceException`，消息带文件名。
- `disposals` 最后读，按 `alertId` 挂回 `AlertRecord.disposal`。

**第五步：告警更新**

`alerts.json` 是数组，`appendAlert` 和 `updateAlert` 都是“读列表 → 改 → 原子重写”。
两个方法共用同一把写锁，避免并发丢数据。

### 2.3 `RecordQueryService` 实现

条件全部为“与”，时间闭区间，结果按 `collectTime` 倒序，再按站点编号升序稳定排序。
分页是“先过滤排序，再 skip/limit”。

```java
if (q.getExceeded() != null) {
    stream = stream.filter(r -> q.getExceeded().equals(r.getExceeded()));
}
```

不要写 `r.getExceeded() == true`，未判定记录会 NPE。

`findByKey` 直接用 `(stationCode, collectTime)` 匹配；`count` 与 `query` 用同一套过滤，
但忽略 offset/limit。

### 2.4 `StatisticsService` 实现

**单站点统计**：

```
totalCount  = 该站点记录数
exceedCount = exceeded == TRUE 的记录数
exceedRate  = totalCount == 0 ? 0 : (double) exceedCount / totalCount
指标均值/最大值 = 该指标所有实测值的算术平均/最大
```

**类别占比**：

```
分母 = category != null 的记录数
ratio = 该类别 count / 分母，分母 0 时 0
固定返回 6 个类别
```

**超标因子**：

```
分母 = exceeded == TRUE 的记录数
count = 含该因子的超标记录数（同一记录同一因子只计一次）
固定返回 5 个指标
```

**站点评分**：

```
score       = 非空 score 的算术平均；全空为 null
sampleCount = 非空 score 的记录数
category    = 该站点最后一条已判定记录的类别
```

算例：

```
3 条记录：
r1 超标 Ⅳ类 score=60 pH=8.5 DO=4.0
r2 达标 Ⅱ类 score=90 pH=7.2 DO=7.0
r3 未判定 null score=null pH=7.6 DO=6.5

total=3, exceed=1, rate=1/3≈0.333
类别占比：Ⅳ类 0.5，Ⅱ类 0.5
评分：75，sampleCount=2
```

常见错误：

- 两个 `int` 相除得 0，要先转 `double`；
- 把未判定记录算进类别分母；
- 同一条记录多个超标因子重复累加；
- 把 `score == null` 当 0 参与平均。

### 2.5 `CsvExporter` 实现

统一规则：

- UTF-8 **带 BOM**（`\uFEFF`），Excel 中文不乱码；
- 字段含逗号、双引号、换行时用双引号包住，内部双引号写两个；
- 行尾 `\r\n`；
- 导出前 `Files.createDirectories(file.getParent())`。

列顺序见接口注释。几个转换：

```
exceeded: true -> 是，false -> 否，null -> 未判定
category: WaterQualityClass.getDisplayName()，如“Ⅱ类”
source: DataSource.getDisplayName()，如“仿真/设备”
exceedRate: 0.3333 -> 33.33（百分数）
score: 保留 2 位小数，null -> 空
```

### 2.6 `MonthlyReportGenerator` 实现

月份范围用左闭右开，避免月底漏数据：

```java
LocalDateTime from = LocalDate.of(year, month, 1).atStartOfDay();
LocalDateTime to = from.plusMonths(1);
StatisticsQuery query = new StatisticsQuery(null, from, to);
```

月报建议章节：

1. 监测概况：站点数、记录数、超标数/率；
2. 站点排名：`StatisticsService.stationScores` + `RankingService.rank`；
3. 类别占比：`categoryShares`；
4. 主要超标因子：`exceedFactorStatistics`；
5. 告警与处置：`AlarmEngine.query`（时间范围同月）；
6. 典型异常记录：`RecordQueryService.query`（`exceeded=true`，取前 N 条）。

空月份也要生成文件，正文写“本月无监测数据”，不要抛异常。

---

## 3. B3 + C 联调顺序

### 3.0 直接用 `B3CModule` 接线

`com.watermonitor.integration.B3CModule` 已经把 B3/C 的实现组装好，并实现了
`RecordProcessor`、`ProcessedRecordListener`、`AlertListener`：

```java
B3CModule module = new B3CModule(
        judgeService,                                  // B2 提供
        code -> stations.findByCode(code)
                .map(WaterStation::getStationName).orElse(code), // B1 可选
        Path.of("data"));

SystemSnapshot snapshot = module.load();               // 读六类文件，恢复记录/告警
module.saveAll(snapshot);                              // 首次初始化或修复时用

ingest.setRecordProcessor(module);                     // B2 判定 → B3 告警
ingest.addProcessedListener(module);                   // 记录进内存 + records.jsonl
module.addProcessedListener(processed ->
        SwingUtilities.invokeLater(mainFrame::refresh)); // UI 刷新
```

告警落盘由 `module` 作为 `AlertListener` 自动完成：新告警写 alerts.json，
状态变化更新 alerts.json，处置时同步写 disposals.json。UI 只需要额外注册
`module.alarmEngine().addListener(...)` 刷新告警列表。

### 3.1 纯内存联调

建议按这个顺序接，不要一上来就接 MQTT：

1. **纯内存**：构造 `ConsecutiveExceedCounterImpl` + `AlarmEngineImpl`，
   用桩 `JudgeResult` 跑“超/超/超/正常”，检查告警等级、parent/root、计数。
2. **接统计**：手工放几条 `WaterQualityRecord` 到内存，跑 `StatisticsService`，
   核对超标率、类别占比、评分。
3. **接排名**：把 `stationScores` 交给 `RankingService`，核对并列与 null 分。
4. **接持久化**：`saveAll` → 重启 → `loadAll`，核对六类数据。
5. **接 MQTT**：A 的模拟器发正常/超标/连续超标，观察 C 表格、告警列表、文件。
6. **接 CSV/月报**：用第 4 步的数据导出，Excel 打开检查中文与列。

---

## 4. 测试清单（B3/C 必做）

| 编号 | 场景 | 期望 |
|---|---|---|
| B3-01 | 连续 3 条超标 | 第 1、2 条一般，第 3 条严重；parent/root 正确 |
| B3-02 | 连续 3 条后正常，再超标 | 计数 3→0→1；不误升级 |
| B3-03 | 两站交替超标 | 两站计数互不影响 |
| B3-04 | 待确认直接处置 | 抛 `AlertStateException` |
| B3-05 | 已处置再次确认/处置 | 抛 `AlertStateException` |
| B3-06 | 确认后处置 | 状态已处置，处置记录挂上 |
| B3-07 | 排名同分 | 同名次，后续跳号 |
| B3-08 | 排名 null 分 | 排最后，不参与并列 |
| C-01 | 六个文件都不存在 | 启动不报错，空列表 |
| C-02 | 写入后重启 | 六类数据恢复 |
| C-03 | 组合查询 | 条件“与”，无匹配空列表 |
| C-04 | 未判定记录 | 不计入类别占比分母 |
| C-05 | 同一记录多因子 | 每个因子只计一次 |
| C-06 | CSV 含逗号/引号 | 不串列，Excel 中文正常 |
| C-07 | 空月份月报 | 仍生成文件，写“无数据” |
| C-08 | 月份边界 | 1 号 00:00 的记录包含，下月 1 号 00:00 不包含 |

---

## 5. 常见坑汇总

### B3

- 正常数据忘记清零；
- 第 3 条同时建一般 + 严重；
- 快照引用原对象；
- 确认/处置不校验状态；
- 把离线当超标（离线是 A 的 `OnlineMonitor`，告警只看 `JudgeResult.isExceeded()`）；
- 排名把“样本数”当主排序键，或把 null 分当 0。

### C

- 用平台默认编码写文件（必须 UTF-8）；
- LocalDateTime 没注册 JavaTimeModule，读回失败；
- 直接覆盖 JSON 文件，异常时留下半截；
- 每次查询都重读文件，界面卡；
- `getExceeded() == true` 导致 NPE；
- 统计分母用错（未判定记录、总记录数 vs 超标记录数）；
- CSV 不转义逗号/引号；
- 月报用 `to = 月末 23:59:59`，漏掉毫秒级数据。

---

## 6. 已创建的实现类

这些类已经按接口建好，可直接编译运行；冒烟测试覆盖了告警升级、状态机、排名、
查询、统计、持久化、CSV 和月报：

```
alert/
├── ConsecutiveExceedCounterImpl.java   ✅ 已实现
├── AlarmEngineImpl.java                ✅ 已实现（含 restore、升级链、状态机）
└── rank/
    └── RankingServiceImpl.java         ✅ 已实现

presentation/
├── query/
│   └── RecordQueryServiceImpl.java     ✅ 已实现（内存列表 + 分页）
├── statistics/
│   └── StatisticsServiceImpl.java      ✅ 已实现（四类统计）
├── storage/
│   ├── PersistenceServiceImpl.java     ✅ 已实现（六类文件 + 原子写 + JSONL）
│   └── JsonMapperFactory.java          ✅ 已实现（LocalDateTime 格式）
├── export/
│   └── CsvExporterImpl.java            ✅ 已实现（BOM + CSV 转义）
├── report/
│   └── MonthlyReportGeneratorImpl.java ✅ 已实现（Markdown 月报）
└── ui/
    ├── MainFrame.java                  ✅ 已实现（三区布局 + 菜单）
    ├── StationListPanel.java           ✅ 已实现（站点/在线状态，离线置顶）
    ├── QueryPanel.java                 ✅ 已实现（组合查询）
    ├── RecordTableModel.java           ✅ 已实现（记录表）
    ├── TrendChartPanel.java            ✅ 已实现（Java2D 趋势图）
    ├── CategoryPiePanel.java           ✅ 已实现（Java2D 饼图）
    ├── StatisticsPanel.java            ✅ 已实现（统计 + 排名表）
    ├── AlertPanel.java                 ✅ 已实现（确认/处置）
    ├── DisposalDialog.java             ✅ 已实现（处置登记）
    └── ManualEntryDialog.java          ✅ 已实现（手动录入）

integration/
└── B3CModule.java                      ✅ 已实现（B3+C 组装、事件落盘）
```

启动界面只需要把 A/B1/B2 的实现与 `B3CModule` 接起来：

```java
B3CModule module = new B3CModule(judgeService, stationNameResolver, Path.of("data"));
module.load();

ingest.setRecordProcessor(module);
ingest.addProcessedListener(module);
ingest.start();

SwingUtilities.invokeLater(() ->
        new MainFrame(module, onlineMonitor, stationArchive, ingest).showFrame());
```

`MainFrame` 的后三个参数允许为 `null`：没有在线状态就只显示站点；没有档案就
从记录里展示；没有数据接入服务就禁用手动录入菜单。

Swing 刷新已统一通过 `SwingUtilities.invokeLater`，服务回调不会直接碰组件。

---

## 7. 报告里可以写的设计点

- **B3**：状态机、升级链、连续计数、并发下的按站点加锁、比较器与竞赛排名；
- **C**：六类实体持久化、JSON Lines 追加 vs 原子重写、查询组合条件、统计口径、
  CSV 转义与 BOM、月报左闭右开区间；
- **B3+C 协作**：B3 只发事件不写文件，C 只做持久化不算名次，职责边界清晰。
