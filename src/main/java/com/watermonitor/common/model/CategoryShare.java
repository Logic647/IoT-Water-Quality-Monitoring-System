package com.watermonitor.common.model;

/**
 * 水质类别占比，用于饼图。
 *
 * @since 1.0
 */
public class CategoryShare {

    private WaterQualityClass category;  // 水质类别
    private int count;                   // 该类别记录条数
    private double ratio;                // 占比（0~1）

    /** 无参构造：供反序列化用。 */
    public CategoryShare() {
    }

    /** 全参构造：填好一个类别的占比。 */
    public CategoryShare(WaterQualityClass category, int count, double ratio) {
        this.category = category; // 类别
        this.count = count;       // 条数
        this.ratio = ratio;       // 占比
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
