package com.watermonitor.common.model;

/**
 * 单个指标的统计结果，挂在 {@link StationStatistics} 下。
 *
 * <p>示例：pH 在 100 条记录中均值 7.31、最大 8.92、最小 6.40，
 * 则 {@code average=7.31, max=8.92, min=6.40, sampleCount=100}。</p>
 *
 * <p>只统计有值的记录；本系统五项指标必填，正常情况下 sampleCount 等于总条数。
 * 如果没有样本，不要用 0 冒充均值，建议 sampleCount=0，界面显示“—”。</p>
 *
 * @since 1.0
 */
public class IndicatorStatistic {

    private Indicator indicator;

    /** 算术平均值。 */
    private double average;

    /** 最大值。 */
    private double max;

    /** 最小值。 */
    private double min;

    /** 参与统计的记录数。 */
    private int sampleCount;

    public IndicatorStatistic() {
    }

    public IndicatorStatistic(Indicator indicator, double average, double max,
                              double min, int sampleCount) {
        this.indicator = indicator;
        this.average = average;
        this.max = max;
        this.min = min;
        this.sampleCount = sampleCount;
    }

    public Indicator getIndicator() {
        return indicator;
    }

    public void setIndicator(Indicator indicator) {
        this.indicator = indicator;
    }

    public double getAverage() {
        return average;
    }

    public void setAverage(double average) {
        this.average = average;
    }

    public double getMax() {
        return max;
    }

    public void setMax(double max) {
        this.max = max;
    }

    public double getMin() {
        return min;
    }

    public void setMin(double min) {
        this.min = min;
    }

    public int getSampleCount() {
        return sampleCount;
    }

    public void setSampleCount(int sampleCount) {
        this.sampleCount = sampleCount;
    }
}
