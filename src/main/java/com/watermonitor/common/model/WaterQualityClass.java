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

    I(1, "Ⅰ类"),
    II(2, "Ⅱ类"),
    III(3, "Ⅲ类"),
    IV(4, "Ⅳ类"),
    V(5, "Ⅴ类"),
    INFERIOR_V(6, "劣Ⅴ类");

    private final int level;
    private final String displayName;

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
        return other != null && this.level > other.level;
    }

    /** 当前类别是否达到（不劣于）{@code required}。 */
    public boolean isAtLeast(WaterQualityClass required) {
        return required != null && this.level <= required.level;
    }

    public static Optional<WaterQualityClass> fromLevel(int level) {
        return Arrays.stream(values())
                .filter(waterQualityClass -> waterQualityClass.level == level)
                .findFirst();
    }
}
