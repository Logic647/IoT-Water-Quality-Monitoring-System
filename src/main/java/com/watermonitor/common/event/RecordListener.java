package com.watermonitor.common.event;

import com.watermonitor.common.model.WaterQualityRecord;

/**
 * 原始监测记录监听器：A 解析出合法记录后通知。
 *
 * @since 1.0
 */
@FunctionalInterface
public interface RecordListener {

    void onRecord(WaterQualityRecord record);
}
