package com.watermonitor.archive;

import java.util.List;

/**
 * 删除站点前的级联影响预览。
 *
 * <p>用于界面弹窗：“该站点下有 N 台设备，是否一并删除？”</p>
 *
 * @since 1.0
 */
public class StationDeleteImpact {

    private String stationCode;
    private List<String> deviceCodes;

    public StationDeleteImpact() {
    }

    public StationDeleteImpact(String stationCode, List<String> deviceCodes) {
        this.stationCode = stationCode;
        this.deviceCodes = deviceCodes == null ? List.of() : List.copyOf(deviceCodes);
    }

    public String getStationCode() {
        return stationCode;
    }

    public void setStationCode(String stationCode) {
        this.stationCode = stationCode;
    }

    public List<String> getDeviceCodes() {
        return deviceCodes;
    }

    public void setDeviceCodes(List<String> deviceCodes) {
        this.deviceCodes = deviceCodes == null ? List.of() : List.copyOf(deviceCodes);
    }

    public int getDeviceCount() {
        return deviceCodes.size();
    }
}
