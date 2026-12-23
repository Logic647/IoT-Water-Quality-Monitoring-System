package com.watermonitor.integration;

import com.watermonitor.alert.AlarmEngine;
import com.watermonitor.alert.AlarmEngineImpl;
import com.watermonitor.alert.ConsecutiveExceedCounter;
import com.watermonitor.alert.ConsecutiveExceedCounterImpl;
import com.watermonitor.alert.rank.RankingService;
import com.watermonitor.alert.rank.RankingServiceImpl;
import com.watermonitor.archive.ArchiveChangeListener;
import com.watermonitor.archive.DeviceArchiveService;
import com.watermonitor.archive.StationArchiveService;
import com.watermonitor.common.event.AlertListener;
import com.watermonitor.common.event.ProcessedRecordListener;
import com.watermonitor.common.model.AlertRecord;
import com.watermonitor.common.model.DisposalRecord;
import com.watermonitor.common.model.JudgeResult;
import com.watermonitor.common.model.ProcessedRecord;
import com.watermonitor.common.model.SamplingDevice;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.model.WaterStation;
import com.watermonitor.common.pipeline.RecordProcessor;
import com.watermonitor.judge.JudgeService;
import com.watermonitor.judge.standard.StandardConfigService;
import com.watermonitor.presentation.export.CsvExporter;
import com.watermonitor.presentation.export.CsvExporterImpl;
import com.watermonitor.presentation.query.RecordQueryService;
import com.watermonitor.presentation.query.RecordQueryServiceImpl;
import com.watermonitor.presentation.report.MonthlyReportGenerator;
import com.watermonitor.presentation.report.MonthlyReportGeneratorImpl;
import com.watermonitor.presentation.statistics.StatisticsService;
import com.watermonitor.presentation.statistics.StatisticsServiceImpl;
import com.watermonitor.presentation.storage.PersistenceService;
import com.watermonitor.presentation.storage.PersistenceServiceImpl;
import com.watermonitor.presentation.storage.SystemSnapshot;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * B3 + C 的组装层（接线类）。
 *
 * <h2>它解决什么问题</h2>
 * <p>B3 和 C 各自只依赖接口，但总得有人把它们 new 出来、互相注册监听器。
 * 这个类就是唯一知道“B3 有哪些实现、C 有哪些实现”的地方；A、B1、B2 不需要
 * 认识这些实现类，只接触接口。</p>
 *
 * <h2>典型接线</h2>
 * <pre>{@code
 * B3CModule module = new B3CModule(
 *         judgeService,                       // B2 提供
 *         stationCode -> stationArchive.findByCode(stationCode)
 *                 .map(WaterStation::getStationName).orElse(stationCode), // B1 可选
 *         Path.of("data"));
 *
 * SystemSnapshot snapshot = module.load();    // 启动加载六类文件
 * // B1/B2 用自己的方式恢复 snapshot.getStations()/getStandards()
 *
 * ingest.setRecordProcessor(module);          // 记录 → B2 判定 → B3 告警
 * ingest.addProcessedListener(module);        // 记录 → 内存查询表 + records.jsonl
 * ingest.addParseIssueListener(issue -> ...); // 异常日志
 * ingest.start();
 * }</pre>
 *
 * <h2>它实现了三个接口</h2>
 * <ul>
 *     <li>{@link RecordProcessor}：给 A 的 {@code DataIngestService} 用，
 *         完成“B2 判定 → B3 告警 → 回填记录 → 组装 ProcessedRecord”；</li>
 *     <li>{@link ProcessedRecordListener}：给 A 用，把处理完的记录追加到 C 的
 *         内存查询列表，并写 records.jsonl；</li>
 *     <li>{@link AlertListener}：注册给 B3，把新告警/状态变化写 alerts.json
 *         和 disposals.json。</li>
 * </ul>
 *
 * <h2>为什么告警不在这里重复写</h2>
 * <p>{@code AlarmEngine.handle} 内部会同步触发 {@link AlertListener#onAlertCreated}，
 * 本类作为监听器已经写了一次；{@link #onProcessed} 只负责记录，不再遍历
 * {@code processed.getNewAlerts()}，否则同一告警会写两遍。</p>
 *
 * <h2>线程</h2>
 * <p>A 的 MQTT 回调线程会调 {@link #process} 和 {@link #onProcessed}；
 * B3 的告警引擎内部已加锁，C 的查询列表与文件写入也各自加锁。
 * 界面刷新仍必须由 UI 自己切回 EDT。</p>
 */
public final class B3CModule implements RecordProcessor, ProcessedRecordListener, AlertListener {

    private final JudgeService judgeService;
    private final Function<String, String> stationNameResolver;

    private final ConsecutiveExceedCounter counter;
    private final AlarmEngineImpl alarmEngine;
    private final RecordQueryServiceImpl recordQueryService;
    private final StatisticsServiceImpl statisticsService;
    private final RankingService rankingService;
    private final PersistenceService persistenceService;
    private final CsvExporterImpl csvExporter;
    private final MonthlyReportGeneratorImpl monthlyReportGenerator;
    private final List<ProcessedRecordListener> processedListeners =
            new java.util.concurrent.CopyOnWriteArrayList<>();

    private volatile SystemSnapshot lastSnapshot;

    public B3CModule(JudgeService judgeService, Path dataDirectory) {
        this(judgeService, code -> code, dataDirectory);
    }

    /**
     * 使用本地文件持久化（默认方案）。
     *
     * @param judgeService        B2 的判定服务，不能为空
     * @param stationNameResolver 站点编号 → 名称；可传 {@code code -> code}
     * @param dataDirectory       本地数据目录，如 {@code Path.of("data")}
     */
    public B3CModule(JudgeService judgeService,
                     Function<String, String> stationNameResolver,
                     Path dataDirectory) {
        this(judgeService, stationNameResolver, new PersistenceServiceImpl(dataDirectory));
    }

    /**
     * 注入自定义持久化实现（如 MySQL 版 {@code JdbcPersistenceServiceImpl}）。
     */
    public B3CModule(JudgeService judgeService,
                     Function<String, String> stationNameResolver,
                     PersistenceService persistenceService) {
        this.judgeService = Objects.requireNonNull(judgeService, "judgeService 不能为空");
        this.stationNameResolver = stationNameResolver == null ? code -> code : stationNameResolver;

        this.counter = new ConsecutiveExceedCounterImpl();
        this.alarmEngine = new AlarmEngineImpl(counter, this.stationNameResolver);
        this.recordQueryService = new RecordQueryServiceImpl(new ArrayList<>());
        this.statisticsService = new StatisticsServiceImpl(recordQueryService, this.stationNameResolver);
        this.rankingService = new RankingServiceImpl();
        this.persistenceService = Objects.requireNonNull(persistenceService, "persistenceService 不能为空");
        this.csvExporter = new CsvExporterImpl(this.stationNameResolver);
        this.monthlyReportGenerator = new MonthlyReportGeneratorImpl(
                statisticsService, rankingService, recordQueryService, alarmEngine,
                this.stationNameResolver);

        // B3 的告警变化直接由本类接收并持久化，避免 B3 反向依赖 C
        alarmEngine.addListener(this);
    }

    // ---------------------------------------------------------------------
    // 启动加载
    // ---------------------------------------------------------------------

    /**
     * 从本地文件加载六类数据，并恢复到 C 的查询列表与 B3 的告警引擎。
     *
     * <p>返回的 snapshot 同时交给 B1/B2 恢复档案与标准；本类只恢复记录与告警。</p>
     */
    public SystemSnapshot load() {
        SystemSnapshot snapshot = persistenceService.loadAll();
        recordQueryService.restore(snapshot.getRecords());
        alarmEngine.restore(snapshot.getAlerts(), snapshot.getDisposals(), snapshot.getRecords());
        lastSnapshot = snapshot;
        return snapshot;
    }

    /**
     * 绑定 B1/B2 变更监听到 C 持久化，使站点、设备、标准修改自动落盘。
     * 任意参数均可为 {@code null}（尚未接入该模块时自动跳过）。
     */
    public void bindPersistenceListeners(StationArchiveService stationArchive,
                                         DeviceArchiveService deviceArchive,
                                         StandardConfigService standardConfig) {
        if (stationArchive != null) {
            stationArchive.addListener(new ArchiveChangeListener() {
                @Override
                public void onStationChanged(WaterStation station) {
                    persistenceService.saveStations(stationArchive.findAll());
                }

                @Override
                public void onStationDeleted(String stationCode) {
                    persistenceService.saveStations(stationArchive.findAll());
                    if (deviceArchive != null) {
                        persistenceService.saveDevices(deviceArchive.findAll());
                    }
                }
            });
        }
        if (deviceArchive != null) {
            deviceArchive.addListener(new ArchiveChangeListener() {
                @Override
                public void onDeviceChanged(SamplingDevice device) {
                    persistenceService.saveDevices(deviceArchive.findAll());
                }

                @Override
                public void onDeviceDeleted(String deviceCode) {
                    persistenceService.saveDevices(deviceArchive.findAll());
                }
            });
        }
        if (standardConfig != null) {
            standardConfig.addListener(standard ->
                    persistenceService.saveStandards(standardConfig.findAll()));
        }
    }

    /** 全量保存（首次初始化/数据修复时使用）。 */
    public void saveAll(SystemSnapshot snapshot) {
        persistenceService.saveAll(snapshot);
        lastSnapshot = snapshot;
    }

    /** 最近一次 load 的快照；未加载时为空。 */
    public Optional<SystemSnapshot> lastSnapshot() {
        return Optional.ofNullable(lastSnapshot);
    }

    // ---------------------------------------------------------------------
    // RecordProcessor：B2 判定 → B3 告警
    // ---------------------------------------------------------------------

    @Override
    public ProcessedRecord process(WaterQualityRecord record) {
        Objects.requireNonNull(record, "record 不能为空");

        // 1. B2 判定
        JudgeResult result = judgeService.judge(record);

        // 2. B3 告警（内部会同步触发 AlertListener，本类负责落盘）
        List<AlertRecord> newAlerts = alarmEngine.handle(record, result);

        // 3. 回填判定结果，界面表格直接读 record 即可
        record.setCategory(result.getCategory());
        record.setExceeded(result.isExceeded());
        record.setExceedItems(result.getExceedItems());
        record.setScore(result.getScore());

        // 4. 组装事件给 C
        return new ProcessedRecord(record, result, newAlerts, LocalDateTime.now());
    }

    // ---------------------------------------------------------------------
    // ProcessedRecordListener：记录进内存 + 写 records.jsonl
    // ---------------------------------------------------------------------

    @Override
    public void onProcessed(ProcessedRecord processedRecord) {
        if (processedRecord == null || processedRecord.getRecord() == null) {
            return;
        }
        WaterQualityRecord record = processedRecord.getRecord();

        // 先入内存，界面下一次查询能立刻看到；再追加文件
        recordQueryService.addRecord(record);
        persistenceService.appendRecord(record);

        // 再广播给 UI；监听器异常不能影响接入主流程
        for (ProcessedRecordListener listener : processedListeners) {
            try {
                listener.onProcessed(processedRecord);
            } catch (RuntimeException e) {
                System.err.println("ProcessedRecordListener 异常：" + e.getMessage());
            }
        }
    }

    /** UI 注册刷新回调；回调可能在 MQTT 线程执行，Swing 界面请自行切回 EDT。 */
    public void addProcessedListener(ProcessedRecordListener listener) {
        if (listener != null) {
            processedListeners.add(listener);
        }
    }

    // ---------------------------------------------------------------------
    // AlertListener：告警/处置落盘
    // ---------------------------------------------------------------------

    @Override
    public void onAlertCreated(AlertRecord alert) {
        if (alert != null) {
            persistenceService.appendAlert(alert);
        }
    }

    @Override
    public void onAlertUpdated(AlertRecord alert) {
        if (alert == null) {
            return;
        }
        persistenceService.updateAlert(alert);
        if (alert.getDisposal() != null) {
            saveDisposal(alert.getDisposal());
        }
    }

    private synchronized void saveDisposal(DisposalRecord disposal) {
        List<DisposalRecord> disposals = new ArrayList<>(persistenceService.loadDisposals());
        disposals.removeIf(existing -> Objects.equals(
                existing.getAlertId(), disposal.getAlertId()));
        disposals.add(disposal);
        persistenceService.saveDisposals(disposals);
    }

    // ---------------------------------------------------------------------
    // 给 UI 用的只读访问器
    // ---------------------------------------------------------------------

    public JudgeService judgeService() {
        return judgeService;
    }

    public AlarmEngine alarmEngine() {
        return alarmEngine;
    }

    public ConsecutiveExceedCounter consecutiveExceedCounter() {
        return counter;
    }

    public RecordQueryService recordQueryService() {
        return recordQueryService;
    }

    public StatisticsService statisticsService() {
        return statisticsService;
    }

    public RankingService rankingService() {
        return rankingService;
    }

    public PersistenceService persistenceService() {
        return persistenceService;
    }

    public CsvExporter csvExporter() {
        return csvExporter;
    }

    public MonthlyReportGenerator monthlyReportGenerator() {
        return monthlyReportGenerator;
    }

    public Function<String, String> stationNameResolver() {
        return stationNameResolver;
    }

    public Path dataDirectory() {
        return persistenceService.getDataDirectory();
    }
}
