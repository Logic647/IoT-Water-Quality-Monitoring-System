package com.watermonitor.common.model;

/**
 * 单个指标的统计结果。
 *
 * @since 1.0
 */
public class IndicatorStatistic {

    private Indicator indicator;  // 是哪个指标的统计
    private double average;       // 平均值
    private double max;           // 最大值
    private double min;           // 最小值
    private int sampleCount;      // 样本数

    /** 无参构造：供反序列化用。 */
    public IndicatorStatistic() {
    }

    /** 全参构造：填好一个指标的统计结果。 */
    public IndicatorStatistic(Indicator indicator, double average, double max,
                              double min, int sampleCount) {
        this.indicator = indicator; // 指标
        this.average = average;     // 均值
        this.max = max;             // 最大值
        this.min = min;             // 最小值
        this.sampleCount = sampleCount; // 样本数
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
