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

    private String stationCode;          // 按站点编号过滤（null=不限）
    private LocalDateTime from;          // 起始时间（闭区间，null=不限）
    private LocalDateTime to;            // 结束时间（闭区间，null=不限）
    private WaterQualityClass category;  // 按水质类别过滤（null=不限）
    private Boolean exceeded;            // 按是否超标过滤（null=全部，true=仅超标，false=仅达标）
    private Integer limit;               // 最大返回条数（null=不限）
    private int offset;                  // 跳过前多少条（分页用）

    /** 无参构造：所有条件默认为"不限"。 */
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
