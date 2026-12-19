package com.watermonitor.ingest;

import com.watermonitor.common.event.ParseIssueListener;
import com.watermonitor.common.event.ProcessedRecordListener;
import com.watermonitor.common.parse.ParseResult;
import com.watermonitor.common.pipeline.RecordProcessor;
import com.watermonitor.ingest.manual.ManualEntryRequest;
import com.watermonitor.ingest.monitor.OnlineMonitor;
import com.watermonitor.ingest.simulate.SensorSimulator;

/**
 * 数据接入门面（成员 A 对全组暴露的唯一入口）。
 *
 * <p>内部串联：MQTT 订阅 + 报文解析 + 手动录入 + 在线状态，再把合法记录交给
 * {@link RecordProcessor}（集成层注入 B2+B3），最后以
 * {@link com.watermonitor.common.model.ProcessedRecord} 广播给 C。</p>
 *
 * <p>典型接线：</p>
 * <pre>{@code
 * DataIngestService ingest = ...;
 * ingest.setRecordProcessor(record -> {
 *     JudgeResult result = judgeService.judge(record);
 *     List<AlertRecord> alerts = alarmEngine.handle(record, result);
 *     // 回填 record 的 category/exceeded/exceedItems
 *     return new ProcessedRecord(record, result, alerts, LocalDateTime.now());
 * });
 * ingest.addProcessedListener(processed -> {
 *     persistence.appendRecord(processed.getRecord());
 *     processed.getNewAlerts().forEach(persistence::appendAlert);
 *     mainFrame.refresh();
 * });
 * ingest.start();
 * }</pre>
 *
 * @since 1.0
 */
public interface DataIngestService {

    /** 启动 MQTT 订阅与在线状态扫描；调用前必须先 {@link #setRecordProcessor}。 */
    void start();

    void stop();

    boolean isMqttConnected();

    /**
     * 手动录入入口，走与 MQTT 完全相同的解析与处理管道。
     *
     * @return 解析结果；界面可据此提示量程/重复/站点不存在等失败原因
     */
    ParseResult submitManual(ManualEntryRequest request);

    /** 注入 B2+B3 的集成实现，必须在 {@link #start()} 前调用。 */
    void setRecordProcessor(RecordProcessor processor);

    /** 记录完成判定/告警后的事件，C 用于持久化与界面刷新。 */
    void addProcessedListener(ProcessedRecordListener listener);

    /** 报文校验异常事件，C 用于异常日志展示。 */
    void addParseIssueListener(ParseIssueListener listener);

    OnlineMonitor getOnlineMonitor();

    SensorSimulator getSimulator();
}
