package com.watermonitor.common.exception;

/**
 * 站点编号在档案中不存在。
 *
 * @since 1.0
 */
public class StationNotFoundException extends WaterMonitorException {

    private static final long serialVersionUID = 1L;

    private final String stationCode;

    public StationNotFoundException(String stationCode) {
        super("站点不存在：" + stationCode);
        this.stationCode = stationCode;
    }

    public String getStationCode() {
        return stationCode;
    }
}
