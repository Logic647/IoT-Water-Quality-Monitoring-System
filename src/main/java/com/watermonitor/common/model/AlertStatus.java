package com.watermonitor.common.model;

/**
 * 告警状态，流转方向固定为：待确认 → 已确认 → 已处置。
 *
 * @since 1.0
 */
public enum AlertStatus {

    PENDING_CONFIRM("待确认"),   // 刚产生，等人工确认
    CONFIRMED("已确认"),         // 已被确认，等处置
    DISPOSED("已处置");          // 已处理完毕（终态）

    private final String displayName;   // 中文显示名

    /** 枚举构造：填中文显示名。 */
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
        if (target == null || target == this) {     // 目标为空或与当前相同 → 不允许
            return false;
        }
        return switch (this) {                       // 按当前状态判断能去的下一状态
            case PENDING_CONFIRM -> target == CONFIRMED; // 待确认→只能到已确认
            case CONFIRMED -> target == DISPOSED;        // 已确认→只能到已处置
            case DISPOSED -> false;                      // 已处置→终态，哪儿都不能去
        };
    }
}
