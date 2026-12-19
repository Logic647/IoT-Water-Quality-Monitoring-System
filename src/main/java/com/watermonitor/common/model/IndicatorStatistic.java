package com.watermonitor.common.model;

/**
 * 单个指标的统计结果。
 *
 * @since 1.0
 */
public class IndicatorStatistic {

    private Indicator indicator;
    private double average;
    private double max;
    private double min;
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
