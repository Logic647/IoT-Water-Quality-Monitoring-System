package com.watermonitor.common.model;

/**
 * 指标量程（闭区间）。
 *
 * <p>用于设备档案登记传感器可测范围；与水质标准的分级界限无关。</p>
 *
 * @since 1.0
 */
public class MeasurementRange {

    private double lowerBound;   // 量程下限
    private double upperBound;   // 量程上限
    private String unit;         // 单位（如 mg/L）

    /** 无参构造：供反序列化用。 */
    public MeasurementRange() {
    }

    /** 全参构造：指定上下限和单位，并校验下限不能大于上限。 */
    public MeasurementRange(double lowerBound, double upperBound, String unit) {
        if (lowerBound > upperBound) {                                 // 下限>上限属非法
            throw new IllegalArgumentException("量程下限不能大于上限");
        }
        this.lowerBound = lowerBound;   // 下限
        this.upperBound = upperBound;   // 上限
        this.unit = unit;               // 单位
    }

    /** 取指标默认物理量程（用枚举里定义的物理上下限和单位）。 */
    public static MeasurementRange physicalRangeOf(Indicator indicator) {
        return new MeasurementRange(indicator.getPhysicalMin(),
                indicator.getPhysicalMax(), indicator.getUnit());
    }

    /** 判断数值是否在量程闭区间内。 */
    public boolean contains(double value) {
        return value >= lowerBound && value <= upperBound;   // 在上下限之间（含边界）
    }

    public double getLowerBound() {
        return lowerBound;
    }

    public void setLowerBound(double lowerBound) {
        this.lowerBound = lowerBound;
    }

    public double getUpperBound() {
        return upperBound;
    }

    public void setUpperBound(double upperBound) {
        this.upperBound = upperBound;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }
}
