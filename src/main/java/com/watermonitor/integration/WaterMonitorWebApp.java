package com.watermonitor.integration;

import com.watermonitor.common.model.SamplingDevice;
import com.watermonitor.common.model.WaterStation;
import com.watermonitor.ingest.DataIngestServiceImpl;
import com.watermonitor.ingest.monitor.OnlineMonitorImpl;
import com.watermonitor.ingest.mqtt.MqttConfig;
import com.watermonitor.ingest.mqtt.MqttSubscriber;
import com.watermonitor.ingest.mqtt.MqttSubscriberImpl;
import com.watermonitor.ingest.parse.MessageParserImpl;
import com.watermonitor.ingest.simulate.SensorSimulatorImpl;
import com.watermonitor.ingest.simulate.SimulationScenario;
import com.watermonitor.ingest.simulate.SimulationStationConfig;
import com.watermonitor.presentation.storage.SystemSnapshot;
import com.watermonitor.presentation.web.WebDashboardServer;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * 物联网水质监测系统 Web 版主入口（A + B3 + C 完整运行 + B1/B2 可替换联调适配器）。
 *
 * <p>支持零配置本地启动（默认端口 8080，数据落盘 {@code data/}，内置 4 类水体演示站点与本地回环仿真），
 * 也支持通过环境变量或 {@code config/app.properties} 接入阿里云 EMQX 1883。</p>
 */
public final class WaterMonitorWebApp {

    private WaterMonitorWebApp() {
    }

    public static void main(String[] args) throws Exception {
        Properties props = loadProperties(Path.of("config/app.properties"));
        int port = parseInt(envOrProp("WATER_PORT", props, "web.port", "8080"), 8080);
        Path dataDir = Path.of(envOrProp("WATER_DATA_DIR", props, "data.dir", "data"));
        Path webRoot = Path.of(envOrProp("WATER_WEB_ROOT", props, "web.root", "web"));
        boolean mqttEnabled = Boolean.parseBoolean(envOrProp("MQTT_ENABLED", props, "mqtt.enabled", "false"));
        boolean autoStartSim = Boolean.parseBoolean(envOrProp("SIM_AUTO_START", props, "simulator.autoStart", "true"));
        int simIntervalSec = parseInt(envOrProp("SIM_INTERVAL_SECONDS", props, "simulator.intervalSeconds", "10"), 10);

        // 1. B1 / B2 联调适配器（后续同学完成 B1/B2 正式实现后直接替换这两个构造即可）
        LocalDemoAdapters.DemoStationArchive stationArchive = new LocalDemoAdapters.DemoStationArchive();
        LocalDemoAdapters.DemoJudgeAdapter judgeService =
                new LocalDemoAdapters.DemoJudgeAdapter(stationArchive, LocalDemoAdapters.defaultStandards());

        // 2. B3 + C 核心模块加载历史持久化数据
        B3CModule b3c = new B3CModule(
                judgeService,
                code -> stationArchive.findByCode(code).map(WaterStation::getStationName).orElse(code),
                dataDir);
        SystemSnapshot snapshot = b3c.load();

        // 首次启动且无站点档案时，初始化 4 个覆盖河道/湖泊/水库/饮用水源地的默认站点与设备
        if (snapshot.getStations().isEmpty()) {
            List<WaterStation> defaults = LocalDemoAdapters.defaultStations();
            stationArchive.restore(defaults);
            List<SamplingDevice> devices = new ArrayList<>();
            for (WaterStation s : defaults) {
                devices.add(new SamplingDevice("DEV-" + s.getStationCode().substring(3) + "-01",
                        s.getStationCode(), simIntervalSec));
            }
            snapshot.setStations(defaults);
            snapshot.setDevices(devices);
            snapshot.setStandards(new ArrayList<>(LocalDemoAdapters.defaultStandards().values()));
            b3c.saveAll(snapshot);
        } else {
            stationArchive.restore(snapshot.getStations());
        }
        b3c.bindPersistenceListeners(stationArchive, null, null);

        // 3. 成员 A：解析器 + 在线监控 + 模拟器 + MQTT 订阅 + 接入服务
        MessageParserImpl parser = new MessageParserImpl();
        parser.setStationValidator(stationArchive::exists);
        parser.seedDedupKeys(snapshot.getRecords());

        OnlineMonitorImpl onlineMonitor = new OnlineMonitorImpl(5L);
        for (WaterStation s : stationArchive.findAll()) {
            onlineMonitor.registerStation(s.getStationCode(), s.getStationName(), simIntervalSec);
        }
        snapshot.getRecords().forEach(onlineMonitor::onRecord);
        onlineMonitor.refresh();

        MqttSubscriber subscriber = null;
        MqttConfig simMqttConfig = null;
        if (mqttEnabled) {
            MqttConfig appConfig = new MqttConfig();
            appConfig.setBrokerUrl(envOrProp("MQTT_BROKER", props, "mqtt.broker", "tcp://121.199.68.192:1883"));
            appConfig.setClientId(envOrProp("MQTT_CLIENT_ID", props, "mqtt.clientId", "app-water-web"));
            appConfig.setUsername(envOrProp("MQTT_APP_USER", props, "mqtt.app.username", "water-app"));
            appConfig.setPassword(envOrProp("MQTT_APP_PASS", props, "mqtt.app.password", ""));
            subscriber = new MqttSubscriberImpl(appConfig);

            simMqttConfig = new MqttConfig();
            simMqttConfig.setBrokerUrl(appConfig.getBrokerUrl());
            simMqttConfig.setUsername(envOrProp("MQTT_SIM_USER", props, "mqtt.sim.username", "water-sim"));
            simMqttConfig.setPassword(envOrProp("MQTT_SIM_PASS", props, "mqtt.sim.password", ""));
        }

        SensorSimulatorImpl simulator = new SensorSimulatorImpl(simMqttConfig, mqttEnabled);
        for (WaterStation s : stationArchive.findAll()) {
            simulator.addStation(new SimulationStationConfig(
                    s.getStationCode(),
                    "DEV-" + s.getStationCode().substring(3) + "-01",
                    simIntervalSec,
                    SimulationScenario.NORMAL));
        }

        DataIngestServiceImpl ingest = new DataIngestServiceImpl(
                parser, subscriber, onlineMonitor, simulator, !mqttEnabled);
        ingest.setRecordProcessor(b3c);
        ingest.addProcessedListener(b3c);
        ingest.start();

        // 4. 启动 Web 前端服务
        WebDashboardServer webServer = new WebDashboardServer(port, webRoot, b3c, stationArchive, ingest);
        webServer.start();

        // 首次冷启动时给每站立刻生成一条初始数据，避免看板首屏空白
        if (snapshot.getRecords().isEmpty()) {
            for (WaterStation s : stationArchive.findAll()) {
                simulator.publishOnce(s.getStationCode());
            }
        }
        if (autoStartSim) {
            simulator.start();
        }

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            webServer.stop();
            ingest.stop();
            b3c.persistenceService().flush();
        }, "water-shutdown"));

        System.out.println("============================================================");
        System.out.println(" 物联网水质监测系统 Web 服务已启动");
        System.out.println("   访问地址 : http://127.0.0.1:" + webServer.getPort() + "/");
        System.out.println("   数据目录 : " + dataDir.toAbsolutePath());
        System.out.println("   接入模式 : " + ingest.getMqttStatusMessage());
        System.out.println("   仿真周期 : " + simIntervalSec + " 秒（自动启动=" + autoStartSim + "）");
        System.out.println("============================================================");

        // 主线程保持运行直至收到 SIGINT/SIGTERM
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
