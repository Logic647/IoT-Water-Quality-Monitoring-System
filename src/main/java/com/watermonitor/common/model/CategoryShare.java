package com.watermonitor.common.model;

/**
 * 水质类别占比，用于饼图。
 *
 * <p>由 C 的 {@code StatisticsService.categoryShares} 产出。约定固定返回
 * Ⅰ–劣Ⅴ 六项（没有数据的类别 count=0、ratio=0），这样图例不会随查询范围跳动。</p>
 *
 * <p>分母是<b>已判定</b>记录数（{@code category != null}）；未判定记录不参与，
 * 否则会把“还没算”误当成某一类。ratio 为 0–1 小数，界面显示百分比时乘 100。</p>
 *
 * @since 1.0
 */
public class CategoryShare {

    private WaterQualityClass category;

    /** 该类别记录数。 */
    private int count;

    /** 占已判定记录的比例，0–1；分母为 0 时 ratio=0。 */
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
