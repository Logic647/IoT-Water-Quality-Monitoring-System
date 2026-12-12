package com.watermonitor.common.exception;

/**
 * 告警 ID 不存在。
 *
 * @since 1.0
 */
public class AlertNotFoundException extends WaterMonitorException {

    private static final long serialVersionUID = 1L;

    private final String alertId;

    public AlertNotFoundException(String alertId) {
        super("告警不存在：" + alertId);
        this.alertId = alertId;
    }

    public String getAlertId() {
        return alertId;
    }
}
