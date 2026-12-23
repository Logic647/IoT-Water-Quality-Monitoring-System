package com.watermonitor.integration;

import com.watermonitor.archive.DeviceArchiveServiceImpl;
import com.watermonitor.archive.StationArchiveServiceImpl;
import com.watermonitor.common.exception.MqttConnectionException;
import com.watermonitor.common.model.SamplingDevice;
import com.watermonitor.common.model.WaterBodyType;
import com.watermonitor.common.model.WaterStation;
import com.watermonitor.ingest.DataIngestServiceImpl;
import com.watermonitor.ingest.monitor.OnlineMonitorImpl;
import com.watermonitor.ingest.mqtt.MqttConfig;
import com.watermonitor.ingest.mqtt.MqttSubscriber;
import com.watermonitor.ingest.mqtt.MqttSubscriberImpl;
import com.watermonitor.ingest.parse.MessageParserImpl;
import com.watermonitor.judge.DefaultJudgeService;
import com.watermonitor.judge.standard.DefaultStandards;
import com.watermonitor.judge.standard.InMemoryStandardConfigService;
import com.watermonitor.judge.standard.WaterQualityStandard;
import com.watermonitor.presentation.storage.JdbcPersistenceServiceImpl;
import com.watermonitor.presentation.storage.PersistenceService;
import com.watermonitor.presentation.storage.PersistenceServiceImpl;
import com.watermonitor.presentation.storage.StorageLayout;
import com.watermonitor.presentation.storage.SystemSnapshot;
import com.watermonitor.presentation.web.PortalApiServer;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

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
        boolean dbEnabled = Boolean.parseBoolean(envOrProp("WATER_DB_ENABLED", props, "db.enabled", "false"));

        // 1. 正式 B1 档案服务 + B2 标准/判定服务
        StationArchiveServiceImpl stationArchive = new StationArchiveServiceImpl();
        DeviceArchiveServiceImpl deviceArchive = new DeviceArchiveServiceImpl(stationArchive);
        stationArchive.setDeviceArchive(deviceArchive);
        InMemoryStandardConfigService standardConfig = new InMemoryStandardConfigService();
        DefaultJudgeService judgeService = new DefaultJudgeService();
        judgeService.setStationArchive(stationArchive);
        judgeService.setStandardConfig(standardConfig);

        // 2. 持久化后端：db.enabled=true 时使用 MySQL（默认仍可回退本地文件）
        PersistenceService persistence;
        String storageLabel;
        if (dbEnabled) {
            String dbUrl = envOrProp("WATER_DB_URL", props, "db.url",
                    "jdbc:mysql://127.0.0.1:3306/water?useUnicode=true&characterEncoding=utf8"
                            + "&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true"
                            + "&rewriteBatchedStatements=true");
            String dbUser = envOrProp("WATER_DB_USER", props, "db.username", "waterapp");
            String dbPassword = envOrProp("WATER_DB_PASSWORD", props, "db.password", "");
            JdbcPersistenceServiceImpl jdbc = new JdbcPersistenceServiceImpl(dbUrl, dbUser, dbPassword, dataDir);
            importLegacyDataIfDbEmpty(jdbc, dataDir);
            persistence = jdbc;
            storageLabel = "MySQL（" + dbUrl + "）";
        } else {
            persistence = new PersistenceServiceImpl(dataDir);
            storageLabel = "本地文件（" + dataDir.toAbsolutePath() + "）";
        }

        // 3. B3 + C 模块加载历史持久化数据
        B3CModule b3c = new B3CModule(
                judgeService,
                code -> stationArchive.findByCode(code).map(WaterStation::getStationName).orElse(code),
                persistence);
        SystemSnapshot snapshot = b3c.load();

        // 仅初始化站点/设备/标准基础档案（绝不在此伪造监测记录；监测数据完全由外部 EMQX/模拟后台/人工录入产生）
        boolean dirty = false;

        List<WaterStation> stations = snapshot.getStations();
        if (stations == null || stations.isEmpty()) {
            stations = LocalDemoAdapters.defaultStations();
            dirty = true;
        }
        for (WaterStation station : stations) {
            stationArchive.addStation(station);
        }

        List<SamplingDevice> devices = snapshot.getDevices();
        if (devices == null || devices.isEmpty()) {
            devices = new ArrayList<>();
            for (WaterStation station : stations) {
                devices.add(new SamplingDevice(
                        "DEV-" + station.getStationCode().substring(3) + "-01",
                        station.getStationCode(), expectedIntervalSec));
            }
            dirty = true;
        }
        for (SamplingDevice device : devices) {
            deviceArchive.addDevice(device);
        }

        List<WaterQualityStandard> standards = new ArrayList<>(
                snapshot.getStandards() == null ? List.of() : snapshot.getStandards());
        Set<WaterBodyType> configuredTypes = EnumSet.noneOf(WaterBodyType.class);
        for (WaterQualityStandard standard : standards) {
            if (standard != null && standard.getWaterBodyType() != null) {
                configuredTypes.add(standard.getWaterBodyType());
            }
        }
        for (WaterBodyType type : WaterBodyType.values()) {
            if (!configuredTypes.contains(type)) {
                standards.add(DefaultStandards.forBodyType(type));
                dirty = true;
            }
        }
        for (WaterQualityStandard standard : standards) {
            standardConfig.saveStandard(standard);
        }

        if (dirty) {
            snapshot.setStations(stations);
            snapshot.setDevices(devices);
            snapshot.setStandards(standards);
            b3c.saveAll(snapshot);
        }
        b3c.bindPersistenceListeners(stationArchive, deviceArchive, standardConfig);

        // 4. 成员 A 纯消费端接入（解析器 + 在线监控 + 可选 MQTT 订阅；simulator = null）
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

        // 5. 启动 C 业务展示 API 与 React 静态服务
        PortalApiServer portalServer = new PortalApiServer(
                bindHost, port, staticRoot, b3c, stationArchive, standardConfig, ingest);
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
        System.out.println("   存储后端 : " + storageLabel);
        System.out.println("   数据接入 : " + ingest.getMqttStatusMessage());
        System.out.println("============================================================");

        Thread.currentThread().join();
    }

    /**
     * 首次切换到 MySQL 且库中没有任何业务数据时，把旧版本地文件（data/）中的数据导入数据库，
     * 保证历史记录不丢失；数据库已有数据时不做任何覆盖。
     */
    private static void importLegacyDataIfDbEmpty(JdbcPersistenceServiceImpl db, Path dataDir) {
        SystemSnapshot current = db.loadAll();
        if (!current.getStations().isEmpty() || !current.getRecords().isEmpty()) {
            return;
        }
        boolean hasStationFile = Files.isRegularFile(dataDir.resolve(StorageLayout.STATIONS_FILE));
        boolean hasRecordFile = Files.isRegularFile(dataDir.resolve(StorageLayout.RECORDS_FILE));
        if (!hasStationFile && !hasRecordFile) {
            return;
        }
        SystemSnapshot legacy = new PersistenceServiceImpl(dataDir).loadAll();
        if (legacy.getStations().isEmpty() && legacy.getRecords().isEmpty()) {
            return;
        }
        db.saveAll(legacy);
        System.out.println("[Portal] 已将本地文件历史数据导入 MySQL：站点 " + legacy.getStations().size()
                + " 个，记录 " + legacy.getRecords().size() + " 条，告警 " + legacy.getAlerts().size() + " 条");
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
