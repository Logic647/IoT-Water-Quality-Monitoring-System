package com.watermonitor.ingest.mqtt;

import com.watermonitor.common.event.ParseIssueListener;
import com.watermonitor.common.event.RecordListener;
import com.watermonitor.common.exception.MqttConnectionException;
import com.watermonitor.common.parse.ParseIssue;
import com.watermonitor.common.parse.ParseResult;
import com.watermonitor.ingest.parse.MessageParser;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * {@link MqttSubscriber} 默认实现：基于 Eclipse Paho v3 连接 EMQX，
 * 支持指数退避重连（1s → 2s → 4s → … → maxReconnectDelaySeconds）与重连自动重订阅。
 */
public final class MqttSubscriberImpl implements MqttSubscriber {

    private final MqttConfig config;
    private final List<RecordListener> recordListeners = new CopyOnWriteArrayList<>();
    private final List<ParseIssueListener> issueListeners = new CopyOnWriteArrayList<>();
    private final AtomicBoolean desiredConnected = new AtomicBoolean(false);
    private final ScheduledExecutorService reconnectExecutor =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "mqtt-subscriber-reconnect");
                t.setDaemon(true);
                return t;
            });

    private volatile MessageParser parser;
    private volatile MqttClient client;
    private volatile ScheduledFuture<?> reconnectFuture;
    private volatile int currentDelaySeconds = 1;
    private volatile String lastError;

    public MqttSubscriberImpl(MqttConfig config) {
        this.config = Objects.requireNonNull(config, "config 不能为空");
    }

    @Override
    public synchronized void connect() {
        if (parser == null) {
            throw new IllegalStateException("必须先通过 setMessageParser 注入解析器再调用 connect()");
        }
        desiredConnected.set(true);
        cancelPendingReconnect();
        try {
            ensureClient();
            if (!client.isConnected()) {
                client.connect(buildOptions());
            }
            client.subscribe(config.getTopicFilter(), config.getQos());
            currentDelaySeconds = 1;
            lastError = null;
        } catch (MqttException e) {
            lastError = e.getMessage();
            throw new MqttConnectionException(
                    "连接 EMQX 失败 (" + config.getBrokerUrl() + ")：" + e.getMessage(), e);
        }
    }

    @Override
    public synchronized void disconnect() {
        desiredConnected.set(false);
        cancelPendingReconnect();
        if (client != null) {
            try {
                if (client.isConnected()) {
                    client.disconnectForcibly(1000, 1000);
                }
            } catch (MqttException ignored) {
                // 断开清理阶段忽略异常
            }
            try {
                client.close();
            } catch (MqttException ignored) {
                // 关闭阶段忽略异常
            }
            client = null;
        }
    }

    @Override
    public boolean isConnected() {
        MqttClient c = this.client;
        return c != null && c.isConnected();
    }

    @Override
    public synchronized void subscribe(String topicFilter) {
        if (topicFilter == null || topicFilter.isBlank()) {
            throw new IllegalArgumentException("topicFilter 不能为空");
        }
        config.setTopicFilter(topicFilter);
        if (!isConnected()) {
            throw new MqttConnectionException("当前未连接 EMQX，无法订阅：" + topicFilter);
        }
        try {
            client.subscribe(topicFilter, config.getQos());
        } catch (MqttException e) {
            throw new MqttConnectionException("订阅主题失败 (" + topicFilter + ")：" + e.getMessage(), e);
        }
    }

    @Override
    public void setMessageParser(MessageParser parser) {
        this.parser = Objects.requireNonNull(parser, "parser 不能为空");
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

    /** 最近一次连接或断线错误信息，供界面状态栏诊断展示。 */
    public String getLastError() {
        return lastError;
    }

    private void ensureClient() throws MqttException {
        if (client != null) {
            return;
        }
        client = new MqttClient(config.getBrokerUrl(), config.getClientId(), new MemoryPersistence());
        client.setCallback(new MqttCallbackExtended() {
            @Override
            public void connectComplete(boolean reconnect, String serverURI) {
                currentDelaySeconds = 1;
                lastError = null;
                if (reconnect) {
                    try {
                        client.subscribe(config.getTopicFilter(), config.getQos());
                    } catch (MqttException e) {
                        lastError = "重连后重订阅失败：" + e.getMessage();
                        System.err.println(lastError);
                    }
                }
            }

            @Override
            public void connectionLost(Throwable cause) {
                lastError = cause == null ? "连接中断" : cause.getMessage();
                System.err.println("[MQTT] 连接断开：" + lastError);
                if (desiredConnected.get()) {
                    scheduleReconnect();
                }
            }

            @Override
            public void messageArrived(String topic, MqttMessage message) {
                String payload = message == null
                        ? ""
                        : new String(message.getPayload(), StandardCharsets.UTF_8);
                handleIncoming(topic, payload);
            }

            @Override
            public void deliveryComplete(IMqttDeliveryToken token) {
                // 订阅端不发送消息
            }
        });
    }

    private MqttConnectOptions buildOptions() {
        MqttConnectOptions options = new MqttConnectOptions();
        options.setCleanSession(config.isCleanSession());
        options.setKeepAliveInterval(config.getKeepAliveSeconds());
        options.setConnectionTimeout(config.getConnectionTimeoutSeconds());
        // 由本类按规范执行 1s->2s->4s->...->maxReconnectDelaySeconds 指数退避重连
        options.setAutomaticReconnect(false);
        if (config.getUsername() != null && !config.getUsername().isBlank()) {
            options.setUserName(config.getUsername());
        }
        if (config.getPassword() != null && !config.getPassword().isEmpty()) {
            options.setPassword(config.getPassword().toCharArray());
        }
        return options;
    }

    private void handleIncoming(String topic, String payload) {
        MessageParser activeParser = this.parser;
        if (activeParser == null) {
            return;
        }
        ParseResult result = activeParser.parse(topic, payload);
        for (ParseIssue issue : result.getIssues()) {
            for (ParseIssueListener listener : issueListeners) {
                try {
                    listener.onIssue(issue);
                } catch (RuntimeException e) {
                    System.err.println("ParseIssueListener 异常：" + e.getMessage());
                }
            }
        }
        if (result.isAccepted() && result.getRecord() != null) {
            for (RecordListener listener : recordListeners) {
                try {
                    listener.onRecord(result.getRecord());
                } catch (RuntimeException e) {
                    System.err.println("RecordListener 异常：" + e.getMessage());
                }
            }
        }
    }

    private synchronized void scheduleReconnect() {
        if (!desiredConnected.get()) {
            return;
        }
        cancelPendingReconnect();
        int delay = currentDelaySeconds;
        int maxDelay = Math.max(1, config.getMaxReconnectDelaySeconds());
        currentDelaySeconds = Math.min(maxDelay, delay * 2);

        reconnectFuture = reconnectExecutor.schedule(() -> {
            if (!desiredConnected.get()) {
                return;
            }
            synchronized (MqttSubscriberImpl.this) {
                try {
                    ensureClient();
                    if (!client.isConnected()) {
                        client.connect(buildOptions());
                    }
                    client.subscribe(config.getTopicFilter(), config.getQos());
                    currentDelaySeconds = 1;
                    lastError = null;
                    System.out.println("[MQTT] 重连成功并已重新订阅 " + config.getTopicFilter());
                } catch (MqttException e) {
                    lastError = "重连失败（" + delay + "s 后重试）：" + e.getMessage();
                    System.err.println("[MQTT] " + lastError);
                    scheduleReconnect();
                }
            }
        }, delay, TimeUnit.SECONDS);
    }

    private void cancelPendingReconnect() {
        ScheduledFuture<?> future = this.reconnectFuture;
        if (future != null) {
            future.cancel(false);
            this.reconnectFuture = null;
        }
    }
}
