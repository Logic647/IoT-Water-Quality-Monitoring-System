package com.watermonitor.common.exception;

/**
 * 本地文件读写失败。
 *
 * @since 1.0
 */
public class PersistenceException extends WaterMonitorException {

    private static final long serialVersionUID = 1L;

    public PersistenceException(String message) {
        super(message);
    }

    public PersistenceException(String message, Throwable cause) {
        super(message, cause);
    }
}
