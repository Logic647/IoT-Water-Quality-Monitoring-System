package com.watermonitor.ingest.manual;

import com.watermonitor.common.model.DataSource;

import java.time.LocalDateTime;

/**
 * 手动录入请求（任务书功能 3 的测试/演示入口）。
 *
 * <p>录入数据必须走与 MQTT 报文相同的解析、校验、去重管道，不允许绕过量程校验。</p>
 *
 * @since 1.0
 */
public class ManualEntryRequest {

    private String stationCode;
    private String deviceCode;
    private LocalDateTime collectTime;
    private DataSource source = DataSource.SIM;
    private double ph;
    private double dissolvedOxygen;
    private double turbidity;
    private double ammoniaNitrogen;
    private double waterTemperature;

    public ManualEntryRequest() {
    }

    public ManualEntryRequest(String stationCode, String deviceCode, LocalDateTime collectTime,
                              double ph, double dissolvedOxygen, double turbidity,
                              double ammoniaNitrogen, double waterTemperature) {
        this.stationCode = stationCode;
        this.deviceCode = deviceCode;
        this.collectTime = collectTime;
        this.ph = ph;
        this.dissolvedOxygen = dissolvedOxygen;
        this.turbidity = turbidity;
        this.ammoniaNitrogen = ammoniaNitrogen;
        this.waterTemperature = waterTemperature;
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

    public LocalDateTime getCollectTime() {
        return collectTime;
    }

    public void setCollectTime(LocalDateTime collectTime) {
        this.collectTime = collectTime;
    }

    public DataSource getSource() {
        return source;
    }

    public void setSource(DataSource source) {
        this.source = source;
    }

    public double getPh() {
        return ph;
    }

    public void setPh(double ph) {
        this.ph = ph;
    }

    public double getDissolvedOxygen() {
        return dissolvedOxygen;
    }

    public void setDissolvedOxygen(double dissolvedOxygen) {
        this.dissolvedOxygen = dissolvedOxygen;
    }

    public double getTurbidity() {
        return turbidity;
    }

    public void setTurbidity(double turbidity) {
        this.turbidity = turbidity;
    }

    public double getAmmoniaNitrogen() {
        return ammoniaNitrogen;
    }

    public void setAmmoniaNitrogen(double ammoniaNitrogen) {
        this.ammoniaNitrogen = ammoniaNitrogen;
    }

    public double getWaterTemperature() {
        return waterTemperature;
    }

    public void setWaterTemperature(double waterTemperature) {
        this.waterTemperature = waterTemperature;
    }
}
