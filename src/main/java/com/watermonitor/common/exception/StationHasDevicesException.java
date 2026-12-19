package com.watermonitor.common.exception;

import java.util.ArrayList;
import java.util.List;

/**
 * 删除站点时站点下仍有设备，且调用方未选择级联删除。
 *
 * <p>界面捕获本异常后展示设备清单并弹出“是否级联删除”确认框，
 * 用户确认后带 {@code cascade=true} 再次调用删除。</p>
 *
 * @since 1.0
 */
public class StationHasDevicesException extends WaterMonitorException {

    private static final long serialVersionUID = 1L;

    private final String stationCode;
    private final ArrayList<String> deviceCodes;

    public StationHasDevicesException(String stationCode, List<String> deviceCodes) {
        super("站点 " + stationCode + " 下仍有 " + deviceCodes.size() + " 台设备，需确认级联删除");
        this.stationCode = stationCode;
        this.deviceCodes = new ArrayList<>(deviceCodes);
    }

    public String getStationCode() {
        return stationCode;
    }

    public List<String> getDeviceCodes() {
        return deviceCodes;
    }
}
