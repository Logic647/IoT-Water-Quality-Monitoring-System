package com.watermonitor.integration;

import com.watermonitor.common.exception.MqttConnectionException;
import com.watermonitor.common.model.SamplingDevice;
import com.watermonitor.common.model.WaterStation;
import com.watermonitor.ingest.DataIngestServiceImpl;
import com.watermonitor.ingest.monitor.OnlineMonitorImpl;
import com.watermonitor.ingest.mqtt.MqttConfig;
import com.watermonitor.ingest.mqtt.MqttSubscriber;
import com.watermonitor.ingest.mqtt.MqttSubscriberImpl;
import com.watermonitor.ingest.parse.MessageParserImpl;
import com.watermonitor.presentation.storage.SystemSnapshot;
import com.watermonitor.presentation.web.PortalApiServer;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * 物联网水质监测系统 · 成员 C 正式汇总展示主入口（纯业务消费与展示端，完全不含模拟器代码）。
 *
 * <p>数据入口仅包含：EMQX MQTT 订阅（{@code water/+/quality}）、独立模拟后台的 HTTP 转发（{@code /api/ingest/message}）
 * 以及人工采样补录（{@code /api/manual}）；经由 A → B → C 管道处理汇总后，由 {@link PortalApiServer}
 * 提供业务 REST/SSE 接口并托管 React + ECharts 深色智慧水利监控大屏（{@code frontend/dist}）。</p>
 */
public final class WaterMonitorPortalApp {

    private WaterMonitorPortalApp() {
    }

    public static void main(String[] args) throws Exception {
        Properties props = loadProperties(Path.of("config/app.properties"));
        String bindHost = envOrProp("WATER_BIND_HOST", props, "portal.bindHost", "127.0.0.1");
        int port = parseInt(envOrProp("WATER_PORT", props, "portal.port", "8080"), 8080);
        Path dataDir = Path.of(envOrProp("WATER_DATA_DIR", props, "data.dir", "data"));
        Path staticRoot = Path.of(envOrProp("WATER_STATIC_ROOT", props, "portal.staticRoot", "frontend/dist"));
        boolean mqttEnabled = Boolean.parseBoolean(envOrProp("MQTT_ENABLED", props, "mqtt.enabled", "false"));
        int expectedIntervalSec = parseInt(envOrProp("STATION_INTERVAL_SECONDS", props, "station.intervalSeconds", "10"), 10);

        // 1. B1 / B2 联调适配器（同学合并正式 B1/B2 后直接替换这两个实例即可）
        LocalDemoAdapters.DemoStationArchive stationArchive = new LocalDemoAdapters.DemoStationArchive();
        LocalDemoAdapters.DemoJudgeAdapter judgeService =
                new LocalDemoAdapters.DemoJudgeAdapter(stationArchive, LocalDemoAdapters.defaultStandards());

        // 2. B3 + C 模块加载历史持久化数据
        B3CModule b3c = new B3CModule(
                judgeService,
                code -> stationArchive.findByCode(code).map(WaterStation::getStationName).orElse(code),
                dataDir);
        SystemSnapshot snapshot = b3c.load();

        // 仅初始化站点/设备/标准基础档案（绝不在此伪造监测记录；监测数据完全由外部 EMQX/模拟后台/人工录入产生）
        if (snapshot.getStations().isEmpty()) {
            List<WaterStation> defaults = LocalDemoAdapters.defaultStations();
            stationArchive.restore(defaults);
            List<SamplingDevice> devices = new ArrayList<>();
            for (WaterStation s : defaults) {
                devices.add(new SamplingDevice("DEV-" + s.getStationCode().substring(3) + "-01",
                        s.getStationCode(), expectedIntervalSec));
            }
            snapshot.setStations(defaults);
            snapshot.setDevices(devices);
            snapshot.setStandards(new ArrayList<>(LocalDemoAdapters.defaultStandards().values()));
            b3c.saveAll(snapshot);
        } else {
            stationArchive.restore(snapshot.getStations());
        }
        b3c.bindPersistenceListeners(stationArchive, null, null);

        // 3. 成员 A 纯消费端接入（解析器 + 在线监控 + 可选 MQTT 订阅；simulator = null）
        MessageParserImpl parser = new MessageParserImpl();
        parser.setStationValidator(stationArchive::exists);
        parser.seedDedupKeys(snapshot.getRecords());

        OnlineMonitorImpl onlineMonitor = new OnlineMonitorImpl(5L);
        for (WaterStation s : stationArchive.findAll()) {
            onlineMonitor.registerStation(s.getStationCode(), s.getStationName(), expectedIntervalSec);
        }
        snapshot.getRecords().forEach(onlineMonitor::onRecord);
        onlineMonitor.refresh();

        MqttSubscriber subscriber = null;
        if (mqttEnabled) {
            MqttConfig appConfig = new MqttConfig();
            appConfig.setBrokerUrl(envOrProp("MQTT_BROKER", props, "mqtt.broker", "tcp://121.199.68.192:1883"));
            appConfig.setClientId(envOrProp("MQTT_CLIENT_ID", props, "mqtt.clientId", "app-water-portal"));
            appConfig.setUsername(envOrProp("MQTT_APP_USER", props, "mqtt.app.username", "water-app"));
            appConfig.setPassword(envOrProp("MQTT_APP_PASS", props, "mqtt.app.password", ""));
            subscriber = new MqttSubscriberImpl(appConfig);
        }

        DataIngestServiceImpl ingest = new DataIngestServiceImpl(parser, subscriber, onlineMonitor, null, false);
        ingest.setRecordProcessor(b3c);
        ingest.addProcessedListener(b3c);

        try {
            ingest.start();
        } catch (MqttConnectionException e) {
            // MQTT 初次连接失败时明确打印错误，同时保持 C 展示端启动以查阅历史数据与诊断状态
            System.err.println("[Portal] MQTT 连接失败（历史查询与 HTTP 转发仍可用）：" + e.getMessage());
            onlineMonitor.start();
        }

        // 4. 启动 C 业务展示 API 与 React 静态服务
        PortalApiServer portalServer = new PortalApiServer(bindHost, port, staticRoot, b3c, stationArchive, ingest);
        portalServer.start();

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            portalServer.stop();
            ingest.stop();
            b3c.persistenceService().flush();
        }, "water-portal-shutdown"));

        System.out.println("============================================================");
        System.out.println(" 智慧流域水质监控指挥中心 (Portal) 已启动（纯展示业务端，无内置模拟器）");
        System.out.println("   访问地址 : http://" + bindHost + ":" + portalServer.getPort() + "/");
        System.out.println("   静态目录 : " + staticRoot.toAbsolutePath());
        System.out.println("   数据目录 : " + dataDir.toAbsolutePath());
        System.out.println("   数据接入 : " + ingest.getMqttStatusMessage());
        System.out.println("============================================================");

        Thread.currentThread().join();
    }

    private static Properties loadProperties(Path path) {
        Properties props = new Properties();
        if (Files.isRegularFile(path)) {
            try (InputStream in = Files.newInputStream(path)) {
                props.load(in);
            } catch (IOException e) {
                System.err.println("读取配置文件失败：" + path + " -> " + e.getMessage());
            }
        }
        return props;
    }

    private static String envOrProp(String envKey, Properties props, String propKey, String defaultVal) {
        String env = System.getenv(envKey);
        if (env != null && !env.isBlank()) {
            return env.trim();
        }
        String prop = props.getProperty(propKey);
        if (prop != null && !prop.isBlank()) {
            return prop.trim();
        }
        return defaultVal;
    }

    private static int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value.trim());
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
