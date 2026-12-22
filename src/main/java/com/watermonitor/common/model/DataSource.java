package com.watermonitor.common.model;

/**
 * 监测数据来源，对应报文 {@code source} 字段。
 *
 * <p>缺失 {@code source} 时按 {@link #DEVICE} 处理（见报文规范 §3.1）。</p>
 *
 * @since 1.0
 */
public enum DataSource {

    /** 仿真模拟器生成。 */
    SIM("SIM", "仿真"),

    /** 真实设备上报。 */
    DEVICE("DEVICE", "设备");

    private final String code;          // 代号（如 SIM / DEVICE）
    private final String displayName;   // 中文显示名

    /** 枚举构造：填代号与中文名。 */
    DataSource(String code, String displayName) {
        this.code = code;
        this.displayName = displayName;
    }

    public String getCode() {
        return code;
    }

    public String getDisplayName() {
        return displayName;
    }
}
