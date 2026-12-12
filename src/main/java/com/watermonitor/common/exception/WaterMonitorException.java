package com.watermonitor.common.exception;

/**
 * 业务异常基类，所有自定义异常均为非受检异常。
 *
 * @since 1.0
 */
public class WaterMonitorException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public WaterMonitorException(String message) {
        super(message);
    }

    public WaterMonitorException(String message, Throwable cause) {
        super(message, cause);
    }
}
