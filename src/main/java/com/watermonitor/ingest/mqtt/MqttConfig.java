package com.watermonitor.ingest.mqtt;

/**
 * MQTT 连接参数。默认值对应《报文格式规范》§5 与阿里云 EMQX 部署。
 *
 * <p>用户名/密码不要写死在源码里，应由配置文件注入（参见 deploy/emqx/.env.example）。</p>
 *
 * @since 1.0
 */
public class MqttConfig {

    private String brokerUrl = "tcp://121.199.68.192:1883"; // 服务器地址（tcp://IP:端口）
    private String clientId = "app-water";                 // 客户端唯一 ID
    private String username;                               // 登录用户名（为空则不填）
    private String password;                               // 登录密码（为空则不填）

    /** 主程序订阅主题，单级通配只收一层站点编号。 */
    private String topicFilter = "water/+/quality";

    /** QoS 固定 1，重复报文靠 (stationCode, collectTime) 去重。 */
    private int qos = 1;

    /** 客户端 Clean Start，应用重启不拉取历史积压。 */
    private boolean cleanSession = true;

    private int keepAliveSeconds = 60;            // 心跳间隔（秒），定时告诉服务器"我还在"
    private int connectionTimeoutSeconds = 10;    // 连接超时（秒）

    /** 指数退避重连上限，秒。 */
    private int maxReconnectDelaySeconds = 60;

    public String getBrokerUrl() {
        return brokerUrl;
    }

    public void setBrokerUrl(String brokerUrl) {
        this.brokerUrl = brokerUrl;
    }

    public String getClientId() {
        return clientId;
    }

    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getTopicFilter() {
        return topicFilter;
    }

    public void setTopicFilter(String topicFilter) {
        this.topicFilter = topicFilter;
    }

    public int getQos() {
        return qos;
    }

    public void setQos(int qos) {
        this.qos = qos;
    }

    public boolean isCleanSession() {
        return cleanSession;
    }

    public void setCleanSession(boolean cleanSession) {
        this.cleanSession = cleanSession;
    }

    public int getKeepAliveSeconds() {
        return keepAliveSeconds;
    }

    public void setKeepAliveSeconds(int keepAliveSeconds) {
        this.keepAliveSeconds = keepAliveSeconds;
    }

    public int getConnectionTimeoutSeconds() {
        return connectionTimeoutSeconds;
    }

    public void setConnectionTimeoutSeconds(int connectionTimeoutSeconds) {
        this.connectionTimeoutSeconds = connectionTimeoutSeconds;
    }

    public int getMaxReconnectDelaySeconds() {
        return maxReconnectDelaySeconds;
    }

    public void setMaxReconnectDelaySeconds(int maxReconnectDelaySeconds) {
        this.maxReconnectDelaySeconds = maxReconnectDelaySeconds;
    }
}
