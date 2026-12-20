package com.watermonitor.sim;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 模拟报文投递器：支持 EMQX MQTT（服务器本机/公网部署）与 HTTP Relay（本地跨进程直连联调）。
 * 绝不静默降级：投递成功与失败均返回明确状态消息。
 */
public final class PacketPublisher {

    public record DeliveryResult(boolean delivered, String transportLabel, String statusMessage) {
    }

    private final SimConfig config;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .build();
    private final Map<String, MqttClient> mqttClients = new ConcurrentHashMap<>();

    public PacketPublisher(SimConfig config) {
        this.config = config;
    }

    public DeliveryResult publish(String stationCode, String topic, String payload) {
        SimConfig.TransportMode mode = config.getTransportMode();
        return switch (mode) {
            case DRY_RUN -> new DeliveryResult(true, "DRY_RUN", "仅本地生成（未向外投递）");
            case MQTT -> publishMqtt(stationCode, topic, payload);
            case HTTP_RELAY -> publishHttpRelay(topic, payload);
            case BOTH -> {
                DeliveryResult mqttRes = publishMqtt(stationCode, topic, payload);
                DeliveryResult httpRes = publishHttpRelay(topic, payload);
                List<String> msgs = new ArrayList<>();
                msgs.add("MQTT: " + mqttRes.statusMessage());
                msgs.add("HTTP: " + httpRes.statusMessage());
                yield new DeliveryResult(
                        mqttRes.delivered() && httpRes.delivered(),
                        "BOTH",
                        String.join(" | ", msgs));
            }
        };
    }

    public void closeAll() {
        for (String key : List.copyOf(mqttClients.keySet())) {
            closeMqttClient(key);
        }
    }

    private DeliveryResult publishMqtt(String stationCode, String topic, String payload) {
        try {
            MqttClient client = getOrConnectMqttClient(stationCode);
            MqttMessage msg = new MqttMessage(payload.getBytes(StandardCharsets.UTF_8));
            msg.setQos(config.getMqttQos());
            msg.setRetained(false);
            client.publish(topic, msg);
            return new DeliveryResult(true, "MQTT", "EMQX QoS" + config.getMqttQos() + " 已投递 (" + config.getMqttBrokerUrl() + ")");
        } catch (MqttException e) {
            closeMqttClient(stationCode);
            return new DeliveryResult(false, "MQTT", "EMQX 发布失败 (" + config.getMqttBrokerUrl() + ")：" + e.getMessage());
        }
    }

    private DeliveryResult publishHttpRelay(String topic, String payload) {
        String url = config.getHttpRelayUrl();
        if (url == null || url.isBlank()) {
            return new DeliveryResult(false, "HTTP_RELAY", "未配置 httpRelayUrl");
        }
        try {
            Map<String, String> envelope = new LinkedHashMap<>();
            envelope.put("topic", topic);
            envelope.put("payload", payload);
            String body = mapper.writeValueAsString(envelope);

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int code = resp.statusCode();
            if (code >= 200 && code < 300) {
                return new DeliveryResult(true, "HTTP_RELAY", "业务端已接收 (HTTP " + code + ")");
            }
            if (code == 422) {
                // 业务端解析器按规则拦截了异常测试报文（如 E01–E07），链路投递本身是成功的
                return new DeliveryResult(true, "HTTP_RELAY", "已送达并被业务端按规则拦截 (HTTP 422)");
            }
            return new DeliveryResult(false, "HTTP_RELAY", "业务端返回 HTTP " + code + "：" + trimBody(resp.body()));
        } catch (Exception e) {
            return new DeliveryResult(false, "HTTP_RELAY", "转发业务端失败 (" + url + ")：" + e.getMessage());
        }
    }

    private synchronized MqttClient getOrConnectMqttClient(String stationCode) throws MqttException {
        MqttClient client = mqttClients.get(stationCode);
        if (client != null && client.isConnected()) {
            return client;
        }
        closeMqttClient(stationCode);
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 4);
        String clientId = "sim-" + stationCode + "-" + suffix;
        client = new MqttClient(config.getMqttBrokerUrl(), clientId, new MemoryPersistence());
        MqttConnectOptions opts = new MqttConnectOptions();
        opts.setCleanSession(true);
        opts.setAutomaticReconnect(true);
        opts.setConnectionTimeout(6);
        opts.setKeepAliveInterval(30);
        if (config.getMqttUsername() != null && !config.getMqttUsername().isBlank()) {
            opts.setUserName(config.getMqttUsername());
        }
        if (config.getMqttPassword() != null && !config.getMqttPassword().isBlank()) {
            opts.setPassword(config.getMqttPassword().toCharArray());
        }
        client.connect(opts);
        mqttClients.put(stationCode, client);
        return client;
    }

    private void closeMqttClient(String stationCode) {
        MqttClient c = mqttClients.remove(stationCode);
        if (c == null) {
            return;
        }
        try {
            if (c.isConnected()) {
                c.disconnectForcibly(500, 500);
            }
        } catch (MqttException ignored) {
            // ignore
        }
        try {
            c.close();
        } catch (MqttException ignored) {
            // ignore
        }
    }

    private static String trimBody(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 140 ? s.substring(0, 140) + "..." : s;
    }
}
