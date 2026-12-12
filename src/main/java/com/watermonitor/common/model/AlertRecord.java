package com.watermonitor.common.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 告警记录（任务书实体之一），由 B3 生成并维护。
 *
 * <h2>一条告警包含什么</h2>
 * <ul>
 *     <li><b>身份</b>：alertId 全局唯一，建议 {@code ALT-yyyyMMdd-序号} 或 UUID；</li>
 *     <li><b>归属</b>：stationCode/stationName，站点名称从 B1 档案取；</li>
 *     <li><b>触发</b>：triggerTime 用记录的 collectTime，不用告警创建时间；</li>
 *     <li><b>等级与状态</b>：GENERAL/SEVERE，PENDING_CONFIRM/CONFIRMED/DISPOSED；</li>
 *     <li><b>证据</b>：triggerRecord + judgeSnapshot + exceedItems，用于事后复核；</li>
 *     <li><b>升级链</b>：parentAlertId/rootAlertId + consecutiveCount。</li>
 * </ul>
 *
 * <h2>升级链示例</h2>
 * <pre>
 * A1 一般（parent=null, root=A1）
 * A2 一般（parent=A1,   root=A1）
 * A3 严重（parent=A2,   root=A1, consecutiveCount=3）
 * </pre>
 * <p>契约只强制严重告警指回最近一条未闭环的一般告警；建议一般告警也互相挂链，
 * 报告里可以画出完整升级路径。</p>
 *
 * <h2>快照必须复制</h2>
 * <p>{@link #triggerRecord} 和 {@link #judgeSnapshot} 要保存触发时的副本。
 * 如果直接引用原对象，后续回填 category/exceeded 或修改记录时，历史告警会跟着变，
 * “复核判定是否合理”就失去意义。</p>
 *
 * <h2>持久化</h2>
 * <p>B3 只维护内存对象；C 监听 {@code AlertListener}，把新告警写入 alerts.json，
 * 状态变化时更新同一 alertId 的记录。{@link #disposal} 是运行期引用，
 * 规范存储仍以 disposals.json 为准。</p>
 *
 * @see com.watermonitor.alert.AlarmEngine
 * @since 1.0
 */
public class AlertRecord {

    /** 告警唯一 ID；建议 ALT-yyyyMMdd-4位序号，重名会导致持久化覆盖。 */
    private String alertId;

    /** 站点编号，关联 B1 档案与监测记录。 */
    private String stationCode;

    /** 站点名称快照；站点改名后历史告警仍显示触发时的名称。 */
    private String stationName;

    /** 触发告警的记录采集时间（不是告警创建时间）。 */
    private LocalDateTime triggerTime;

    /** 一般告警 / 严重告警。 */
    private AlertLevel level;

    /** 当前状态，只能前进不能回退。 */
    private AlertStatus status = AlertStatus.PENDING_CONFIRM;

    /** 触发告警的监测记录快照。 */
    private WaterQualityRecord triggerRecord;

    /** 触发时的判定结论快照。 */
    private JudgeResult judgeSnapshot;

    /** 触发告警的超标因子列表，冗余保存便于列表直接展示。 */
    private List<ExceedItem> exceedItems = new ArrayList<>();

    /** 升级前的原告警 ID；一般告警为 {@code null}，严重告警必须尽量指向最近一条一般告警。 */
    private String parentAlertId;

    /** 升级链根告警 ID；没有升级时等于自身 alertId。 */
    private String rootAlertId;

    /** 触发时该站点连续超标的条数（1、2、3…）。 */
    private int consecutiveCount;

    /** 告警创建时间（系统时间），用于审计。 */
    private LocalDateTime createTime;

    /** 确认时间；未确认为 {@code null}。 */
    private LocalDateTime confirmTime;

    /** 确认人；未确认为 {@code null}。 */
    private String confirmedBy;

    /** 处置记录引用；规范存储以 disposals.json 为准，这里便于界面直接展示。 */
    private DisposalRecord disposal;

    public AlertRecord() {
    }

    /**
     * 创建一条新告警（通常由 AlarmEngine 调用）。
     *
     * @param alertId    唯一 ID
     * @param stationCode 站点编号
     * @param stationName 站点名称快照
     * @param triggerTime 记录采集时间
     * @param level       初始等级
     * @param status      初始状态；{@code null} 按待确认处理
     */
    public AlertRecord(String alertId, String stationCode, String stationName,
                       LocalDateTime triggerTime, AlertLevel level, AlertStatus status) {
        this.alertId = alertId;
        this.stationCode = stationCode;
        this.stationName = stationName;
        this.triggerTime = triggerTime;
        this.level = level;
        this.status = status == null ? AlertStatus.PENDING_CONFIRM : status;
        this.createTime = LocalDateTime.now();
    }

    /** 是否仍未闭环（待确认或已确认）；已处置返回 false。 */
    public boolean isActive() {
        return status != null && status != AlertStatus.DISPOSED;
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
