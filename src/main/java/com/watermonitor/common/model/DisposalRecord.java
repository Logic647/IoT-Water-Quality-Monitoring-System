package com.watermonitor.common.model;

import java.time.LocalDateTime;

/**
 * 告警处置记录（任务书实体之一）。
 *
 * <p>与 {@link AlertRecord} 一对一独立保存，保存处置人、处置措施、结论与时间。</p>
 *
 * @since 1.0
 */
public class DisposalRecord {

    private String disposalId;            // 处置记录编号
    private String alertId;               // 关联的告警编号
    private String disposalPerson;        // 处置人
    private String measures;              // 处置措施
    private String conclusion;            // 处置结论
    private LocalDateTime disposalTime;   // 处置时间

    /** 无参构造：供反序列化用。 */
    public DisposalRecord() {
    }

    /** 全参构造：一次性填好一条处置记录。 */
    public DisposalRecord(String disposalId, String alertId, String disposalPerson,
                          String measures, String conclusion, LocalDateTime disposalTime) {
        this.disposalId = disposalId;             // 处置记录编号
        this.alertId = alertId;                   // 关联告警
        this.disposalPerson = disposalPerson;     // 处置人
        this.measures = measures;                 // 措施
        this.conclusion = conclusion;             // 结论
        this.disposalTime = disposalTime;         // 时间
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
