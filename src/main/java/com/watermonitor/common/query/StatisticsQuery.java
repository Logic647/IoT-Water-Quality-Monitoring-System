package com.watermonitor.common.query;

import java.time.LocalDateTime;

/**
 * 统计查询条件（任务书功能 10）。
 *
 * <p>起止时间按采集时间过滤，闭区间；{@code stationCode} 为 {@code null} 表示全部站点。</p>
 *
 * <h2>示例</h2>
 * <pre>{@code
 * StatisticsQuery q = new StatisticsQuery(
 *         null,                                   // 全部站点
 *         LocalDateTime.of(2026, 11, 1, 0, 0),    // 含
 *         LocalDateTime.of(2026, 12, 1, 0, 0));   // 含
 * }</pre>
 *
 * @since 1.0
 */
public class StatisticsQuery {

    private String stationCode;

    /** 采集时间下界（含）。 */
    private LocalDateTime from;

    /** 采集时间上界（含）。 */
    private LocalDateTime to;

    public StatisticsQuery() {
    }

    public StatisticsQuery(String stationCode, LocalDateTime from, LocalDateTime to) {
        this.stationCode = stationCode;
        this.from = from;
        this.to = to;
    }

    public String getStationCode() {
        return stationCode;
    }

    public void setStationCode(String stationCode) {
        this.stationCode = stationCode;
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
