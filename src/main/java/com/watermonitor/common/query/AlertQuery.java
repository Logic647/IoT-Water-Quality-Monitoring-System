package com.watermonitor.common.query;

import com.watermonitor.common.model.AlertLevel;
import com.watermonitor.common.model.AlertStatus;

import java.time.LocalDateTime;

/**
 * 告警组合查询条件。
 *
 * <p>起止时间按告警触发时间过滤，闭区间；其余字段为 {@code null} 表示不限制。</p>
 *
 * @since 1.0
 */
public class AlertQuery {

    private String stationCode;    // 按站点编号过滤（null=不限）
    private AlertLevel level;      // 按告警等级过滤（null=不限）
    private AlertStatus status;    // 按告警状态过滤（null=不限）
    private LocalDateTime from;    // 触发时间起（闭区间，null=不限）
    private LocalDateTime to;      // 触发时间止（闭区间，null=不限）

    /** 无参构造：所有条件默认"不限"。 */
    public AlertQuery() {
    }

    public String getStationCode() {
        return stationCode;
    }

    public void setStationCode(String stationCode) {
        this.stationCode = stationCode;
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

    public LocalDateTime getFrom() {
        return from;
    }

    public void setFrom(LocalDateTime from) {
        this.from = from;
    }

    public LocalDateTime getTo() {
        return to;
    }

    public void setTo(LocalDateTime to) {
        this.to = to;
    }
}
