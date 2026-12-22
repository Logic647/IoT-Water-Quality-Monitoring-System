package com.watermonitor.common.model;

/**
 * 告警等级。
 *
 * @since 1.0
 */
public enum AlertLevel {

    /** 单条数据超标触发。 */
    GENERAL("一般告警"),

    /** 同一站点连续 3 条数据超标触发。 */
    SEVERE("严重告警");

    private final String displayName;   // 中文显示名

    /** 枚举构造：填中文显示名。 */
    AlertLevel(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
