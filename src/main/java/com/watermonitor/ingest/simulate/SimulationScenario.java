package com.watermonitor.ingest.simulate;

/**
 * 模拟器场景脚本，覆盖任务书测试用例。
 *
 * @since 1.0
 */
public enum SimulationScenario {

    /** 正常波动，全部指标达标。 */
    NORMAL("正常波动"),

    /** 单个指标超标，其余正常。 */
    SINGLE_FACTOR_EXCEED("单因子超标"),

    /** 多个指标同时超标。 */
    MULTI_FACTOR_EXCEED("多因子超标"),

    /** 连续 3 条超标后恢复正常，用于验证严重告警升级与闭环。 */
    CONTINUOUS_EXCEED("连续超标后恢复"),

    /** pH 超出 0–14 物理量程，用于验证 E04 丢弃。 */
    OUT_OF_RANGE("超量程非法报文"),

    /** 停止上报，用于验证离线判定与置顶。 */
    STOP_REPORTING("停止上报");

    private final String displayName;   // 中文显示名

    /** 枚举构造：填中文显示名。 */
    SimulationScenario(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
