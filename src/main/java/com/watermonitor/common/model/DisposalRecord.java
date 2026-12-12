package com.watermonitor.common.model;

import java.time.LocalDateTime;

/**
 * 告警处置记录（任务书实体之一）。
 *
 * <p>与 {@link AlertRecord} 一对一独立保存，保存处置人、处置措施、结论与时间。
 * 独立文件的目的是让“告警生命周期”和“处置台账”可以分开查询、导出。</p>
 *
 * <h2>示例</h2>
 * <pre>
 * disposalId      DIS-20261128-0001
 * alertId         ALT-20261128-0001
 * disposalPerson  李四
 * measures        上游排查、加密采样
 * conclusion      确认施工扰动，水质已恢复
 * disposalTime    2026-11-28 16:30:00
 * </pre>
 *
 * <p>只有告警状态为“已确认”时才允许登记处置；登记后告警变为“已处置”，
 * 本记录不再修改。</p>
 *
 * @since 1.0
 */
public class DisposalRecord {

    /** 处置记录唯一 ID，建议 DIS-yyyyMMdd-4位序号。 */
    private String disposalId;

    /** 关联的告警 ID；必须与 AlertRecord.alertId 一致。 */
    private String alertId;

    /** 处置人。 */
    private String disposalPerson;

    /** 处置措施，如“上游排查、加密采样、通知河长”。 */
    private String measures;

    /** 处置结论，如“确认施工扰动，水质已恢复”。 */
    private String conclusion;

    /** 处置时间。 */
    private LocalDateTime disposalTime;

    public DisposalRecord() {
    }

    public DisposalRecord(String disposalId, String alertId, String disposalPerson,
                          String measures, String conclusion, LocalDateTime disposalTime) {
        this.disposalId = disposalId;
        this.alertId = alertId;
        this.disposalPerson = disposalPerson;
        this.measures = measures;
        this.conclusion = conclusion;
        this.disposalTime = disposalTime;
    }

    public String getDisposalId() {
        return disposalId;
    }

    public void setDisposalId(String disposalId) {
        this.disposalId = disposalId;
    }

    public String getAlertId() {
        return alertId;
    }

    public void setAlertId(String alertId) {
        this.alertId = alertId;
    }

    public String getDisposalPerson() {
        return disposalPerson;
    }

    public void setDisposalPerson(String disposalPerson) {
        this.disposalPerson = disposalPerson;
    }

    public String getMeasures() {
        return measures;
    }

    public void setMeasures(String measures) {
        this.measures = measures;
    }

    public String getConclusion() {
        return conclusion;
    }

    public void setConclusion(String conclusion) {
        this.conclusion = conclusion;
    }

    public LocalDateTime getDisposalTime() {
        return disposalTime;
    }

    public void setDisposalTime(LocalDateTime disposalTime) {
        this.disposalTime = disposalTime;
    }
}
