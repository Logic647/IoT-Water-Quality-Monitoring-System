package com.watermonitor.common.model;

/**
 * 超标因子统计，用于柱状图。
 *
 * <p>由 C 的 {@code StatisticsService.exceedFactorStatistics} 产出。约定固定返回
 * 五项指标（没有超标时 count=0、ratio=0），按 {@link Indicator} 声明顺序。</p>
 *
 * <p><b>计数口径：</b>按“记录”去重。一条记录同时含 pH 和氨氮两个超标因子，
 * 则 pH 和氨氮各 +1，但同一条记录不会因为列表里重复出现同一因子而 +2。
 * 分母是超标记录数，不是总记录数。</p>
 *
 * @since 1.0
 */
public class ExceedFactorStatistic {

    private Indicator indicator;

    /** 含该因子的超标记录数（同一记录只计一次）。 */
    private int count;

    /** 占超标记录的比例，0–1；无超标记录时 ratio=0。 */
    private double ratio;

    public ExceedFactorStatistic() {
    }

    public ExceedFactorStatistic(Indicator indicator, int count, double ratio) {
        this.indicator = indicator;
        this.count = count;
        this.ratio = ratio;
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
