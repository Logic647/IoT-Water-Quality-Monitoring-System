package com.watermonitor.ingest.mqtt;

import com.watermonitor.common.event.ParseIssueListener;
import com.watermonitor.common.event.RecordListener;
import com.watermonitor.common.exception.MqttConnectionException;
import com.watermonitor.ingest.parse.MessageParser;

/**
 * MQTT 订阅客户端（成员 A）。
 *
 * <p>职责：连接 EMQX、订阅 {@code water/+/quality}、断线指数退避重连并自动重订阅。
 * 收到载荷后交给 {@link MessageParser} 解析；合法记录通过 {@link RecordListener} 广播，
 * 异常通过 {@link ParseIssueListener} 广播。</p>
 *
 * @since 1.0
 */
public interface MqttSubscriber {

    /** 建立连接并完成首次订阅；失败抛 {@link MqttConnectionException}。 */
    void connect();

    /** 断开连接并停止重连；重复调用应安全。 */
    void disconnect();

    boolean isConnected();

    /**
     * 切换订阅主题并重新订阅，默认 {@code water/+/quality}。
     *
     * @throws MqttConnectionException 当前未连接或订阅失败
     */
    void subscribe(String topicFilter);

    /** 设置解析器；必须在 {@link #connect()} 前调用。 */
    void setMessageParser(MessageParser parser);

    void addRecordListener(RecordListener listener);

    void addParseIssueListener(ParseIssueListener listener);

    MqttConfig getConfig();
}
