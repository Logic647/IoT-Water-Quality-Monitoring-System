package com.watermonitor.ingest;

import com.watermonitor.common.event.ParseIssueListener;
import com.watermonitor.common.event.ProcessedRecordListener;
import com.watermonitor.common.exception.MqttConnectionException;
import com.watermonitor.common.model.ProcessedRecord;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.parse.ParseIssue;
import com.watermonitor.common.parse.ParseResult;
import com.watermonitor.common.pipeline.RecordProcessor;
import com.watermonitor.ingest.manual.ManualEntryHandler;
import com.watermonitor.ingest.manual.ManualEntryHandlerImpl;
import com.watermonitor.ingest.manual.ManualEntryRequest;
import com.watermonitor.ingest.monitor.OnlineMonitor;
import com.watermonitor.ingest.mqtt.MqttSubscriber;
import com.watermonitor.ingest.mqtt.MqttSubscriberImpl;
import com.watermonitor.ingest.parse.MessageParser;
import com.watermonitor.ingest.simulate.SensorSimulator;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * {@link DataIngestService} 默认实现（成员 A 对外唯一门面）。
 *
 * <p>串联：MQTT 订阅 / 本地回环仿真 / 手动录入 → {@link MessageParser} →
 * {@link OnlineMonitor} → {@link RecordProcessor}(B2+B3) → {@link ProcessedRecordListener}(C)。</p>
 *
 * <p>内置最近 300 条解析问题缓存（E01–E07 / W01–W03 / D01），供界面异常日志页实时查阅；
 * 当 EMQX 未连接或配置为本地回环模式时，明确记录连接状态与失败原因，不做静默降级。</p>
 */
public final class DataIngestServiceImpl implements DataIngestService {

    private static final int MAX_RECENT_ISSUES = 300;

    private final MessageParser parser;
    private final MqttSubscriber subscriber;
    private final OnlineMonitor onlineMonitor;
    private final SensorSimulator simulator;
    private final ManualEntryHandler manualEntryHandler;
    private final boolean localLoopbackEnabled;

    private final List<ProcessedRecordListener> processedListeners = new CopyOnWriteArrayList<>();
    private final List<ParseIssueListener> issueListeners = new CopyOnWriteArrayList<>();
    private final Deque<ParseIssue> recentIssues = new ArrayDeque<>();

    private volatile RecordProcessor recordProcessor;
    private volatile boolean started;
    private volatile String mqttStatusMessage = "未启动";

    public DataIngestServiceImpl(MessageParser parser,
                                 MqttSubscriber subscriber,
                                 OnlineMonitor onlineMonitor,
                                 SensorSimulator simulator,
                                 boolean localLoopbackEnabled) {
        this.parser = Objects.requireNonNull(parser, "parser 不能为空");
        this.subscriber = subscriber;
        this.onlineMonitor = Objects.requireNonNull(onlineMonitor, "onlineMonitor 不能为空");
        this.simulator = simulator;
        this.manualEntryHandler = new ManualEntryHandlerImpl(parser);
        this.localLoopbackEnabled = localLoopbackEnabled && simulator != null;

        if (this.subscriber != null) {
            this.subscriber.setMessageParser(parser);
            this.subscriber.addRecordListener(this::handleAcceptedRecord);
            this.subscriber.addParseIssueListener(this::recordAndBroadcastIssue);
        }

        if (this.localLoopbackEnabled) {
            this.simulator.addPublishListener((topic, payload, publishedAt) ->
                    ingestRawPayload(topic, payload));
        }
    }

