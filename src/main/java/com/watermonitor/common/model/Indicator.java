package com.watermonitor.common.model;

import java.util.Arrays;
import java.util.Optional;

/**
 * 五项水质监测指标。
 *
 * <p>{@link #getJsonField()} 必须与《报文格式规范》§3.2 完全一致（大小写敏感）；
 * {@link #getPhysicalMin()} / {@link #getPhysicalMax()} 是传感器物理量程，
 * 不是水质标准界限。</p>
 *
 * @since 1.0
 */
public enum Indicator {

    /** pH 值，无量纲。 */
    PH("ph", "pH 值", "", 0.0, 14.0, 2),

    /** 溶解氧，mg/L。 */
    DISSOLVED_OXYGEN("dissolvedOxygen", "溶解氧", "mg/L", 0.0, 20.0, 2),

    /** 浊度，NTU。 */
    TURBIDITY("turbidity", "浊度", "NTU", 0.0, 1000.0, 1),

    /** 氨氮，mg/L。 */
    AMMONIA_NITROGEN("ammoniaNitrogen", "氨氮", "mg/L", 0.0, 50.0, 3),

    /** 水温，℃。 */
    WATER_TEMPERATURE("waterTemperature", "水温", "℃", -5.0, 60.0, 1);

    private final String jsonField;
    private final String displayName;
    private final String unit;
    private final double physicalMin;
    private final double physicalMax;
    private final int scale;

    Indicator(String jsonField, String displayName, String unit,
              double physicalMin, double physicalMax, int scale) {
        this.jsonField = jsonField;
        this.displayName = displayName;
        this.unit = unit;
        this.physicalMin = physicalMin;
        this.physicalMax = physicalMax;
        this.scale = scale;
    }

    public String getJsonField() {
        return jsonField;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getUnit() {
        return unit;
    }

    public double getPhysicalMin() {
        return physicalMin;
    }

    public double getPhysicalMax() {
        return physicalMax;
    }

    /** 建议保留的小数位。 */
    public int getScale() {
        return scale;
    }

    /** 实测值是否落在物理量程闭区间内。 */
    public boolean inPhysicalRange(double value) {
        return value >= physicalMin && value <= physicalMax;
    }

    /** 按报文字段名查找指标，字段名大小写敏感。 */
    public static Optional<Indicator> fromJsonField(String jsonField) {
        return Arrays.stream(values())
                .filter(indicator -> indicator.jsonField.equals(jsonField))
                .findFirst();
    }
}
