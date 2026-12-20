package com.watermonitor.common.model;

import java.util.EnumMap;
import java.util.Map;

/**
 * 单站点统计结果（任务书功能 10）。
 *
 * <p>一行对应一个站点，由 C 的 {@code StatisticsService} 聚合产生。
 * 界面用它填“监测次数/超标次数/超标率/指标均值与最大值”表格。</p>
 *
 * <h2>字段口径</h2>
 * <ul>
 *     <li>{@code totalCount}：范围内该站点全部记录数；</li>
 *     <li>{@code exceedCount}：{@code exceeded == TRUE} 的记录数；</li>
 *     <li>{@code exceedRate}：0–1 小数，界面显示时乘 100；0 条时为 0；</li>
 *     <li>{@code indicatorStatistics}：五项指标各一条，键为 {@link Indicator}。</li>
 * </ul>
 *
 * <h2>示例</h2>
 * <pre>
 * stationCode=ST-RV-001, totalCount=100, exceedCount=8, exceedRate=0.08
 * indicatorStatistics[PH] = 均值 7.31 / 最大 8.92 / 最小 6.40 / 样本 100
 * </pre>
 *
 * @since 1.0
 */
public class StationStatistics {

    private String stationCode;
    private String stationName;

    /** 监测次数：范围内全部记录条数。 */
    private int totalCount;

    /** 超标次数：exceeded == TRUE 的记录条数；未判定不算超标。 */
    private int exceedCount;

    /** 超标率 0–1：exceedCount / totalCount；总数为 0 时 0。 */
    private double exceedRate;

    /** 五项指标的均值/最大值/最小值；每项都有，未采样时 sampleCount=0。 */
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
        EnumMap<Indicator, IndicatorStatistic> copy = new EnumMap<>(Indicator.class);
        if (indicatorStatistics != null) {
            copy.putAll(indicatorStatistics);
        }
        this.indicatorStatistics = copy;
    }
}
