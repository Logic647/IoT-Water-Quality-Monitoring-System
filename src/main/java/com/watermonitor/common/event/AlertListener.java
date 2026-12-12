package com.watermonitor.common.event;

import com.watermonitor.common.model.AlertRecord;

/**
 * 告警变化监听器，B3 在告警创建、升级、确认、处置后通知界面。
 *
 * @since 1.0
 */
public interface AlertListener {

    /** 新告警（含连续超标升级产生的严重告警）。 */
    default void onAlertCreated(AlertRecord alert) {
    }

    /** 已有告警状态或处置信息变化。 */
    default void onAlertUpdated(AlertRecord alert) {
    }
}
