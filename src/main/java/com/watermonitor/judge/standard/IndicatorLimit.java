package com.watermonitor.judge.standard;

/**
 * 单个指标在某一水质类别下的界限。
 *
 * <p>三种形态：</p>
 * <ul>
 *     <li>只有上界：绝大多数污染指标（氨氮、浊度等）；</li>
 *     <li>只有下界：溶解氧；</li>
 *     <li>上下界都有：pH。</li>
 * </ul>
 *
 * <p>界限使用闭区间语义：{@code value < lowerBound} 或 {@code value > upperBound}
 * 才算超标，等于界限值仍算达标。</p>
 *
 * @since 1.0
 */
public class IndicatorLimit {

    private Double lowerBound;   // 下界（可为空，表示只判上界）
    private Double upperBound;   // 上界（可为空，表示只判下界）

    /** 无参构造：供反序列化用。 */
    public IndicatorLimit() {
    }

    /** 全参构造：同时给下界和上界，并校验下界不能大于上界。 */
    public IndicatorLimit(Double lowerBound, Double upperBound) {
        if (lowerBound != null && upperBound != null && lowerBound > upperBound) { // 下界>上界属非法配置
            throw new IllegalArgumentException("界限下限不能大于上限");
        }
        this.lowerBound = lowerBound;   // 存下界
        this.upperBound = upperBound;   // 存上界
    }

    /** 工厂方法：只有上界的界限（多数污染指标，如氨氮）。 */
    public static IndicatorLimit upper(double upperBound) {
        return new IndicatorLimit(null, upperBound);
    }

    /** 工厂方法：只有下界的界限（如溶解氧，低于下界才算超标）。 */
    public static IndicatorLimit lower(double lowerBound) {
        return new IndicatorLimit(lowerBound, null);
    }

    /** 工厂方法：上下界都有的区间界限（如 pH）。 */
    public static IndicatorLimit range(double lowerBound, double upperBound) {
        return new IndicatorLimit(lowerBound, upperBound);
    }

    /** 判断某个实测值是否超标：低于下界或高于上界都算超标（等于界限值算达标）。 */
    public boolean isExceeded(double value) {
        return (lowerBound != null && value < lowerBound)   // 低于下界
                || (upperBound != null && value > upperBound); // 或高于上界
    }

    /** 返回被突破的那一侧界限；未超标时返回 {@link Double#NaN}。 */
    public double violatedLimit(double value) {
        if (upperBound != null && value > upperBound) {   // 上界被突破 → 返回上界
            return upperBound;
        }
        if (lowerBound != null && value < lowerBound) {   // 下界被突破 → 返回下界
            return lowerBound;
        }
        return Double.NaN;                                // 都没突破 → NaN 表示未超标
    }

    /**
     * 超出倍数：上界超标为 {@code (实测-界限)/界限}，下界超标为
     * {@code (界限-实测)/界限}；界限为 0 时返回绝对差。
     */
    public double exceedMultiple(double value) {
        if (upperBound != null && value > upperBound) {                    // 上界超标
            return relativeDifference(value - upperBound, upperBound);     // (实测-上界)/上界
        }
        if (lowerBound != null && value < lowerBound) {                    // 下界超标
            return relativeDifference(lowerBound - value, lowerBound);     // (下界-实测)/下界
        }
        return 0.0;                                                        // 未超标 → 0
    }

    /** 计算相对差（超出量 / 界限）；界限为 0 时直接返回绝对差，防止除零。 */
    private static double relativeDifference(double difference, double limit) {
        return limit == 0.0 ? difference : difference / Math.abs(limit);
    }

    public Double getLowerBound() {
        return lowerBound;
    }

    public void setLowerBound(Double lowerBound) {
        this.lowerBound = lowerBound;
    }

    public Double getUpperBound() {
        return upperBound;
    }

    public void setUpperBound(Double upperBound) {
        this.upperBound = upperBound;
    }
}
