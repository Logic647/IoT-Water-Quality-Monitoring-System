package com.watermonitor.common.event;

import com.watermonitor.common.model.ProcessedRecord;

/**
 * 记录完成判定与告警后的监听器，C 用它做持久化与界面刷新。
 *
 * @since 1.0
 */
@FunctionalInterface
public interface ProcessedRecordListener {

    void onProcessed(ProcessedRecord processedRecord);
}
