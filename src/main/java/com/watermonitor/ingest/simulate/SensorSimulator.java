package com.watermonitor.ingest.simulate;

import java.util.List;

/**
 * 感知层仿真模拟器（成员 A），代替真实硬件。
 *
 * <p>每个站点一个发布线程，按各自上报周期向
 * {@code water/{stationCode}/quality} 发布 JSON；场景可单独设置，便于测试
 * “连续超标 / 离线 / 非法报文”等公共联调入口。</p>
 *
 * @since 1.0
 */
public interface SensorSimulator {

    void start();

    void stop();

    boolean isRunning();

    /** 新增或替换站点配置（站点编号唯一）。 */
    void addStation(SimulationStationConfig config);

    void removeStation(String stationCode);

    /** 切换单站点场景。 */
    void setScenario(String stationCode, SimulationScenario scenario);

    /** 切换全部站点场景；单站点已单独设置的场景是否覆盖由实现决定。 */
    void setGlobalScenario(SimulationScenario scenario);

    /** 立即发布一条，便于手工演示。 */
    void publishOnce(String stationCode);

    List<SimulationStationConfig> listStations();

    void addPublishListener(PublishListener listener);
}
