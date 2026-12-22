package com.watermonitor.common.model;

/**
 * 排名结果行，由 B3 的排名服务产出。
 *
 * @since 1.0
 */
public class RankingItem {

    private int rank;                    // 名次（从1开始，并列时跳号）
    private String stationCode;          // 站点编号
    private String stationName;          // 站点名称
    private Double score;                // 综合评分
    private WaterQualityClass category;  // 水质类别
    private int sampleCount;             // 样本数
    private boolean tied;                // 是否与上一名并列

    /** 无参构造：供反序列化用。 */
    public RankingItem() {
    }

    /** 全参构造：填好一行排名结果。 */
    public RankingItem(int rank, String stationCode, String stationName, Double score,
                       WaterQualityClass category, int sampleCount, boolean tied) {
        this.rank = rank;               // 名次
        this.stationCode = stationCode; // 站点编号
        this.stationName = stationName; // 站点名称
        this.score = score;             // 评分
        this.category = category;       // 类别
        this.sampleCount = sampleCount; // 样本数
        this.tied = tied;               // 是否并列
    }

    /** 名次，从 1 开始；并列时同名次，后续名次按竞赛排名规则跳号。 */
    public int getRank() {
        return rank;
    }

    public void setRank(int rank) {
        this.rank = rank;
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

    /** 是否与上一名并列。 */
    public boolean isTied() {
        return tied;
    }

    public void setTied(boolean tied) {
        this.tied = tied;
    }
}
