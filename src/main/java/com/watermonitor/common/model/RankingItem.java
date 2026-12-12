package com.watermonitor.common.model;

/**
 * 排名结果行，由 B3 的排名服务产出。
 *
 * @since 1.0
 */
public class RankingItem {

    private int rank;
    private String stationCode;
    private String stationName;
    private Double score;
    private WaterQualityClass category;
    private int sampleCount;
    private boolean tied;

    public RankingItem() {
    }

    public RankingItem(int rank, String stationCode, String stationName, Double score,
                       WaterQualityClass category, int sampleCount, boolean tied) {
        this.rank = rank;
        this.stationCode = stationCode;
        this.stationName = stationName;
        this.score = score;
        this.category = category;
        this.sampleCount = sampleCount;
        this.tied = tied;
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
