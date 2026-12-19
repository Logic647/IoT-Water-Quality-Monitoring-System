package com.watermonitor.common.model;

import java.util.EnumMap;
import java.util.Map;

/**
 * 单站点统计结果（任务书功能 10）。
 *
 * @since 1.0
 */
public class StationStatistics {

    private String stationCode;
    private String stationName;
    private int totalCount;
    private int exceedCount;
    private double exceedRate;
    private Map<Indicator, IndicatorStatistic> indicatorStatistics =
            new EnumMap<>(Indicator.class);

    public StationStatistics() {
    }

    public StationStatistics(String stationCode, String stationName, int totalCount,
                             int exceedCount, double exceedRate) {
        this.stationCode = stationCode;
        this.stationName = stationName;
        this.totalCount = totalCount;
        this.exceedCount = exceedCount;
        this.exceedRate = exceedRate;
    }

    /** 超标率 = 超标条数 / 监测总条数；总条数为 0 时返回 0。 */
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
