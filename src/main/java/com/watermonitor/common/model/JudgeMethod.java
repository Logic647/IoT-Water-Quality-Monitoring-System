package com.watermonitor.common.model;

/**
 * 水质判定方式。
 *
 * <p>系统必须明确显示当前采用的方式（任务书功能 7）。</p>
 *
 * @since 1.0
 */
public enum JudgeMethod {

    /** 单因子判定：取所有指标中最差类别作为记录类别。 */
    SINGLE_FACTOR("单因子"),

    /** 综合评分：按界限归一化、加权求和后映射类别。 */
    WEIGHTED_SCORE("综合评分");

    private final String displayName;   // 中文显示名

    /** 枚举构造：填中文显示名。 */
    JudgeMethod(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
