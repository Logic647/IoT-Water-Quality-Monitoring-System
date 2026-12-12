package com.watermonitor.judge.standard;

/**
 * 标准配置变化监听器，供 C 在标准保存后持久化并刷新界面。
 *
 * @since 1.0
 */
@FunctionalInterface
public interface StandardChangeListener {

    void onStandardChanged(WaterQualityStandard standard);
}
