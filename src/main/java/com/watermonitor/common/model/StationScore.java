package com.watermonitor.common.model;

/**
 * 站点综合评分，由 C 的统计模块计算，交给 B3 的排名服务排序。
 *
 * @since 1.0
 */
public class StationScore {

    private String stationCode;
    private String stationName;
    private Double score;
    private WaterQualityClass category;
    private int sampleCount;

    public StationScore() {
    }

    public StationScore(String stationCode, String stationName, Double score,
                        WaterQualityClass category, int sampleCount) {
        this.stationCode = stationCode;
        this.stationName = stationName;
        this.score = score;
        this.category = category;
        this.sampleCount = sampleCount;
    }

    public String getStationCode() {
        return stationCode;
    }

    public void setStationCode(String stationCode) {
        this.stationCode = stationCode;
    }

    public String getStationName() {
        return stationName;
    }

    public void setStationName(String stationName) {
        this.stationName = stationName;
    }

    /** 综合评分，0–100，越高越好；无有效数据时为 {@code null}。 */
    public Double getScore() {
        return score;
    }

    public void setScore(Double score) {
        this.score = score;
    }

    public WaterQualityClass getCategory() {
        return category;
    }

    public void setCategory(WaterQualityClass category) {
        this.category = category;
    }

    public int getSampleCount() {
        return sampleCount;
    }

    public void setSampleCount(int sampleCount) {
        this.sampleCount = sampleCount;
    }
}
