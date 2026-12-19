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

    private String stationCode;
    private AlertLevel level;
    private AlertStatus status;
    private LocalDateTime from;
    private LocalDateTime to;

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
