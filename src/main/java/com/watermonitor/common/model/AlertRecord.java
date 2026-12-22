package com.watermonitor.common.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 告警记录（任务书实体之一），由 B3 生成并维护。
 *
 * <p><b>升级链：</b>同一站点连续 3 条超标时，第 3 条生成 {@link AlertLevel#SEVERE} 告警，
 * {@code parentAlertId} 指向此前最近一条一般告警，{@code rootAlertId} 指向升级链根告警。
 * 一条告警被处置后不再参与后续升级关联。</p>
 *
 * <p><b>快照：</b>{@code triggerRecord} 与 {@code judgeSnapshot} 保存触发时的原始指标与判定结论，
 * 便于日后复核；后续标准配置变化不影响历史告警。</p>
 *
 * @since 1.0
 */
public class AlertRecord {

    private String alertId;                              // 告警唯一编号
    private String stationCode;                          // 发生告警的站点编号
    private String stationName;                          // 站点名称（冗余保存，便于列表直接显示）
    private LocalDateTime triggerTime;                   // 触发告警的时间
    private AlertLevel level;                            // 告警等级（一般 / 严重）
    private AlertStatus status = AlertStatus.PENDING_CONFIRM; // 告警状态，默认"待确认"

    /** 触发告警的监测记录快照。 */
    private WaterQualityRecord triggerRecord;

    /** 触发时的判定结论快照。 */
    private JudgeResult judgeSnapshot;

    /** 触发告警的超标因子列表，冗余保存便于列表直接展示。 */
    private List<ExceedItem> exceedItems = new ArrayList<>();

    /** 升级前的原告警 ID，一般告警为 {@code null}。 */
    private String parentAlertId;
    private String rootAlertId;                          // 升级链最根本的那条告警 ID

    /** 触发时该站点连续超标的条数。 */
    private int consecutiveCount;

    private LocalDateTime createTime;                    // 告警创建时间
    private LocalDateTime confirmTime;                   // 确认时间
    private String confirmedBy;                          // 确认人
    private DisposalRecord disposal;                     // 处置记录（处置后才有值）

    /** 无参构造：供反序列化创建空对象用。 */
    public AlertRecord() {
    }

    /** 全参构造：创建一条告警，并自动记录创建时间。 */
    public AlertRecord(String alertId, String stationCode, String stationName,
                       LocalDateTime triggerTime, AlertLevel level, AlertStatus status) {
        this.alertId = alertId;              // 告警编号
        this.stationCode = stationCode;      // 站点编号
        this.stationName = stationName;      // 站点名称
        this.triggerTime = triggerTime;      // 触发时间
        this.level = level;                  // 告警等级
        this.status = status == null ? AlertStatus.PENDING_CONFIRM : status; // 状态为空默认待确认
        this.createTime = LocalDateTime.now(); // 创建时间=当前时间
    }

    /** 是否仍未闭环（待确认或已确认）。 */
    public boolean isActive() {
        return status != null && status != AlertStatus.DISPOSED; // 只要不是"已处置"就算未闭环
    }

    public String getAlertId() {
        return alertId;
    }

    public void setAlertId(String alertId) {
        this.alertId = alertId;
    }

    public String getStationCode() {
        return stationCode;
    }

    public void setStationCode(String stationCode) {
        this.stationCode = stationCode;
    }

    public String getStationName() {
        return stationName;
    }

    public void setStationName(String stationName) {
        this.stationName = stationName;
    }

    public LocalDateTime getTriggerTime() {
        return triggerTime;
    }

    public void setTriggerTime(LocalDateTime triggerTime) {
        this.triggerTime = triggerTime;
    }

    public AlertLevel getLevel() {
        return level;
    }

    public void setLevel(AlertLevel level) {
        this.level = level;
    }

    public AlertStatus getStatus() {
        return status;
    }

    public void setStatus(AlertStatus status) {
        this.status = status;
    }

    public WaterQualityRecord getTriggerRecord() {
        return triggerRecord;
    }

    public void setTriggerRecord(WaterQualityRecord triggerRecord) {
        this.triggerRecord = triggerRecord;
    }

    public JudgeResult getJudgeSnapshot() {
        return judgeSnapshot;
    }

    public void setJudgeSnapshot(JudgeResult judgeSnapshot) {
        this.judgeSnapshot = judgeSnapshot;
    }

    public List<ExceedItem> getExceedItems() {
        return exceedItems;
    }

    public void setExceedItems(List<ExceedItem> exceedItems) {
        this.exceedItems = exceedItems == null ? new ArrayList<>() : new ArrayList<>(exceedItems);
    }

    public String getParentAlertId() {
        return parentAlertId;
    }

    public void setParentAlertId(String parentAlertId) {
        this.parentAlertId = parentAlertId;
    }

    public String getRootAlertId() {
        return rootAlertId;
    }

    public void setRootAlertId(String rootAlertId) {
        this.rootAlertId = rootAlertId;
    }

    public int getConsecutiveCount() {
        return consecutiveCount;
    }

    public void setConsecutiveCount(int consecutiveCount) {
        this.consecutiveCount = consecutiveCount;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    public LocalDateTime getConfirmTime() {
        return confirmTime;
    }

    public void setConfirmTime(LocalDateTime confirmTime) {
        this.confirmTime = confirmTime;
    }

    public String getConfirmedBy() {
        return confirmedBy;
    }

    public void setConfirmedBy(String confirmedBy) {
        this.confirmedBy = confirmedBy;
    }

    public DisposalRecord getDisposal() {
        return disposal;
    }

    public void setDisposal(DisposalRecord disposal) {
        this.disposal = disposal;
    }

    @Override
    public String toString() {
        return "AlertRecord{" + alertId + ", " + stationCode + ", " + level
                + ", " + status + '}';
    }
}
