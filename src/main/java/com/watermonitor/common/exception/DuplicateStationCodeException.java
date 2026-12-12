package com.watermonitor.common.exception;

/**
 * 新增/修改站点时编号重复。任务书要求：提示添加失败并取消添加。
 *
 * @since 1.0
 */
public class DuplicateStationCodeException extends WaterMonitorException {

    private static final long serialVersionUID = 1L;

    private final String stationCode;

    public DuplicateStationCodeException(String stationCode) {
        super("站点编号已存在：" + stationCode);
        this.stationCode = stationCode;
    }

    public String getStationCode() {
        return stationCode;
    }
}
