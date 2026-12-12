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

    private String stationCode;
    private String stationName;
    private LocalDateTime lastReportTime;
    private int reportIntervalSeconds = 60;
    private boolean online;
    private LocalDateTime statusChangedAt;

    public StationOnlineStatus() {
    }

    public StationOnlineStatus(String stationCode, String stationName,
                               LocalDateTime lastReportTime, int reportIntervalSeconds,
                               boolean online) {
        this.stationCode = stationCode;
        this.stationName = stationName;
        this.lastReportTime = lastReportTime;
        this.reportIntervalSeconds = reportIntervalSeconds;
        this.online = online;
    }

    /** 离线阈值：2 个上报周期，单位秒。 */
    public long offlineThresholdSeconds() {
        return 2L * Math.max(1, reportIntervalSeconds);
    }

    /** 根据最后上报时间判断当前是否应判离线。 */
    public boolean shouldBeOffline(LocalDateTime now) {
        if (lastReportTime == null) {
            return true;
        }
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
