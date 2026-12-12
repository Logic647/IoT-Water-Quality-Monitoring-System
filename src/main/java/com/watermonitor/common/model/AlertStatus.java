package com.watermonitor.common.model;

/**
 * 告警状态，流转方向固定为：待确认 → 已确认 → 已处置。
 *
 * @since 1.0
 */
public enum AlertStatus {

    PENDING_CONFIRM("待确认"),
    CONFIRMED("已确认"),
    DISPOSED("已处置");

    private final String displayName;

    AlertStatus(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    /**
     * 判断是否允许从当前状态流转到目标状态。
     *
     * <p>只允许前进，不允许回退；终态“已处置”不能再流转。</p>
     */
    public boolean canTransitTo(AlertStatus target) {
        if (target == null || target == this) {
            return false;
        }
        return switch (this) {
            case PENDING_CONFIRM -> target == CONFIRMED;
            case CONFIRMED -> target == DISPOSED;
            case DISPOSED -> false;
        };
    }
}
