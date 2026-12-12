package com.watermonitor.common.exception;

import com.watermonitor.common.model.AlertStatus;

/**
 * 告警状态流转非法（如跳过确认直接处置、对已处置告警重复处置）。
 *
 * @since 1.0
 */
public class AlertStateException extends WaterMonitorException {

    private static final long serialVersionUID = 1L;

    private final String alertId;
    private final AlertStatus currentStatus;
    private final AlertStatus targetStatus;

    public AlertStateException(String alertId, AlertStatus currentStatus, AlertStatus targetStatus) {
        super("告警 " + alertId + " 不能从 " + currentStatus.getDisplayName()
                + " 流转到 " + targetStatus.getDisplayName());
        this.alertId = alertId;
        this.currentStatus = currentStatus;
        this.targetStatus = targetStatus;
    }

    public String getAlertId() {
        return alertId;
    }

    public AlertStatus getCurrentStatus() {
        return currentStatus;
    }

    public AlertStatus getTargetStatus() {
        return targetStatus;
    }
}
