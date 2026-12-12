package com.watermonitor.common.query;

import com.watermonitor.common.model.AlertLevel;
import com.watermonitor.common.model.AlertStatus;

import java.time.LocalDateTime;

/**
 * 告警组合查询条件。
 *
 * <p>所有非空字段按“与”过滤；起止时间按告警触发时间过滤，闭区间
 * （{@code >= from} 且 {@code <= to}）。字段为 {@code null} 表示不限制。</p>
 *
 * <h2>示例</h2>
 * <pre>{@code
 * AlertQuery q = new AlertQuery();
 * q.setStationCode("ST-RV-001");
 * q.setLevel(AlertLevel.SEVERE);
 * q.setStatus(AlertStatus.PENDING_CONFIRM);
 * q.setFrom(LocalDateTime.of(2026, 11, 1, 0, 0));
 * q.setTo(LocalDateTime.of(2026, 12, 1, 0, 0));
 * // 语义：该站点 11 月内、未确认的严重告警
 * }</pre>
 *
 * @since 1.0
 */
public class AlertQuery {

    private String stationCode;
    private AlertLevel level;
    private AlertStatus status;

    /** 触发时间下界（含）。 */
    private LocalDateTime from;

    /** 触发时间上界（含）。 */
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
