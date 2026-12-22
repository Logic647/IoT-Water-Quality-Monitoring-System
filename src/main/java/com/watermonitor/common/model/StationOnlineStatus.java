package com.watermonitor.common.model;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 站点在线状态，由 A 的在线状态管理模块维护，供 C 左侧列表展示。
 *
 * <p>离线判定：最后上报时间距当前时间超过 <b>2 个上报周期</b>（任务书功能 4）。
 * 离线站点在列表中置顶，恢复上报后状态自动回正。</p>
 *
 * @since 1.0
 */
public class StationOnlineStatus {

    private String stationCode;                  // 站点编号
    private String stationName;                  // 站点名称
    private LocalDateTime lastReportTime;        // 最后一次上报的时间
    private int reportIntervalSeconds = 60;      // 上报周期（秒），默认60
    private boolean online;                      // 当前是否在线
    private LocalDateTime statusChangedAt;       // 状态最近一次变化的时间

    /** 无参构造：供反序列化用。 */
    public StationOnlineStatus() {
    }

    /** 全参构造：一次性填好站点在线状态。 */
    public StationOnlineStatus(String stationCode, String stationName,
                               LocalDateTime lastReportTime, int reportIntervalSeconds,
                               boolean online) {
        this.stationCode = stationCode;               // 站点编号
        this.stationName = stationName;               // 站点名称
        this.lastReportTime = lastReportTime;         // 最后上报时间
        this.reportIntervalSeconds = reportIntervalSeconds; // 上报周期
        this.online = online;                         // 是否在线
    }

    /** 离线阈值：2 个上报周期，单位秒。 */
    public long offlineThresholdSeconds() {
        return 2L * Math.max(1, reportIntervalSeconds);  // 周期至少按1算，×2
    }

    /** 根据最后上报时间判断当前是否应判离线。 */
    public boolean shouldBeOffline(LocalDateTime now) {
        if (lastReportTime == null) {                    // 从没上报过 → 直接判离线
            return true;
        }
        // 当前时间 与 最后上报时间 的秒差 超过阈值 → 离线
        return Duration.between(lastReportTime, now).getSeconds() > offlineThresholdSeconds();
    }

    public String getStationCode() {
        return stationCode;
    }

    public void setStationCode(String stationCode) {
        this.stationCode = stationCode;
    }

    public String getStationName() {
        return stationName;
    }

    public void setStationName(String stationName) {
        this.stationName = stationName;
    }

    public LocalDateTime getLastReportTime() {
        return lastReportTime;
    }

    public void setLastReportTime(LocalDateTime lastReportTime) {
        this.lastReportTime = lastReportTime;
    }

    public int getReportIntervalSeconds() {
        return reportIntervalSeconds;
    }

    public void setReportIntervalSeconds(int reportIntervalSeconds) {
        this.reportIntervalSeconds = reportIntervalSeconds;
    }

    public boolean isOnline() {
        return online;
    }

    public void setOnline(boolean online) {
        this.online = online;
    }

    public LocalDateTime getStatusChangedAt() {
        return statusChangedAt;
    }

    public void setStatusChangedAt(LocalDateTime statusChangedAt) {
        this.statusChangedAt = statusChangedAt;
    }
}
