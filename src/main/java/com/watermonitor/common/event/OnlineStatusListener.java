package com.watermonitor.common.event;

import com.watermonitor.common.model.StationOnlineStatus;

/**
 * 站点在线状态变化监听器。
 *
 * @since 1.0
 */
@FunctionalInterface
public interface OnlineStatusListener {

    void onStatusChanged(StationOnlineStatus status);
}
