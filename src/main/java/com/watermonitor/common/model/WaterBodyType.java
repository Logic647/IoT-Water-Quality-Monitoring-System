package com.watermonitor.common.model;

import java.util.Arrays;
import java.util.Optional;

/**
 * 水体类型，决定站点适用哪一套水质标准。
 *
 * <p>{@link #getCode()} 仅用于站点编号命名约定（如 ST-RV-001），
 * <b>不能</b>从编号反推水体类型；水体类型以站点档案为准。</p>
 *
 * @since 1.0
 */
public enum WaterBodyType {

    RIVER("RV", "河道"),
    LAKE("LK", "湖泊"),
    RESERVOIR("RS", "水库"),
    DRINKING_WATER_SOURCE("DW", "饮用水源地");

    private final String code;
    private final String displayName;

    WaterBodyType(String code, String displayName) {
        this.code = code;
        this.displayName = displayName;
    }

    public String getCode() {
        return code;
    }

    public String getDisplayName() {
        return displayName;
    }

    public static Optional<WaterBodyType> fromCode(String code) {
        return Arrays.stream(values())
                .filter(type -> type.code.equalsIgnoreCase(code))
                .findFirst();
    }
}
