package com.watermonitor.presentation.storage;

import com.watermonitor.common.model.AlertRecord;
import com.watermonitor.common.model.DisposalRecord;
import com.watermonitor.common.model.SamplingDevice;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.model.WaterStation;
import com.watermonitor.judge.standard.WaterQualityStandard;

import java.nio.file.Path;
import java.util.List;

/**
 * 本地文件持久化服务（成员 C，任务书功能 12）。
 *
 * <h2>它负责什么</h2>
 * <p>把六类业务数据落到本地文件，启动时再读回来。它是 C 的“存储层”，
 * B1/B3 不直接 import 它，而是通过监听器让集成层调用本接口，避免业务模块依赖文件格式。</p>
 *
 * <h2>文件布局（由 {@link StorageLayout} 冻结）</h2>
 * <pre>
 * data/
 * ├── stations.json     站点档案（JSON 数组）
 * ├── devices.json      设备档案（JSON 数组）
 * ├── records.jsonl     监测记录（JSON Lines，一行一条，只追加）
 * ├── standards.json    四类水体标准（JSON 数组）
 * ├── alerts.json       告警 + 快照 + 升级链（JSON 数组）
 * └── disposals.json    处置记录（JSON 数组）
 * </pre>
 *
 * <h2>启动加载顺序（推荐）</h2>
 * <ol>
 *     <li>standards → 判定规则先就绪；</li>
 *     <li>stations → 档案先就绪；</li>
 *     <li>devices → 设备归属站点；</li>
 *     <li>records → 历史监测数据；</li>
 *     <li>alerts → 告警快照；</li>
 *     <li>disposals → 最后加载，按 alertId 挂回告警。</li>
 * </ol>
 *
 * <h2>Jackson 配置建议</h2>
 * <pre>{@code
 * ObjectMapper mapper = new ObjectMapper()
 *         .registerModule(new JavaTimeModule())
 *         .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
 *         .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
 * // LocalDateTime 必须按 StorageLayout.DATE_TIME_PATTERN 输出，
 * // 否则默认会写成数组 [2026,11,28,14,9,32]，与报文格式不一致。
 * }</pre>
 * <p>未知字段忽略，保证旧版本文件能被新版本读取；时间格式统一
 * {@link StorageLayout#DATE_TIME_PATTERN}。</p>
 *
 * <h2>原子写</h2>
 * <p>JSON 数组类文件不要直接覆盖原文件，先写同目录临时文件，再原子替换：</p>
 * <pre>{@code
 * Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
 * mapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), data);
 * Files.move(tmp, target,
 *         StandardCopyOption.REPLACE_EXISTING,
 *         StandardCopyOption.ATOMIC_MOVE);
 * }</pre>
 * <p>这样断电最多丢最后一次写入，不会留下半截 JSON。</p>
 *
 * <h2>JSON Lines 追加</h2>
 * <p>{@link #appendRecord} 只追加一行，不重写整个文件：</p>
 * <pre>{@code
 * String line = mapper.writeValueAsString(record) + System.lineSeparator();
 * Files.writeString(recordsFile, line, StandardCharsets.UTF_8,
 *         StandardOpenOption.CREATE, StandardOpenOption.APPEND);
 * }</pre>
 *
 * <h2>线程安全</h2>
 * <p>MQTT 回调线程、Swing 事件线程、定时刷新可能同时读写。所有写方法必须串行化：
 * 简单做法是给写操作加 {@code synchronized} 或 {@code ReentrantLock}；
 * 记录追加与告警重写共用一把锁，避免两个线程同时改同一个文件。</p>
 *
 * <h2>异常处理</h2>
 * <p>文件不存在视为“首次启动”，返回空列表；文件存在但 JSON 损坏时抛
 * {@link com.watermonitor.common.exception.PersistenceException}，消息里带文件名，
 * 不要静默丢数据。界面捕获后提示用户修复或备份。</p>
 *
 * <h2>常见错误</h2>
 * <ul>
 *     <li>每次追加记录都重写整个 records 文件，数据一多就卡；</li>
 *     <li>直接覆盖 alerts.json，写到一半异常导致文件损坏；</li>
 *     <li>忘记注册 JavaTimeModule，读回时 LocalDateTime 解析失败；</li>
 *     <li>loadAll 时 disposals 先于 alerts 加载，挂不回去；</li>
 *     <li>在 MQTT 回调线程直接做全量写盘，阻塞订阅；建议交给单线程写队列。</li>
 * </ul>
 *
 * @since 1.0
 */
public interface PersistenceService {

    /**
     * 启动时一次性加载全部数据。
     *
     * <p>文件不存在返回空快照；文件损坏抛 {@code PersistenceException}。
     * 返回的列表已按各文件内容组装，处置记录会尝试挂到对应告警上。</p>
     */
    SystemSnapshot loadAll();

    /**
     * 全量保存（首次初始化、数据修复、报告归档时使用）。
     *
     * <p>按“standards → stations → devices → records → alerts → disposals”
     * 顺序写，每个文件内部使用临时文件 + 原子替换。</p>
     */
    void saveAll(SystemSnapshot snapshot);

    List<WaterStation> loadStations();

    /** 全量重写 stations.json；站点增删改后调用。 */
    void saveStations(List<WaterStation> stations);

    List<SamplingDevice> loadDevices();

    /** 全量重写 devices.json；设备增删改后调用。 */
    void saveDevices(List<SamplingDevice> devices);

    List<WaterQualityRecord> loadRecords();

    /** 全量重写 records.jsonl；仅用于导入/修复，日常用 {@link #appendRecord}。 */
    void saveRecords(List<WaterQualityRecord> records);

    /**
     * 追加一条监测记录（JSON Lines），供实时接入使用。
     *
     * <p>必须 flush，保证界面刷新后立刻能在文件里看到；写失败抛
     * {@code PersistenceException}。</p>
     */
    void appendRecord(WaterQualityRecord record);

    List<WaterQualityStandard> loadStandards();

    /** 全量重写 standards.json；B2 保存标准后由监听器调用。 */
    void saveStandards(List<WaterQualityStandard> standards);

    List<AlertRecord> loadAlerts();

    /** 全量重写 alerts.json；批量修复/归档时使用。 */
    void saveAlerts(List<AlertRecord> alerts);

    /**
     * 新告警追加。
     *
     * <p>alerts.json 是数组，实现需要“读现有列表 → 追加 → 原子重写”。
     * 与 {@link #updateAlert} 共用同一把写锁，避免并发丢告警。</p>
     */
    void appendAlert(AlertRecord alert);

    /**
     * 告警状态/处置信息变化后更新。
     *
     * <p>按 {@code alertId} 找到并替换；找不到时按新告警追加，保证
     * 应用重启期间产生、但未加载到内存的告警不会丢。</p>
     */
    void updateAlert(AlertRecord alert);

    List<DisposalRecord> loadDisposals();

    /** 全量重写 disposals.json；处置登记后调用。 */
    void saveDisposals(List<DisposalRecord> disposals);

    /** 把缓冲区刷盘；未实现缓冲时可为空操作。 */
    void flush();

    /** 数据目录，默认 {@link StorageLayout#DEFAULT_DATA_DIRECTORY}。 */
    Path getDataDirectory();
}
