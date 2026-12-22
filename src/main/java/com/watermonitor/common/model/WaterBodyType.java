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

    RIVER("RV", "河道"),                       // 河道
    LAKE("LK", "湖泊"),                        // 湖泊
    RESERVOIR("RS", "水库"),                   // 水库
    DRINKING_WATER_SOURCE("DW", "饮用水源地"); // 饮用水源地

    private final String code;          // 代号（用于站点命名约定，如 RV）
    private final String displayName;   // 中文显示名

    /** 枚举构造：填代号与中文名。 */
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

    /** 按代号（忽略大小写）反查水体类型，找不到返回空 Optional。 */
    public static Optional<WaterBodyType> fromCode(String code) {
        return Arrays.stream(values())                                   // 遍历所有类型
                .filter(type -> type.code.equalsIgnoreCase(code))        // 代号相符（忽略大小写）
                .findFirst();                                            // 取第一个
    }
}
