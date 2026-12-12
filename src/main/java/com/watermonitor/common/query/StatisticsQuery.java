package com.watermonitor.common.query;

import java.time.LocalDateTime;

/**
 * 统计查询条件（任务书功能 10）。
 *
 * <p>起止时间按采集时间过滤，闭区间；{@code stationCode} 为 {@code null} 表示全部站点。</p>
 *
 * @since 1.0
 */
public class StatisticsQuery {

    private String stationCode;
    private LocalDateTime from;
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
