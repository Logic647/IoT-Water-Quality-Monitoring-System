package com.watermonitor.common.model;

/**
 * 站点综合评分，由 C 的统计模块计算，交给 B3 的排名服务排序。
 *
 * <p>它是 C 与 B3 之间的数据契约：C 只负责“算分”，B3 只负责“排名”。
 * 这样报告里“综合评分算法”和“排名规则”可以分开写，不会互相污染。</p>
 *
 * <h2>字段口径</h2>
 * <ul>
 *     <li>{@code score}：查询范围内所有非空 {@code WaterQualityRecord.score} 的算术平均；</li>
 *     <li>{@code sampleCount}：参与评分的记录数（score 非空），不是总监测条数；</li>
 *     <li>{@code category}：该站点最后一条已判定记录的类别（collectTime 最大）；</li>
 *     <li>没有有效评分时 {@code score=null}，排名会把它放到最后。</li>
 * </ul>
 *
 * <h2>示例</h2>
 * <pre>
 * ST-RV-001  清河一号站  score=87.5  category=Ⅱ类  sampleCount=24
 * ST-LK-002  明湖二号站  score=null  category=null sampleCount=0
 * </pre>
 *
 * @see com.watermonitor.alert.rank.RankingService
 * @since 1.0
 */
public class StationScore {

    private String stationCode;
    private String stationName;

    /** 综合评分 0–100，越高越好；无有效数据时为 {@code null}。 */
    private Double score;

    /** 站点最后一条已判定记录的类别；无判定时为 {@code null}。 */
    private WaterQualityClass category;

    /** 参与评分的记录数（score 非空）。 */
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
