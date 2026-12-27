package com.watermonitor.sim;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 模拟后台维护的虚拟监测站发数配置（不依赖业务档案包）。
 *
 * <p>一个站点可以挂多台采样设备：{@link #deviceCodes} 至少包含一台设备，
 * 定时发数时每台设备都会以自己的 deviceCode 生成并发送一条报文。</p>
 */
public final class SimStation {

    private String stationCode;
    private String stationName;
    private List<String> deviceCodes = new ArrayList<>();
    private String waterBodyHint;
    private int reportIntervalSeconds;
    private SimScenario scenario;
    private boolean enabled;

    public SimStation() {
        this.reportIntervalSeconds = 10;
        this.scenario = SimScenario.NORMAL;
        this.enabled = true;
    }

    /** 单设备便捷构造（兼容历史调用）。 */
    public SimStation(String stationCode,
                      String stationName,
                      String deviceCode,
                      String waterBodyHint,
                      int reportIntervalSeconds,
                      SimScenario scenario) {
        this(stationCode, stationName,
                (deviceCode == null || deviceCode.isBlank()) ? List.of() : List.of(deviceCode),
                waterBodyHint, reportIntervalSeconds, scenario);
    }

    /** 多设备构造。 */
    public SimStation(String stationCode,
                      String stationName,
                      List<String> deviceCodes,
                      String waterBodyHint,
                      int reportIntervalSeconds,
                      SimScenario scenario) {
        this.stationCode = Objects.requireNonNull(stationCode, "stationCode 不能为空").trim();
        this.stationName = stationName == null || stationName.isBlank() ? this.stationCode : stationName.trim();
        this.deviceCodes = sanitizeDeviceCodes(this.stationCode, deviceCodes);
        this.waterBodyHint = waterBodyHint == null ? "河道" : waterBodyHint.trim();
        this.reportIntervalSeconds = Math.min(3600, Math.max(1, reportIntervalSeconds));
        this.scenario = scenario == null ? SimScenario.NORMAL : scenario;
        this.enabled = true;
    }

    public SimStation copy() {
        SimStation s = new SimStation(stationCode, stationName, deviceCodes, waterBodyHint, reportIntervalSeconds, scenario);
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

    /** 首台设备编号（兼容老接口/首条报文）。 */
    public String getDeviceCode() {
        return deviceCodes.isEmpty() ? null : deviceCodes.get(0);
    }

    public void setDeviceCode(String deviceCode) {
        setDeviceCodes(deviceCode == null || deviceCode.isBlank() ? List.of() : List.of(deviceCode));
    }

    /** 站点全部设备编号（只读视图）。 */
    public List<String> getDeviceCodes() {
        return Collections.unmodifiableList(new ArrayList<>(deviceCodes));
    }

    public void setDeviceCodes(List<String> deviceCodes) {
        this.deviceCodes = sanitizeDeviceCodes(stationCode == null ? "ST" : stationCode, deviceCodes);
    }

    private static List<String> sanitizeDeviceCodes(String stationCode, List<String> codes) {
        List<String> result = new ArrayList<>();
        if (codes != null) {
            for (String code : codes) {
                if (code == null || code.isBlank()) {
                    continue;
                }
                String trimmed = code.trim();
                if (!result.contains(trimmed)) {
                    result.add(trimmed);
                }
            }
        }
        if (result.isEmpty()) {
            result.add("DEV-" + stationCode);
        }
        return result;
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
