package com.watermonitor.common.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 一条监测记录完成“判定 + 告警”后的处理结果，是 A 的数据接入门面
 * 向 C 的持久化/界面广播的事件。
 *
 * <p>处理顺序在 {@code RecordProcessor} 实现中固定为：
 * B2 判定 → B3 告警 → 组装本事件 → 通知监听者（C 持久化/界面刷新）。</p>
 *
 * @since 1.0
 */
public class ProcessedRecord {

    private WaterQualityRecord record;
    private JudgeResult judgeResult;
    private List<AlertRecord> newAlerts = new ArrayList<>();
    private LocalDateTime processedAt;

    public ProcessedRecord() {
    }

    public ProcessedRecord(WaterQualityRecord record, JudgeResult judgeResult,
                           List<AlertRecord> newAlerts, LocalDateTime processedAt) {
        this.record = record;
        this.judgeResult = judgeResult;
        this.newAlerts = newAlerts == null ? new ArrayList<>() : new ArrayList<>(newAlerts);
        this.processedAt = processedAt;
    }

    public WaterQualityRecord getRecord() {
        return record;
    }

    public void setRecord(WaterQualityRecord record) {
        this.record = record;
    }

    public JudgeResult getJudgeResult() {
        return judgeResult;
    }

    public void setJudgeResult(JudgeResult judgeResult) {
        this.judgeResult = judgeResult;
    }

    /** 本条记录新触发的告警，可能为空；已存在告警的升级也通过本列表返回新告警。 */
    public List<AlertRecord> getNewAlerts() {
        return newAlerts;
    }

    public void setNewAlerts(List<AlertRecord> newAlerts) {
        this.newAlerts = newAlerts == null ? new ArrayList<>() : new ArrayList<>(newAlerts);
    }

    public LocalDateTime getProcessedAt() {
        return processedAt;
    }

    public void setProcessedAt(LocalDateTime processedAt) {
        this.processedAt = processedAt;
    }
}
