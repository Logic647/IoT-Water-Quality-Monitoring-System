package com.watermonitor.common.model;

/**
 * 超标因子统计，用于柱状图。
 *
 * @since 1.0
 */
public class ExceedFactorStatistic {

    private Indicator indicator;  // 哪个超标因子
    private int count;            // 该因子触发超标的记录条数
    private double ratio;         // 占全部超标记录的比例（0~1）

    /** 无参构造：供反序列化用。 */
    public ExceedFactorStatistic() {
    }

    /** 全参构造：填好一个超标因子的统计。 */
    public ExceedFactorStatistic(Indicator indicator, int count, double ratio) {
        this.indicator = indicator; // 因子
        this.count = count;         // 条数
        this.ratio = ratio;         // 比例
    }

    public Indicator getIndicator() {
        return indicator;
    }

    public void setIndicator(Indicator indicator) {
        this.indicator = indicator;
    }

    /** 该因子触发超标的记录条数（同一记录重复计一次）。 */
    public int getCount() {
        return count;
    }

    public void setCount(int count) {
        this.count = count;
    }

    /** 占全部超标记录的比例，0–1。 */
    public double getRatio() {
        return ratio;
    }

    public void setRatio(double ratio) {
        this.ratio = ratio;
    }
}
