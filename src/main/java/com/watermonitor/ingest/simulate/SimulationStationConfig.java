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

    private String stationCode;                                 // 模拟站点编号
    private String deviceCode;                                  // 模拟设备编号
    private int reportIntervalSeconds = 60;                     // 上报周期（秒），默认60
    private SimulationScenario scenario = SimulationScenario.NORMAL; // 场景，默认正常

    /** 无参构造：供反序列化用。 */
    public SimulationStationConfig() {
    }

    /** 全参构造：配置一个模拟站点（场景为空默认正常）。 */
    public SimulationStationConfig(String stationCode, String deviceCode,
                                   int reportIntervalSeconds, SimulationScenario scenario) {
        this.stationCode = stationCode;                 // 站点编号
        this.deviceCode = deviceCode;                   // 设备编号
        this.reportIntervalSeconds = reportIntervalSeconds; // 上报周期
        this.scenario = scenario == null ? SimulationScenario.NORMAL : scenario; // 场景空→正常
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
