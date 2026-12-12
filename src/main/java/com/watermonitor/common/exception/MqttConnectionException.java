package com.watermonitor.common.exception;

/**
 * MQTT 连接、订阅或重连失败。
 *
 * @since 1.0
 */
public class MqttConnectionException extends WaterMonitorException {

    private static final long serialVersionUID = 1L;

    public MqttConnectionException(String message) {
        super(message);
    }

    public MqttConnectionException(String message, Throwable cause) {
        super(message, cause);
    }
}
