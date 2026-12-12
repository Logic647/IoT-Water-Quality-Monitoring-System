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

    private Double lowerBound;
    private Double upperBound;

    public IndicatorLimit() {
    }

    public IndicatorLimit(Double lowerBound, Double upperBound) {
        if (lowerBound != null && upperBound != null && lowerBound > upperBound) {
            throw new IllegalArgumentException("界限下限不能大于上限");
        }
        this.lowerBound = lowerBound;
        this.upperBound = upperBound;
    }

    public static IndicatorLimit upper(double upperBound) {
        return new IndicatorLimit(null, upperBound);
    }

    public static IndicatorLimit lower(double lowerBound) {
        return new IndicatorLimit(lowerBound, null);
    }

    public static IndicatorLimit range(double lowerBound, double upperBound) {
        return new IndicatorLimit(lowerBound, upperBound);
    }

    public boolean isExceeded(double value) {
        return (lowerBound != null && value < lowerBound)
                || (upperBound != null && value > upperBound);
    }

    /** 返回被突破的那一侧界限；未超标时返回 {@link Double#NaN}。 */
    public double violatedLimit(double value) {
        if (upperBound != null && value > upperBound) {
            return upperBound;
        }
        if (lowerBound != null && value < lowerBound) {
            return lowerBound;
        }
        return Double.NaN;
    }

    /**
     * 超出倍数：上界超标为 {@code (实测-界限)/界限}，下界超标为
     * {@code (界限-实测)/界限}；界限为 0 时返回绝对差。
     */
    public double exceedMultiple(double value) {
        if (upperBound != null && value > upperBound) {
            return relativeDifference(value - upperBound, upperBound);
        }
        if (lowerBound != null && value < lowerBound) {
            return relativeDifference(lowerBound - value, lowerBound);
        }
        return 0.0;
    }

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
