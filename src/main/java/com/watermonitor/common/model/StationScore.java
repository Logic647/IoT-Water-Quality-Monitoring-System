package com.watermonitor.common.model;

/**
 * 站点综合评分，由 C 的统计模块计算，交给 B3 的排名服务排序。
 *
 * @since 1.0
 */
public class StationScore {

    private String stationCode;          // 站点编号
    private String stationName;          // 站点名称
    private Double score;                // 综合评分（0~100，无数据时为 null）
    private WaterQualityClass category;  // 该站点的水质类别
    private int sampleCount;             // 参与评分的样本数（样本越多排名越靠前）

    /** 无参构造：供反序列化用。 */
    public StationScore() {
    }

    /** 全参构造：一次性填好一个站点评分。 */
    public StationScore(String stationCode, String stationName, Double score,
                        WaterQualityClass category, int sampleCount) {
        this.stationCode = stationCode; // 站点编号
        this.stationName = stationName; // 站点名称
        this.score = score;             // 评分
        this.category = category;       // 类别
        this.sampleCount = sampleCount; // 样本数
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
