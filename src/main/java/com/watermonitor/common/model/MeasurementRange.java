package com.watermonitor.common.model;

/**
 * 指标量程（闭区间）。
 *
 * <p>用于设备档案登记传感器可测范围；与水质标准的分级界限无关。</p>
 *
 * @since 1.0
 */
public class MeasurementRange {

    private double lowerBound;
    private double upperBound;
    private String unit;

    public MeasurementRange() {
    }

    public MeasurementRange(double lowerBound, double upperBound, String unit) {
        if (lowerBound > upperBound) {
            throw new IllegalArgumentException("量程下限不能大于上限");
        }
        this.lowerBound = lowerBound;
        this.upperBound = upperBound;
        this.unit = unit;
    }

    /** 取指标默认物理量程。 */
    public static MeasurementRange physicalRangeOf(Indicator indicator) {
        return new MeasurementRange(indicator.getPhysicalMin(),
                indicator.getPhysicalMax(), indicator.getUnit());
    }

    public boolean contains(double value) {
        return value >= lowerBound && value <= upperBound;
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
