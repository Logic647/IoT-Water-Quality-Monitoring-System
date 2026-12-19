package com.watermonitor.common.query;

import com.watermonitor.common.model.WaterQualityClass;

import java.time.LocalDateTime;

/**
 * 监测记录组合查询条件（任务书功能 5）。
 *
 * <p>所有字段均可为 {@code null}，为 {@code null} 表示不限制；起止时间均为闭区间。</p>
 *
 * @since 1.0
 */
public class RecordQuery {

    private String stationCode;
    private LocalDateTime from;
    private LocalDateTime to;
    private WaterQualityClass category;
    private Boolean exceeded;
    private Integer limit;
    private int offset;

    public RecordQuery() {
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

    public WaterQualityClass getCategory() {
        return category;
    }

    public void setCategory(WaterQualityClass category) {
        this.category = category;
    }

    /** {@code null}=全部，{@code true}=仅超标，{@code false}=仅达标。 */
    public Boolean getExceeded() {
        return exceeded;
    }

    public void setExceeded(Boolean exceeded) {
        this.exceeded = exceeded;
    }

    /** 最大返回条数；{@code null} 表示不限制。 */
    public Integer getLimit() {
        return limit;
    }

    public void setLimit(Integer limit) {
        this.limit = limit;
    }

    public int getOffset() {
        return offset;
    }

    public void setOffset(int offset) {
        this.offset = offset;
    }
}
