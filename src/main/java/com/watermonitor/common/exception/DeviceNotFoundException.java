package com.watermonitor.common.exception;

/**
 * 设备编号在档案中不存在。
 *
 * @since 1.0
 */
public class DeviceNotFoundException extends WaterMonitorException {

    private static final long serialVersionUID = 1L;

    private final String deviceCode;

    public DeviceNotFoundException(String deviceCode) {
        super("设备不存在：" + deviceCode);
        this.deviceCode = deviceCode;
    }

    public String getDeviceCode() {
        return deviceCode;
    }
}
