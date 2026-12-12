package com.watermonitor.common.model;

/**
 * 水质类别占比，用于饼图。
 *
 * @since 1.0
 */
public class CategoryShare {

    private WaterQualityClass category;
    private int count;
    private double ratio;

    public CategoryShare() {
    }

    public CategoryShare(WaterQualityClass category, int count, double ratio) {
        this.category = category;
        this.count = count;
        this.ratio = ratio;
    }

    public WaterQualityClass getCategory() {
        return category;
    }

    public void setCategory(WaterQualityClass category) {
        this.category = category;
    }

    public int getCount() {
        return count;
    }

    public void setCount(int count) {
        this.count = count;
    }

    /** 占比，0–1。 */
    public double getRatio() {
        return ratio;
    }

    public void setRatio(double ratio) {
        this.ratio = ratio;
    }
}
