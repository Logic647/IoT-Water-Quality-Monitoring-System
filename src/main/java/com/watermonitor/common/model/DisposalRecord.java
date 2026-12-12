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

    private String disposalId;
    private String alertId;
    private String disposalPerson;
    private String measures;
    private String conclusion;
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
