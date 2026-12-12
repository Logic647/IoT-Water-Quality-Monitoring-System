package com.watermonitor.common.query;

import com.watermonitor.common.model.WaterQualityClass;

import java.time.LocalDateTime;

/**
 * 监测记录组合查询条件（任务书功能 5）。
 *
 * <p>所有字段均可为 {@code null}，为 {@code null} 表示不限制；起止时间均为闭区间。
 * 多个条件之间是“与”关系，例如“站点 A + 11 月 + Ⅳ类 + 超标”。</p>
 *
 * <h2>示例</h2>
 * <pre>{@code
 * RecordQuery q = new RecordQuery();
 * q.setStationCode("ST-RV-001");
 * q.setFrom(LocalDateTime.of(2026, 11, 1, 0, 0));
 * q.setTo(LocalDateTime.of(2026, 12, 1, 0, 0));
 * q.setCategory(WaterQualityClass.IV);
 * q.setExceeded(true);
 * q.setLimit(50);
 * // 语义：该站点 11 月内、Ⅳ类且超标的记录，取前 50 条
 * }</pre>
 *
 * @since 1.0
 */
public class RecordQuery {

    private String stationCode;

    /** 采集时间下界（含）。 */
    private LocalDateTime from;

    /** 采集时间上界（含）。 */
    private LocalDateTime to;

    /** 水质类别；{@code null}=全部。 */
    private WaterQualityClass category;

    /** {@code null}=全部，{@code true}=仅超标，{@code false}=仅达标。 */
    private Boolean exceeded;

    /** 最大返回条数；{@code null} 表示不限制。 */
    private Integer limit;

    /** 跳过前 N 条，配合 limit 分页；默认 0。 */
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
