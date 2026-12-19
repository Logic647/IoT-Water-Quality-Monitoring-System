package com.watermonitor.common.exception;

import com.watermonitor.common.model.WaterBodyType;

/**
 * 指定水体类型尚未配置水质标准。
 *
 * @since 1.0
 */
public class StandardNotConfiguredException extends WaterMonitorException {

    private static final long serialVersionUID = 1L;

    private final WaterBodyType waterBodyType;

    public StandardNotConfiguredException(WaterBodyType waterBodyType) {
        super("未配置水质标准：" + (waterBodyType == null ? "未知水体类型" : waterBodyType.getDisplayName()));
        this.waterBodyType = waterBodyType;
    }

    public WaterBodyType getWaterBodyType() {
        return waterBodyType;
    }
}
