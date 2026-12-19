package com.watermonitor.common.exception;

/**
 * 新增/修改设备时设备编号重复。
 *
 * @since 1.0
 */
public class DuplicateDeviceCodeException extends WaterMonitorException {

    private static final long serialVersionUID = 1L;

    private final String deviceCode;

    public DuplicateDeviceCodeException(String deviceCode) {
        super("设备编号已存在：" + deviceCode);
        this.deviceCode = deviceCode;
    }

    public String getDeviceCode() {
        return deviceCode;
    }
}
