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

    // 每个枚举常量的参数顺序：报文字段名, 中文显示名, 单位, 物理量程下限, 物理量程上限, 小数位
    private final String jsonField;    // 报文里的 JSON 字段名（如 "ph"）
    private final String displayName;  // 中文显示名（如 "pH 值"）
    private final String unit;         // 计量单位（如 "mg/L"，pH 无量纲为空）
    private final double physicalMin;  // 传感器物理量程下限
    private final double physicalMax;  // 传感器物理量程上限
    private final int scale;           // 建议保留的小数位数

    /** 枚举构造：为每个指标填充以上属性。 */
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

    /** 实测值是否落在物理量程闭区间内（含等于上下限）。 */
    public boolean inPhysicalRange(double value) {
        return value >= physicalMin && value <= physicalMax;
    }

    /** 按报文字段名查找指标，字段名大小写敏感。找不到返回空的 Optional。 */
    public static Optional<Indicator> fromJsonField(String jsonField) {
        return Arrays.stream(values())                                  // 遍历所有指标枚举
                .filter(indicator -> indicator.jsonField.equals(jsonField)) // 找字段名相等的
                .findFirst();                                           // 取第一个（唯一）
    }
}
