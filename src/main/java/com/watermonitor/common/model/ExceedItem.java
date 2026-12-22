package com.watermonitor.common.model;

/**
 * 超标因子明细，由 B2 判定模块产出，供 B3 告警与 C 展示共用。
 *
 * <p><b>超出倍数定义：</b></p>
 * <ul>
 *     <li>上界超标（如 pH 偏高、氨氮超标）：{@code (实测值 - 界限值) / 界限值}；</li>
 *     <li>下界超标（如溶解氧偏低）：{@code (界限值 - 实测值) / 界限值}；</li>
 *     <li>界限值为 0 时改用绝对差值，避免除零；实现须在报告中说明。</li>
 * </ul>
 *
 * @since 1.0
 */
public class ExceedItem {

    private Indicator indicator;          // 哪个指标超标（如 pH、氨氮）
    private double actualValue;           // 实测值
    private double limitValue;            // 被突破的界限值
    private double exceedMultiple;        // 超出倍数（超出多少，算法见类注释）
    private WaterQualityClass limitClass; // 对照的评价类别（如Ⅲ类）

    /** 无参构造：供反序列化用。 */
    public ExceedItem() {
    }

    /** 全参构造：一次性填好一项超标明细。 */
    public ExceedItem(Indicator indicator, double actualValue, double limitValue,
                      double exceedMultiple, WaterQualityClass limitClass) {
        this.indicator = indicator;         // 指标
        this.actualValue = actualValue;     // 实测值
        this.limitValue = limitValue;       // 界限值
        this.exceedMultiple = exceedMultiple; // 超出倍数
        this.limitClass = limitClass;       // 评价类别
    }

    public Indicator getIndicator() {
        return indicator;
    }

    public void setIndicator(Indicator indicator) {
        this.indicator = indicator;
    }

    public double getActualValue() {
        return actualValue;
    }

    public void setActualValue(double actualValue) {
        this.actualValue = actualValue;
    }

    /** 被突破的界限值（评价类别对应的上/下界）。 */
    public double getLimitValue() {
        return limitValue;
    }

    public void setLimitValue(double limitValue) {
        this.limitValue = limitValue;
    }

    public double getExceedMultiple() {
        return exceedMultiple;
    }

    public void setExceedMultiple(double exceedMultiple) {
        this.exceedMultiple = exceedMultiple;
    }

    /** 判定所采用的评价类别，用于说明“对照哪一类标准”。 */
    public WaterQualityClass getLimitClass() {
        return limitClass;
    }

    public void setLimitClass(WaterQualityClass limitClass) {
        this.limitClass = limitClass;
    }

    @Override
    public String toString() {
        return "ExceedItem{" + indicator + ", actual=" + actualValue
                + ", limit=" + limitValue + ", multiple=" + exceedMultiple + '}';
    }
}
