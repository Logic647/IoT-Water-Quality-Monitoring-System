package com.watermonitor.ingest.monitor;

import com.watermonitor.common.event.OnlineStatusListener;
import com.watermonitor.common.model.StationOnlineStatus;
import com.watermonitor.common.model.WaterQualityRecord;

import java.util.List;
import java.util.Optional;

/**
 * 站点在线状态管理（成员 A）。
 *
 * <p>记录每个站点最后上报时间；超过 2 个上报周期未收到数据判离线并置顶，
 * 恢复上报后自动回正（任务书功能 4）。</p>
 *
 * @since 1.0
 */
public interface OnlineMonitor {

    /** 启动周期性扫描任务（建议 5 s 一次）。 */
    void start();

    void stop();

    /**
     * 登记站点及上报周期；档案变化或启动加载时调用。
     * 重复登记同一站点按最新参数覆盖。
     */
    void registerStation(String stationCode, String stationName, int reportIntervalSeconds);

    void unregisterStation(String stationCode);

    /** 收到一条合法记录后刷新该站点最后上报时间。 */
    void onRecord(WaterQualityRecord record);

    /** 立即扫描一次，不等待定时任务。 */
    void refresh();

    Optional<StationOnlineStatus> getStatus(String stationCode);

    /**
     * 全部站点状态：离线站点在前，同状态按最后上报时间升序。
     */
    List<StationOnlineStatus> listStatuses();

    void addListener(OnlineStatusListener listener);
}