    @Override
    public synchronized void start() {
        if (recordProcessor == null) {
            throw new IllegalStateException("必须先通过 setRecordProcessor 注入处理管道再调用 start()");
        }
        if (started) {
            return;
        }
        onlineMonitor.start();
        if (subscriber != null) {
            try {
                subscriber.connect();
                mqttStatusMessage = "已连接 " + subscriber.getConfig().getBrokerUrl();
            } catch (MqttConnectionException e) {
                mqttStatusMessage = "MQTT 连接失败：" + e.getMessage();
                if (!localLoopbackEnabled) {
                    onlineMonitor.stop();
                    throw e;
                }
                System.err.println("[DataIngest] " + mqttStatusMessage + "（已启用本地仿真回环模式）");
            }
        } else {
            mqttStatusMessage = localLoopbackEnabled
                    ? "本地回环模式（未配置 MQTT Broker）"
                    : "未启用 MQTT（等待外部转发或人工监测接入）";
        }
        started = true;
    }

    @Override
    public synchronized void stop() {
        started = false;
        if (simulator != null) {
            simulator.stop();
        }
        if (subscriber != null) {
            subscriber.disconnect();
        }
        onlineMonitor.stop();
        mqttStatusMessage = "已停止";
    }

    @Override
    public boolean isMqttConnected() {
        return subscriber != null && subscriber.isConnected();
    }

    /** 返回明确的 MQTT 状态或失败原因（供前端状态条透明展示）。 */
    public String getMqttStatusMessage() {
        if (subscriber instanceof MqttSubscriberImpl impl && impl.getLastError() != null && !impl.isConnected()) {
            return "MQTT 未连接：" + impl.getLastError();
        }
        return mqttStatusMessage;
    }

    public boolean isLocalLoopbackEnabled() {
        return localLoopbackEnabled;
    }

    /** 统一处理原始 (topic, payload)（供本地回环仿真、测试或重放调用）。 */
    public ParseResult ingestRawPayload(String topic, String payload) {
        ParseResult result = parser.parse(topic, payload);
        for (ParseIssue issue : result.getIssues()) {
            recordAndBroadcastIssue(issue);
        }
        if (result.isAccepted() && result.getRecord() != null) {
            handleAcceptedRecord(result.getRecord());
        }
        return result;
    }

    @Override
    public ParseResult submitManual(ManualEntryRequest request) {
        ParseResult result = manualEntryHandler.submit(request);
        for (ParseIssue issue : result.getIssues()) {
            recordAndBroadcastIssue(issue);
        }
        if (result.isAccepted() && result.getRecord() != null) {
            handleAcceptedRecord(result.getRecord());
        }
        return result;
    }

    @Override
    public void setRecordProcessor(RecordProcessor processor) {
        this.recordProcessor = Objects.requireNonNull(processor, "processor 不能为空");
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

    public MessageParser getMessageParser() {
        return parser;
    }

    /** 获取最近解析异常/警告日志（按最新在前排序）。 */
    public List<ParseIssue> listRecentIssues() {
        synchronized (recentIssues) {
            return new ArrayList<>(recentIssues);
        }
    }

    private void handleAcceptedRecord(WaterQualityRecord record) {
        onlineMonitor.onRecord(record);
        RecordProcessor processor = this.recordProcessor;
        if (processor == null) {
            throw new IllegalStateException("RecordProcessor 未注入，无法处理记录");
        }
        ProcessedRecord processed = processor.process(record);
        for (ProcessedRecordListener listener : processedListeners) {
            try {
                listener.onProcessed(processed);
            } catch (RuntimeException e) {
                System.err.println("ProcessedRecordListener 异常：" + e.getMessage());
            }
        }
    }

    private void recordAndBroadcastIssue(ParseIssue issue) {
        if (issue == null) {
            return;
        }
        synchronized (recentIssues) {
            recentIssues.addFirst(issue);
            while (recentIssues.size() > MAX_RECENT_ISSUES) {
                recentIssues.removeLast();
            }
        }
        for (ParseIssueListener listener : issueListeners) {
            try {
                listener.onIssue(issue);
            } catch (RuntimeException e) {
                System.err.println("ParseIssueListener 异常：" + e.getMessage());
            }
        }
    }
}
