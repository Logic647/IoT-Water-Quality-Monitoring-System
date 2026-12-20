package com.watermonitor.sim;

/**
 * 水质传感器 6 种标准模拟场景（与课程任务书和《报文格式规范》一致）。
 */
public enum SimScenario {
    NORMAL("正常波动", "五项指标在基线附近平稳波动，维持 I~III 类水质"),
    SINGLE_FACTOR_EXCEED("单因子超标", "仅 pH 或氨氮单项指标突破阈值，其余指标正常"),
    MULTI_FACTOR_EXCEED("多因子超标", "pH、溶解氧、浊度、氨氮多项指标同步恶化超标"),
    CONTINUOUS_EXCEED("连续超标升级", "连续 3 条超标触发一般→严重告警升级，第 4 条恢复正常循环"),
    OUT_OF_RANGE("超量程非法(E04)", "下发 pH=16.2 超物理量程非法报文，验证解析拦截"),
    STOP_REPORTING("停止上报(离线)", "暂停定时发数，用于触发监测站离线告警与置顶");

    private final String label;
    private final String description;

    SimScenario(String label, String description) {
        this.label = label;
        this.description = description;
    }

    public String getLabel() {
        return label;
    }

    public String getDescription() {
        return description;
    }
}
