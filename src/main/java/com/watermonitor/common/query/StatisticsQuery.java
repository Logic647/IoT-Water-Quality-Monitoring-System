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

    private String stationCode;    // 按站点编号过滤（null=全部站点）
    private LocalDateTime from;    // 采集时间起（闭区间）
    private LocalDateTime to;      // 采集时间止（闭区间）

    /** 无参构造：所有条件默认"不限"。 */
    public StatisticsQuery() {
    }

    /** 全参构造：指定站点与时间范围。 */
    public StatisticsQuery(String stationCode, LocalDateTime from, LocalDateTime to) {
        this.stationCode = stationCode; // 站点
        this.from = from;               // 起始时间
        this.to = to;                   // 结束时间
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
