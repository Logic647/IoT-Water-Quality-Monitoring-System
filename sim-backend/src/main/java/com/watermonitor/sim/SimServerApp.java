package com.watermonitor.sim;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * 独立水质模拟发数后台主入口（面向阿里云服务器 EMQX 部署及本地跨进程联调）。
 */
public final class SimServerApp {

    private SimServerApp() {
    }

    public static void main(String[] args) throws Exception {
        Path configPath = Path.of(envOrDefault("SIM_CONFIG", "config/sim.properties"));
        Properties props = loadProperties(configPath);

        SimConfig config = new SimConfig();
        config.setBindHost(envOrProp("SIM_BIND_HOST", props, "sim.bindHost", "127.0.0.1"));
        config.setPort(parseInt(envOrProp("SIM_PORT", props, "sim.port", "8090"), 8090));
        config.setTransportMode(SimConfig.TransportMode.valueOf(
                envOrProp("SIM_TRANSPORT", props, "sim.transport", "HTTP_RELAY").toUpperCase()));
        config.setMqttBrokerUrl(envOrProp("MQTT_BROKER", props, "mqtt.broker", "tcp://127.0.0.1:1883"));
        config.setMqttUsername(envOrProp("MQTT_SIM_USER", props, "mqtt.username", "water-sim"));
        config.setMqttPassword(envOrProp("MQTT_SIM_PASS", props, "mqtt.password", ""));
        config.setHttpRelayUrl(envOrProp("SIM_HTTP_RELAY_URL", props, "relay.url", "http://127.0.0.1:8080/api/ingest/message"));
        config.setDefaultIntervalSeconds(parseInt(envOrProp("SIM_INTERVAL_SECONDS", props, "sim.intervalSeconds", "10"), 10));
        config.setAutoStart(Boolean.parseBoolean(envOrProp("SIM_AUTO_START", props, "sim.autoStart", "true")));

        Path webRoot = Path.of(envOrProp("SIM_WEB_ROOT", props, "sim.webRoot", "web"));

        SimEngine engine = new SimEngine(config);
        engine.loadDefaultStations();

        SimAdminServer adminServer = new SimAdminServer(engine, webRoot);
        adminServer.start();

        if (config.isAutoStart()) {
            engine.start();
        }

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            adminServer.stop();
            engine.stop();
        }, "sim-shutdown"));

        System.out.println("============================================================");
        System.out.println(" 水质模拟发数后台 (water-sim-backend) 已启动");
        System.out.println("   控制台地址 : http://" + config.getBindHost() + ":" + adminServer.getPort() + "/");
        System.out.println("   传输模式   : " + config.getTransportMode());
        System.out.println("   MQTT 目标  : " + config.getMqttBrokerUrl() + " (user=" + config.getMqttUsername() + ")");
        System.out.println("   HTTP 转发  : " + config.getHttpRelayUrl());
        System.out.println("   自动发数   : " + config.isAutoStart() + "（周期 " + config.getDefaultIntervalSeconds() + "s）");
        System.out.println("============================================================");

        Thread.currentThread().join();
    }

    private static Properties loadProperties(Path path) {
        Properties p = new Properties();
        if (Files.isRegularFile(path)) {
            try (InputStream in = Files.newInputStream(path)) {
                p.load(in);
            } catch (IOException e) {
                System.err.println("[SimServer] 读取配置失败：" + path + " -> " + e.getMessage());
            }
        }
        return p;
    }

    private static String envOrDefault(String key, String fallback) {
        String v = System.getenv(key);
        return (v == null || v.isBlank()) ? fallback : v.trim();
    }

    private static String envOrProp(String envKey, Properties props, String propKey, String fallback) {
        String env = System.getenv(envKey);
        if (env != null && !env.isBlank()) {
            return env.trim();
        }
        String prop = props.getProperty(propKey);
        if (prop != null && !prop.isBlank()) {
            return prop.trim();
        }
        return fallback;
    }

    private static int parseInt(String val, int fallback) {
        try {
            return Integer.parseInt(val.trim());
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
