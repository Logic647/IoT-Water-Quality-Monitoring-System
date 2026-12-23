package com.watermonitor.sim;

import java.util.Objects;

/**
 * 模拟后台维护的虚拟监测站发数配置（不依赖业务档案包）。
 */
public final class SimStation {

    private String stationCode;
    private String stationName;
    private String deviceCode;
    private String waterBodyHint;
    private int reportIntervalSeconds;
    private SimScenario scenario;
    private boolean enabled;

    public SimStation() {
        this.reportIntervalSeconds = 10;
        this.scenario = SimScenario.NORMAL;
        this.enabled = true;
    }

    public SimStation(String stationCode,
                      String stationName,
                      String deviceCode,
                      String waterBodyHint,
                      int reportIntervalSeconds,
                      SimScenario scenario) {
        this.stationCode = Objects.requireNonNull(stationCode, "stationCode 不能为空").trim();
        this.stationName = stationName == null || stationName.isBlank() ? this.stationCode : stationName.trim();
        this.deviceCode = deviceCode == null || deviceCode.isBlank() ? "DEV-" + this.stationCode : deviceCode.trim();
        this.waterBodyHint = waterBodyHint == null ? "河道" : waterBodyHint.trim();
        this.reportIntervalSeconds = Math.min(3600, Math.max(1, reportIntervalSeconds));
        this.scenario = scenario == null ? SimScenario.NORMAL : scenario;
        this.enabled = true;
    }

    public SimStation copy() {
        SimStation s = new SimStation(stationCode, stationName, deviceCode, waterBodyHint, reportIntervalSeconds, scenario);
        s.setEnabled(enabled);
        return s;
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

    public String getDeviceCode() {
        return deviceCode;
    }

    public void setDeviceCode(String deviceCode) {
        this.deviceCode = deviceCode;
    }

    public String getWaterBodyHint() {
        return waterBodyHint;
    }

    public void setWaterBodyHint(String waterBodyHint) {
        this.waterBodyHint = waterBodyHint;
    }

    public int getReportIntervalSeconds() {
        return reportIntervalSeconds;
    }

    public void setReportIntervalSeconds(int reportIntervalSeconds) {
        this.reportIntervalSeconds = Math.min(3600, Math.max(1, reportIntervalSeconds));
    }

    public SimScenario getScenario() {
        return scenario;
    }

    public void setScenario(SimScenario scenario) {
        this.scenario = scenario == null ? SimScenario.NORMAL : scenario;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }
}
