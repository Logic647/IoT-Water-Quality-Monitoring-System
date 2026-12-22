package com.watermonitor.common.model;

import java.util.EnumMap;
import java.util.Map;

/**
 * 单站点统计结果（任务书功能 10）。
 *
 * @since 1.0
 */
public class StationStatistics {

    private String stationCode;              // 站点编号
    private String stationName;              // 站点名称
    private int totalCount;                  // 监测总条数
    private int exceedCount;                 // 超标条数
    private double exceedRate;               // 超标率（0~1）
    // 各指标的统计结果（均值、最大值等）
    private Map<Indicator, IndicatorStatistic> indicatorStatistics =
            new EnumMap<>(Indicator.class);

    /** 无参构造：供反序列化用。 */
    public StationStatistics() {
    }

    /** 全参构造：填好站点统计的基础字段。 */
    public StationStatistics(String stationCode, String stationName, int totalCount,
                             int exceedCount, double exceedRate) {
        this.stationCode = stationCode; // 站点编号
        this.stationName = stationName; // 站点名称
        this.totalCount = totalCount;   // 总条数
        this.exceedCount = exceedCount; // 超标条数
        this.exceedRate = exceedRate;   // 超标率
    }

    /** 超标率 = 超标条数 / 监测总条数；总条数为 0 时返回 0（防止除零）。 */
    public static double calculateExceedRate(int totalCount, int exceedCount) {
        return totalCount == 0 ? 0.0 : (double) exceedCount / totalCount;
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

    public int getTotalCount() {
        return totalCount;
    }

    public void setTotalCount(int totalCount) {
        this.totalCount = totalCount;
    }

    public int getExceedCount() {
        return exceedCount;
    }

    public void setExceedCount(int exceedCount) {
        this.exceedCount = exceedCount;
    }

    public double getExceedRate() {
        return exceedRate;
    }

    public void setExceedRate(double exceedRate) {
        this.exceedRate = exceedRate;
    }

    public Map<Indicator, IndicatorStatistic> getIndicatorStatistics() {
        return indicatorStatistics;
    }

    public void setIndicatorStatistics(Map<Indicator, IndicatorStatistic> indicatorStatistics) {
        this.indicatorStatistics = indicatorStatistics == null
                ? new EnumMap<>(Indicator.class)
                : new EnumMap<>(indicatorStatistics);
    }
}
