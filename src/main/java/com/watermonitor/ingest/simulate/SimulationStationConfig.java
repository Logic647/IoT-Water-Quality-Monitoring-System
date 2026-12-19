package com.watermonitor.ingest.simulate;

/**
 * 模拟站点配置。
 *
 * <p>初期由配置文件提供站点清单，不依赖 B1 档案；后期可切换为
 * {@code StationArchiveService} + {@code DeviceArchiveService} 查询结果。</p>
 *
 * @since 1.0
 */
public class SimulationStationConfig {

    private String stationCode;
    private String deviceCode;
    private int reportIntervalSeconds = 60;
    private SimulationScenario scenario = SimulationScenario.NORMAL;

    public SimulationStationConfig() {
    }

    public SimulationStationConfig(String stationCode, String deviceCode,
                                   int reportIntervalSeconds, SimulationScenario scenario) {
        this.stationCode = stationCode;
        this.deviceCode = deviceCode;
        this.reportIntervalSeconds = reportIntervalSeconds;
        this.scenario = scenario == null ? SimulationScenario.NORMAL : scenario;
    }

    public String getStationCode() {
        return stationCode;
    }

    public void setStationCode(String stationCode) {
        this.stationCode = stationCode;
    }

    public String getDeviceCode() {
        return deviceCode;
    }

    public void setDeviceCode(String deviceCode) {
        this.deviceCode = deviceCode;
    }

    public int getReportIntervalSeconds() {
        return reportIntervalSeconds;
    }

    public void setReportIntervalSeconds(int reportIntervalSeconds) {
        this.reportIntervalSeconds = reportIntervalSeconds;
    }

    public SimulationScenario getScenario() {
        return scenario;
    }

    public void setScenario(SimulationScenario scenario) {
        this.scenario = scenario;
    }
}
