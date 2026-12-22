package com.watermonitor.common.model;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 采样设备档案（任务书实体之一）。
 *
 * <p>设备编号建议按 {@code DEV-{站点编号}-{2位序号}} 命名；一个站点可登记多台设备。
 * 删除站点时是否级联删除设备由 B1 档案服务决定。</p>
 *
 * @since 1.0
 */
public class SamplingDevice {

    private String deviceCode;                                              // 设备编号（建议 DEV-站点号-序号）
    private String stationCode;                                             // 所属站点编号
    private Map<Indicator, MeasurementRange> ranges = new EnumMap<>(Indicator.class); // 各指标量程
    private int reportIntervalSeconds = 60;                                 // 上报周期（秒），默认60

    /** 无参构造：供反序列化用。 */
    public SamplingDevice() {
    }

    /** 构造：指定设备编号、所属站点、上报周期。 */
    public SamplingDevice(String deviceCode, String stationCode, int reportIntervalSeconds) {
        this.deviceCode = deviceCode;                 // 设备编号
        this.stationCode = stationCode;               // 所属站点
        this.reportIntervalSeconds = reportIntervalSeconds; // 上报周期
    }

    public String getDeviceCode() {
        return deviceCode;
    }

    public void setDeviceCode(String deviceCode) {
        this.deviceCode = deviceCode;
    }

    public String getStationCode() {
        return stationCode;
    }

    public void setStationCode(String stationCode) {
        this.stationCode = stationCode;
    }

    public Map<Indicator, MeasurementRange> getRanges() {
        return ranges;
    }

    public void setRanges(Map<Indicator, MeasurementRange> ranges) {
        EnumMap<Indicator, MeasurementRange> copy = new EnumMap<>(Indicator.class);
        if (ranges != null) {
            copy.putAll(ranges);
        }
        this.ranges = copy;
    }

    /** 登记单个指标的量程。 */
    public void putRange(Indicator indicator, MeasurementRange range) {
        ranges.put(indicator, range);   // 存入"指标→量程"映射
    }

    /** 查某指标的量程，可能为空 Optional。 */
    public Optional<MeasurementRange> findRange(Indicator indicator) {
        return Optional.ofNullable(ranges.get(indicator));  // 包成 Optional 防 null
    }

    /** 上报周期，单位秒，默认 60 s。 */
    public int getReportIntervalSeconds() {
        return reportIntervalSeconds;
    }

    public void setReportIntervalSeconds(int reportIntervalSeconds) {
        this.reportIntervalSeconds = reportIntervalSeconds;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SamplingDevice that)) {
            return false;
        }
        return Objects.equals(deviceCode, that.deviceCode);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(deviceCode);
    }

    @Override
    public String toString() {
        return "SamplingDevice{" + deviceCode + ", station=" + stationCode + '}';
    }
}
