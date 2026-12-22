package com.watermonitor.ingest.mqtt;

import com.watermonitor.common.event.ParseIssueListener;
import com.watermonitor.common.event.RecordListener;
import com.watermonitor.common.exception.MqttConnectionException;
import com.watermonitor.common.parse.ParseIssue;
import com.watermonitor.common.parse.ParseIssueLevel;
import com.watermonitor.common.parse.ParseResult;
import com.watermonitor.ingest.parse.MessageParser;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * MQTT 订阅客户端实现（成员 A）。
 *
 * <p>职责：连接 EMQX、订阅 {@code water/+/quality}、断线指数退避重连并自动重订阅。
 * 收到载荷后交给 {@link MessageParser} 解析；合法记录通过 {@link RecordListener} 广播，
 * 异常通过 {@link ParseIssueListener} 广播。</p>
 *
 * <p>重连退避：1s → 2s → 4s → … 上限 60s（《报文格式规范》§5），重连成功后自动重订阅。</p>
 *
 * @since 1.0
 */
public class MqttSubscriberImpl implements MqttSubscriber {

    private static final Logger LOGGER = Logger.getLogger(MqttSubscriberImpl.class.getName());
    private static final int MAX_RECONNECT_DELAY_SECONDS = 60;

    private final MqttConfig config;
    private final List<RecordListener> recordListeners = new CopyOnWriteArrayList<>();
    private final List<ParseIssueListener> issueListeners = new CopyOnWriteArrayList<>();

    private volatile MessageParser parser;
    private volatile MqttClient client;
    private volatile ScheduledExecutorService reconnectScheduler;
    private volatile boolean reconnectScheduled;
    private volatile int reconnectAttempts;

    public MqttSubscriberImpl(MqttConfig config) {
        this.config = config == null ? new MqttConfig() : config;
    }

    @Override
    public synchronized void connect() {
        if (client != null && client.isConnected()) {
            return;
        }
        if (parser == null) {
            throw new IllegalStateException("必须先 setMessageParser 再 connect");
        }
        try {
            MqttClient newClient = new MqttClient(config.getBrokerUrl(), config.getClientId());
            newClient.setCallback(new MqttCallbackExtended() {
                @Override
                public void connectComplete(boolean reconnect, String serverURI) {
                    LOGGER.info("MQTT 连接完成 serverURI=" + serverURI + " reconnect=" + reconnect);
                }

                @Override
                public void connectionLost(Throwable cause) {
                    LOGGER.log(Level.WARNING, "MQTT 连接断开", cause);
                    scheduleReconnect();
                }

                @Override
                public void messageArrived(String topic, MqttMessage message) {
                    handleMessage(topic, message);
                }

                @Override
                public void deliveryComplete(
                        org.eclipse.paho.client.mqttv3.IMqttDeliveryToken token) {
                }
            });

            MqttConnectOptions options = new MqttConnectOptions();
            options.setCleanSession(config.isCleanSession());
            options.setKeepAliveInterval(config.getKeepAliveSeconds());
            options.setConnectionTimeout(config.getConnectionTimeoutSeconds());
            if (config.getUsername() != null && !config.getUsername().isBlank()) {
                options.setUserName(config.getUsername());
                options.setPassword(config.getPassword() == null
                        ? new char[0] : config.getPassword().toCharArray());
            }

            newClient.connect(options);
            newClient.subscribe(config.getTopicFilter(), config.getQos());
            this.client = newClient;
            reconnectAttempts = 0;
        } catch (MqttException ex) {
            throw new MqttConnectionException("MQTT 连接失败：" + ex.getMessage(), ex);
        }
    }

    @Override
    public synchronized void disconnect() {
        reconnectScheduled = false;
        MqttClient current = client;
        client = null;
        if (current != null) {
            try {
                if (current.isConnected()) {
                    current.disconnect();
                }
                current.close();
            } catch (MqttException ex) {
                LOGGER.log(Level.WARNING, "MQTT 断开失败", ex);
            }
        }
        if (reconnectScheduler != null) {
            reconnectScheduler.shutdownNow();
            reconnectScheduler = null;
        }
    }

    @Override
    public boolean isConnected() {
        MqttClient current = client;
        return current != null && current.isConnected();
    }

    @Override
    public void subscribe(String topicFilter) {
        MqttClient current = client;
        if (current == null || !current.isConnected()) {
            throw new MqttConnectionException("当前未连接，无法订阅");
        }
        try {
            current.subscribe(topicFilter, config.getQos());
            config.setTopicFilter(topicFilter);
        } catch (MqttException ex) {
            throw new MqttConnectionException("订阅失败：" + topicFilter, ex);
        }
    }

    @Override
    public void setMessageParser(MessageParser parser) {
        this.parser = parser;
    }

    @Override
    public void addRecordListener(RecordListener listener) {
        if (listener != null) {
            recordListeners.add(listener);
        }
    }

    @Override
    public void addParseIssueListener(ParseIssueListener listener) {
        if (listener != null) {
            issueListeners.add(listener);
        }
    }

    @Override
    public MqttConfig getConfig() {
        return config;
    }

    private void handleMessage(String topic, MqttMessage message) {
        MessageParser current = parser;
        if (current == null) {
            return;
        }
        String payload = new String(message.getPayload(), StandardCharsets.UTF_8);
        ParseResult result = current.parse(topic, payload);

        for (ParseIssue issue : result.getIssues()) {
            if (issue.getLevel() != ParseIssueLevel.INFO) {
                for (ParseIssueListener listener : issueListeners) {
                    listener.onIssue(issue);
                }
            }
        }

        if (result.isAccepted() && result.getRecord() != null) {
            for (RecordListener listener : recordListeners) {
                listener.onRecord(result.getRecord());
            }
        }
    }

    private synchronized void scheduleReconnect() {
        if (reconnectScheduled || client == null) {
            return;
        }
        reconnectScheduled = true;
        long delay = Math.min(MAX_RECONNECT_DELAY_SECONDS,
                1L << Math.min(reconnectAttempts, 6));
        if (reconnectScheduler == null) {
            reconnectScheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "mqtt-reconnect");
                thread.setDaemon(true);
                return thread;
            });
        }
        reconnectScheduler.schedule(this::attemptReconnect, delay, TimeUnit.SECONDS);
    }

    private void attemptReconnect() {
        try {
            reconnectScheduled = false;
            connect();
        } catch (MqttConnectionException ex) {
            reconnectAttempts++;
            scheduleReconnect();
        }
    }
}
