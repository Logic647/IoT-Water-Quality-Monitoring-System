package com.watermonitor.sim;

/**
 * 模拟发数后台运行配置。
 */
public final class SimConfig {

    public enum TransportMode {
        /** 仅通过 EMQX MQTT 发布（服务器部署默认模式，连本机 127.0.0.1:1883） */
        MQTT,
        /** 仅通过 HTTP Relay POST 到业务端 /api/ingest/message（本地免 1883 联调模式） */
        HTTP_RELAY,
        /** 同时发布到 MQTT 与 HTTP Relay */
        BOTH,
        /** 干跑模式：只生成报文并记录发包日志，不向外投递 */
        DRY_RUN
    }

    private String bindHost = "127.0.0.1";
    private int port = 8090;
    private TransportMode transportMode = TransportMode.HTTP_RELAY;

    private String mqttBrokerUrl = "tcp://127.0.0.1:1883";
    private String mqttUsername = "water-sim";
    private String mqttPassword = "";
    private int mqttQos = 1;

    private String httpRelayUrl = "http://127.0.0.1:8080/api/ingest/message";
    private int defaultIntervalSeconds = 10;
    private boolean autoStart = false;

    public String getBindHost() {
        return bindHost;
    }

    public void setBindHost(String bindHost) {
        this.bindHost = bindHost;
    }

    public int getPort() {
        return port;
    }

    public void setPort(int port) {
        this.port = port;
    }

    public TransportMode getTransportMode() {
        return transportMode;
    }

    public void setTransportMode(TransportMode transportMode) {
        this.transportMode = transportMode == null ? TransportMode.HTTP_RELAY : transportMode;
    }

    public String getMqttBrokerUrl() {
        return mqttBrokerUrl;
    }

    public void setMqttBrokerUrl(String mqttBrokerUrl) {
        this.mqttBrokerUrl = mqttBrokerUrl;
    }

    public String getMqttUsername() {
        return mqttUsername;
    }

    public void setMqttUsername(String mqttUsername) {
        this.mqttUsername = mqttUsername;
    }

    public String getMqttPassword() {
        return mqttPassword;
    }

    public void setMqttPassword(String mqttPassword) {
        this.mqttPassword = mqttPassword;
    }

    public int getMqttQos() {
        return mqttQos;
    }

    public void setMqttQos(int mqttQos) {
        this.mqttQos = mqttQos;
    }

    public String getHttpRelayUrl() {
        return httpRelayUrl;
    }

    public void setHttpRelayUrl(String httpRelayUrl) {
        this.httpRelayUrl = httpRelayUrl;
    }

    public int getDefaultIntervalSeconds() {
        return defaultIntervalSeconds;
    }

    public void setDefaultIntervalSeconds(int defaultIntervalSeconds) {
        this.defaultIntervalSeconds = Math.min(3600, Math.max(1, defaultIntervalSeconds));
    }

    public boolean isAutoStart() {
        return autoStart;
    }

    public void setAutoStart(boolean autoStart) {
        this.autoStart = autoStart;
    }
}
