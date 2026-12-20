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

    private String deviceCode;
    private String stationCode;
    private Map<Indicator, MeasurementRange> ranges = new EnumMap<>(Indicator.class);
    private int reportIntervalSeconds = 60;

    public SamplingDevice() {
    }

    public SamplingDevice(String deviceCode, String stationCode, int reportIntervalSeconds) {
        this.deviceCode = deviceCode;
        this.stationCode = stationCode;
        this.reportIntervalSeconds = reportIntervalSeconds;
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
        ranges.put(indicator, range);
    }

    public Optional<MeasurementRange> findRange(Indicator indicator) {
        return Optional.ofNullable(ranges.get(indicator));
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
