package com.watermonitor.archive;

import com.watermonitor.common.model.SamplingDevice;
import com.watermonitor.common.model.WaterStation;

/**
 * 档案变化监听器，供 A 模拟器、C 列表与 B2 规则选择实时刷新。
 *
 * <p>全部方法都有空实现，按需覆盖。</p>
 *
 * @since 1.0
 */
public interface ArchiveChangeListener {

    default void onStationChanged(WaterStation station) {
    }

    default void onStationDeleted(String stationCode) {
    }

    default void onDeviceChanged(SamplingDevice device) {
    }

    default void onDeviceDeleted(String deviceCode) {
    }
}
