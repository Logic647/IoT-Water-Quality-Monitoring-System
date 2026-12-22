package com.watermonitor.common.model;

import java.util.Arrays;
import java.util.Optional;

/**
 * 地表水水质类别：Ⅰ类—Ⅴ类、劣Ⅴ类。
 *
 * <p>{@link #getLevel()} 越大水质越差，用于比较与排序。</p>
 *
 * @since 1.0
 */
public enum WaterQualityClass {

    // 类别常量：数字越大水质越差，中文名用于显示
    I(1, "Ⅰ类"),
    II(2, "Ⅱ类"),
    III(3, "Ⅲ类"),
    IV(4, "Ⅳ类"),
    V(5, "Ⅴ类"),
    INFERIOR_V(6, "劣Ⅴ类");

    private final int level;          // 等级数字（1~6，越大越差）
    private final String displayName; // 中文显示名

    /** 枚举构造：为每个类别填充等级与显示名。 */
    WaterQualityClass(int level, String displayName) {
        this.level = level;
        this.displayName = displayName;
    }

    public int getLevel() {
        return level;
    }

    public String getDisplayName() {
        return displayName;
    }

    /** 当前类别是否比 {@code other} 更差。 */
    public boolean isWorseThan(WaterQualityClass other) {
        return other != null && this.level > other.level; // 等级数字更大=更差
    }

    /** 当前类别是否达到（不劣于）{@code required}。 */
    public boolean isAtLeast(WaterQualityClass required) {
        return required != null && this.level <= required.level; // 等级数字更小=更好=达到要求
    }

    /** 按等级数字反查类别，找不到返回空 Optional。 */
    public static Optional<WaterQualityClass> fromLevel(int level) {
        return Arrays.stream(values())                                 // 遍历所有类别
                .filter(waterQualityClass -> waterQualityClass.level == level) // 找等级相等的
                .findFirst();                                          // 取第一个
    }
}
