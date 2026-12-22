package com.watermonitor.ingest;

import com.watermonitor.common.event.ParseIssueListener;
import com.watermonitor.common.event.ProcessedRecordListener;
import com.watermonitor.common.model.ProcessedRecord;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.parse.ParseIssue;
import com.watermonitor.common.parse.ParseIssueLevel;
import com.watermonitor.common.parse.ParseResult;
import com.watermonitor.common.parse.StationValidator;
import com.watermonitor.common.pipeline.RecordProcessor;
import com.watermonitor.ingest.manual.ManualEntryHandler;
import com.watermonitor.ingest.manual.ManualEntryHandlerImpl;
import com.watermonitor.ingest.manual.ManualEntryRequest;
import com.watermonitor.ingest.monitor.OnlineMonitor;
import com.watermonitor.ingest.monitor.OnlineMonitorImpl;
import com.watermonitor.ingest.mqtt.MqttConfig;
import com.watermonitor.ingest.mqtt.MqttSubscriber;
import com.watermonitor.ingest.mqtt.MqttSubscriberImpl;
import com.watermonitor.ingest.parse.MessageParser;
import com.watermonitor.ingest.parse.MessageParserImpl;
import com.watermonitor.ingest.simulate.SensorSimulator;
import com.watermonitor.ingest.simulate.SensorSimulatorImpl;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 数据接入门面实现（成员 A 对全组暴露的唯一入口）。
 *
 * <p>内部串联：MQTT 订阅 + 报文解析 + 手动录入 + 在线状态；合法记录交给注入的
 * {@link RecordProcessor}（集成层把 B2 判定 + B3 告警串起来），最后以
 * {@link ProcessedRecord} 广播给 C 持久化/刷新。</p>
 *
 * <p>典型接线（集成层 main）：</p>
 * <pre>{@code
 * DataIngestServiceImpl ingest = new DataIngestServiceImpl();
 * ingest.setRecordProcessor(record -> {
 *     JudgeResult result = judgeService.judge(record);
 *     List<AlertRecord> alerts = alarmEngine.handle(record, result);
 *     return new ProcessedRecord(record, result, alerts, LocalDateTime.now());
 * });
 * ingest.addProcessedListener(processed -> {
 *     persistence.appendRecord(processed.getRecord());
 *     processed.getNewAlerts().forEach(persistence::appendAlert);
 *     mainFrame.refresh();
 * });
 * // 站点存在性校验接 B1 档案
 * ingest.setStationValidator(stationArchiveService::exists);
 * ingest.start();
 * }</pre>
 *
 * @since 1.0
 */
public class DataIngestServiceImpl implements DataIngestService {

    private static final Logger LOGGER = Logger.getLogger(DataIngestServiceImpl.class.getName());

    private final MessageParser parser;
    private final MqttSubscriber subscriber;
    private final OnlineMonitor onlineMonitor;
    private final ManualEntryHandler manualEntryHandler;
    private final SensorSimulator simulator;

    private final List<ProcessedRecordListener> processedListeners = new CopyOnWriteArrayList<>();
    private final List<ParseIssueListener> issueListeners = new CopyOnWriteArrayList<>();

    private volatile RecordProcessor recordProcessor;
    private volatile boolean started;

    public DataIngestServiceImpl() {
        this(new MqttConfig());
    }

    public DataIngestServiceImpl(MqttConfig mqttConfig) {
        this.parser = new MessageParserImpl();
        this.subscriber = new MqttSubscriberImpl(mqttConfig);
        this.subscriber.setMessageParser(parser);
        this.subscriber.addRecordListener(this::handleRecord);
        this.subscriber.addParseIssueListener(this::handleIssue);
        this.onlineMonitor = new OnlineMonitorImpl();
        this.manualEntryHandler = new ManualEntryHandlerImpl(parser);
        this.simulator = new SensorSimulatorImpl();
    }

    @Override
    public synchronized void start() {
        if (started) {
            return;
        }
        if (recordProcessor == null) {
            throw new IllegalStateException("启动前必须先 setRecordProcessor 注入 B2+B3 集成实现");
        }
        try {
            subscriber.connect();
        } catch (RuntimeException ex) {
            // EMQX 未就绪时不阻断启动：模拟器、手动录入与在线状态仍可用，isMqttConnected() 反映真实状态。
            LOGGER.log(Level.WARNING, "MQTT 连接失败，数据链路以非订阅模式启动：" + ex.getMessage(), ex);
        }
        onlineMonitor.start();
        simulator.start();
        started = true;
    }

    @Override
    public synchronized void stop() {
        simulator.stop();
        onlineMonitor.stop();
        subscriber.disconnect();
        started = false;
    }

    @Override
    public boolean isMqttConnected() {
        return subscriber.isConnected();
    }

    @Override
    public ParseResult submitManual(ManualEntryRequest request) {
        ParseResult result = manualEntryHandler.submit(request);
        for (ParseIssue issue : result.getIssues()) {
            if (issue.getLevel() != ParseIssueLevel.INFO) {
                handleIssue(issue);
            }
        }
        if (result.isAccepted() && result.getRecord() != null) {
            handleRecord(result.getRecord());
        }
        return result;
    }

    @Override
    public void setRecordProcessor(RecordProcessor processor) {
        this.recordProcessor = processor;
    }

    @Override
    public void addProcessedListener(ProcessedRecordListener listener) {
        if (listener != null) {
            processedListeners.add(listener);
        }
    }

    @Override
    public void addParseIssueListener(ParseIssueListener listener) {
        if (listener != null) {
            issueListeners.add(listener);
        }
    }

    @Override
    public OnlineMonitor getOnlineMonitor() {
        return onlineMonitor;
    }

    @Override
    public SensorSimulator getSimulator() {
        return simulator;
    }

    /** 接入 B1 档案做 E07 站点存在性校验（可选；联调期可暂不接入）。 */
    public void setStationValidator(StationValidator validator) {
        parser.setStationValidator(validator);
    }

    /** 暴露解析器，便于联调期注入时钟/去重缓存等。 */
    public MessageParser getMessageParser() {
        return parser;
    }

    /** 暴露订阅客户端，便于注入自定义 MQTT 参数。 */
    public MqttSubscriber getMqttSubscriber() {
        return subscriber;
    }

    private void handleRecord(WaterQualityRecord record) {
        onlineMonitor.onRecord(record);
        RecordProcessor processor = recordProcessor;
        if (processor != null) {
            ProcessedRecord processed = processor.process(record);
            for (ProcessedRecordListener listener : processedListeners) {
                listener.onProcessed(processed);
            }
        }
    }

    private void handleIssue(ParseIssue issue) {
        for (ParseIssueListener listener : issueListeners) {
            listener.onIssue(issue);
        }
    }
}
