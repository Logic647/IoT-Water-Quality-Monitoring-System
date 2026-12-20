package com.watermonitor.ingest.simulate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.watermonitor.common.model.DataSource;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.ingest.mqtt.MqttConfig;
import com.watermonitor.presentation.storage.StorageLayout;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * {@link SensorSimulator} 默认实现（成员 A）。
 *
 * <p>为每个模拟站点维护独立调度任务与场景状态，覆盖任务书全部 6 种测试场景：</p>
 * <ul>
 *     <li>{@link SimulationScenario#NORMAL}：在基线附近小幅正常波动；</li>
 *     <li>{@link SimulationScenario#SINGLE_FACTOR_EXCEED}：仅 pH 或氨氮单因子超标；</li>
 *     <li>{@link SimulationScenario#MULTI_FACTOR_EXCEED}：多项指标同时超标；</li>
 *     <li>{@link SimulationScenario#CONTINUOUS_EXCEED}：连续 3 条超标后第 4 条恢复正常循环；</li>
 *     <li>{@link SimulationScenario#OUT_OF_RANGE}：发出 pH=16.2 超物理量程非法报文（触发 E04）；</li>
 *     <li>{@link SimulationScenario#STOP_REPORTING}：停止上报（触发离线置顶）。</li>
 * </ul>
 *
 * <p>支持两种发布模式：配置 {@link MqttConfig} 且启用 MQTT 时按《报文格式规范》§5 以
 * {@code sim-{stationCode}-{4位随机}} 身份向 EMQX 发布 QoS1 报文；未启用或离线演示时
 * 通过 {@link PublishListener} 本地回环直投解析管道，确保无公网 1883 时仍可完整联调。</p>
 */
public final class SensorSimulatorImpl implements SensorSimulator {

    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Shanghai");

    private final Map<String, SimulationStationConfig> stations = new ConcurrentHashMap<>();
    private final Map<String, ScheduledFuture<?>> stationTasks = new ConcurrentHashMap<>();
    private final Map<String, MqttClient> mqttClients = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> scenarioStep = new ConcurrentHashMap<>();
    private final Map<String, LocalDateTime> lastTimestampByStation = new ConcurrentHashMap<>();
    private final List<PublishListener> listeners = new CopyOnWriteArrayList<>();
    private final ObjectMapper mapper = new ObjectMapper();

    private final MqttConfig mqttConfig;
    private volatile boolean mqttPublishEnabled;
    private volatile boolean running;
    private ScheduledExecutorService scheduler;

    /** 纯本地回环模拟模式（通过 PublishListener 推送）。 */
    public SensorSimulatorImpl() {
        this(null, false);
    }

    /**
     * @param mqttConfig         EMQX 模拟器连接参数（通常使用 water-sim 账号）；可为空
     * @param mqttPublishEnabled true 时向 EMQX 发布；false 时仅触发 PublishListener 本地回环
     */
    public SensorSimulatorImpl(MqttConfig mqttConfig, boolean mqttPublishEnabled) {
        this.mqttConfig = mqttConfig;
        this.mqttPublishEnabled = mqttPublishEnabled && mqttConfig != null;
    }

    public boolean isMqttPublishEnabled() {
        return mqttPublishEnabled;
    }

    public void setMqttPublishEnabled(boolean enabled) {
        this.mqttPublishEnabled = enabled && this.mqttConfig != null;
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        int threads = Math.max(2, Math.min(8, stations.size() + 1));
        scheduler = Executors.newScheduledThreadPool(threads, r -> {
            Thread t = new Thread(r, "sensor-simulator");
            t.setDaemon(true);
            return t;
        });
        running = true;
        for (SimulationStationConfig config : stations.values()) {
            scheduleStation(config);
        }
    }

    @Override
    public synchronized void stop() {
        running = false;
        stationTasks.values().forEach(future -> future.cancel(false));
        stationTasks.clear();
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
        closeAllMqttClients();
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public synchronized void addStation(SimulationStationConfig config) {
        Objects.requireNonNull(config, "config 不能为空");
        if (config.getStationCode() == null || config.getStationCode().isBlank()) {
            throw new IllegalArgumentException("stationCode 不能为空");
        }
        SimulationStationConfig copy = new SimulationStationConfig(
                config.getStationCode().trim(),
                config.getDeviceCode(),
                Math.max(1, config.getReportIntervalSeconds()),
                config.getScenario());
        stations.put(copy.getStationCode(), copy);
        scenarioStep.putIfAbsent(copy.getStationCode(), new AtomicInteger(0));
        if (running) {
            rescheduleStation(copy);
        }
    }

    @Override
    public synchronized void removeStation(String stationCode) {
        if (stationCode == null) {
            return;
        }
        stations.remove(stationCode);
        scenarioStep.remove(stationCode);
        lastTimestampByStation.remove(stationCode);
        ScheduledFuture<?> task = stationTasks.remove(stationCode);
        if (task != null) {
            task.cancel(false);
        }
        closeMqttClient(stationCode);
    }

    @Override
    public synchronized void setScenario(String stationCode, SimulationScenario scenario) {
        if (stationCode == null || scenario == null) {
            return;
        }
        SimulationStationConfig config = stations.get(stationCode);
        if (config == null) {
            throw new IllegalArgumentException("未找到模拟站点：" + stationCode);
        }
        config.setScenario(scenario);
        scenarioStep.computeIfAbsent(stationCode, k -> new AtomicInteger(0)).set(0);
    }

    @Override
    public synchronized void setGlobalScenario(SimulationScenario scenario) {
        if (scenario == null) {
            return;
        }
        for (SimulationStationConfig config : stations.values()) {
            config.setScenario(scenario);
            scenarioStep.computeIfAbsent(config.getStationCode(), k -> new AtomicInteger(0)).set(0);
        }
    }

    @Override
    public void publishOnce(String stationCode) {
        SimulationStationConfig config = stations.get(stationCode);
        if (config == null) {
            throw new IllegalArgumentException("未找到模拟站点：" + stationCode);
        }
        publishForStation(config, true);
    }

    @Override
    public List<SimulationStationConfig> listStations() {
        List<SimulationStationConfig> result = new ArrayList<>(stations.size());
        for (SimulationStationConfig c : stations.values()) {
            result.add(new SimulationStationConfig(
                    c.getStationCode(), c.getDeviceCode(),
                    c.getReportIntervalSeconds(), c.getScenario()));
        }
        result.sort((a, b) -> String.valueOf(a.getStationCode()).compareTo(String.valueOf(b.getStationCode())));
        return result;
    }

    @Override
    public void addPublishListener(PublishListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    private void rescheduleStation(SimulationStationConfig config) {
        ScheduledFuture<?> old = stationTasks.remove(config.getStationCode());
        if (old != null) {
            old.cancel(false);
        }
        scheduleStation(config);
    }

    private void scheduleStation(SimulationStationConfig config) {
        if (scheduler == null || scheduler.isShutdown()) {
            return;
        }
        long period = Math.max(1L, config.getReportIntervalSeconds());
        ScheduledFuture<?> future = scheduler.scheduleAtFixedRate(
                () -> {
                    try {
                        publishForStation(config, false);
                    } catch (RuntimeException e) {
                        System.err.println("[Simulator] 发布异常 (" + config.getStationCode() + ")：" + e.getMessage());
                    }
                },
                1L, period, TimeUnit.SECONDS);
        stationTasks.put(config.getStationCode(), future);
    }

    private void publishForStation(SimulationStationConfig config, boolean forceManual) {
        SimulationScenario scenario = config.getScenario() == null
                ? SimulationScenario.NORMAL : config.getScenario();
        if (scenario == SimulationScenario.STOP_REPORTING && !forceManual) {
            return;
        }

        String stationCode = config.getStationCode();
        int step = scenarioStep.computeIfAbsent(stationCode, k -> new AtomicInteger(0)).getAndIncrement();
        LocalDateTime collectTime = nextMonotonicTimestamp(stationCode);
        String topic = "water/" + stationCode + "/quality";
        String payload = buildPayloadJson(config, scenario, step, collectTime);

        if (mqttPublishEnabled) {
            publishToMqtt(stationCode, topic, payload);
        }

        for (PublishListener listener : listeners) {
            try {
                listener.onPublished(topic, payload, collectTime);
            } catch (RuntimeException e) {
                System.err.println("PublishListener 异常：" + e.getMessage());
            }
        }
    }

    private LocalDateTime nextMonotonicTimestamp(String stationCode) {
        LocalDateTime now = LocalDateTime.now(DEFAULT_ZONE).withNano(0);
        return lastTimestampByStation.compute(stationCode, (code, prev) -> {
            if (prev == null || now.isAfter(prev)) {
                return now;
            }
            return prev.plusSeconds(1);
        });
    }

    private String buildPayloadJson(SimulationStationConfig config,
                                    SimulationScenario scenario,
                                    int step,
                                    LocalDateTime collectTime) {
        double[] baseline = baselineFor(config.getStationCode());
        double ph = jitter(baseline[0], 0.10, 2);
        double oxygen = jitter(baseline[1], 0.18, 2);
        double turbidity = jitter(baseline[2], 1.50, 1);
        double ammonia = jitter(baseline[3], 0.03, 3);
        double temperature = jitter(baseline[4], 0.15, 1);

        SimulationScenario effective = scenario;
        if (scenario == SimulationScenario.CONTINUOUS_EXCEED) {
            // 连续 3 条超标，第 4 条恢复正常循环
            effective = (step % 4) < 3
                    ? SimulationScenario.SINGLE_FACTOR_EXCEED
                    : SimulationScenario.NORMAL;
        }

        switch (effective) {
            case SINGLE_FACTOR_EXCEED -> ph = round(9.25 + ThreadLocalRandom.current().nextDouble(0.05, 0.35), 2);
            case MULTI_FACTOR_EXCEED -> {
                ph = round(9.35 + ThreadLocalRandom.current().nextDouble(0.0, 0.25), 2);
                oxygen = round(2.80 + ThreadLocalRandom.current().nextDouble(0.0, 0.40), 2);
                turbidity = round(240.0 + ThreadLocalRandom.current().nextDouble(0.0, 45.0), 1);
                ammonia = round(2.55 + ThreadLocalRandom.current().nextDouble(0.0, 0.50), 3);
                temperature = round(25.0 + ThreadLocalRandom.current().nextDouble(0.0, 2.0), 1);
            }
            case OUT_OF_RANGE -> ph = 16.2; // 物理量程 0–14 外，验证 E04
            default -> {
                // NORMAL 或强制触发 STOP_REPORTING
            }
        }

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("msgId", UUID.randomUUID().toString());
        root.put("version", "1.0");
        root.put("stationCode", config.getStationCode());
        if (config.getDeviceCode() != null && !config.getDeviceCode().isBlank()) {
            root.put("deviceCode", config.getDeviceCode());
        }
        root.put("collectTime", StorageLayout.DATE_TIME_FORMATTER.format(collectTime));
        root.put("source", DataSource.SIM.getCode());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put(Indicator.PH.getJsonField(), ph);
        data.put(Indicator.DISSOLVED_OXYGEN.getJsonField(), oxygen);
        data.put(Indicator.TURBIDITY.getJsonField(), turbidity);
        data.put(Indicator.AMMONIA_NITROGEN.getJsonField(), ammonia);
        data.put(Indicator.WATER_TEMPERATURE.getJsonField(), temperature);
        root.put("data", data);

        try {
            return mapper.writeValueAsString(root);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("生成模拟报文 JSON 失败", e);
        }
    }

    private void publishToMqtt(String stationCode, String topic, String payload) {
        if (mqttConfig == null) {
            return;
        }
        try {
            MqttClient client = mqttClients.computeIfAbsent(stationCode, this::createStationClient);
            if (!client.isConnected()) {
                client.connect(buildMqttOptions());
            }
            MqttMessage msg = new MqttMessage(payload.getBytes(StandardCharsets.UTF_8));
            msg.setQos(mqttConfig.getQos());
            msg.setRetained(false);
            client.publish(topic, msg);
        } catch (MqttException e) {
            System.err.println("[Simulator] MQTT 发布失败 (" + stationCode + ")：" + e.getMessage());
        }
    }

    private MqttClient createStationClient(String stationCode) {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 4);
        String clientId = "sim-" + stationCode + "-" + suffix;
        try {
            return new MqttClient(mqttConfig.getBrokerUrl(), clientId, new MemoryPersistence());
        } catch (MqttException e) {
            throw new IllegalStateException("创建模拟器 MQTT 客户端失败：" + e.getMessage(), e);
        }
    }

    private MqttConnectOptions buildMqttOptions() {
        MqttConnectOptions opt = new MqttConnectOptions();
        opt.setCleanSession(true);
        opt.setKeepAliveInterval(mqttConfig.getKeepAliveSeconds());
        opt.setConnectionTimeout(mqttConfig.getConnectionTimeoutSeconds());
        opt.setAutomaticReconnect(true);
        if (mqttConfig.getUsername() != null && !mqttConfig.getUsername().isBlank()) {
            opt.setUserName(mqttConfig.getUsername());
        }
        if (mqttConfig.getPassword() != null && !mqttConfig.getPassword().isEmpty()) {
            opt.setPassword(mqttConfig.getPassword().toCharArray());
        }
        return opt;
    }

    private void closeAllMqttClients() {
        for (String code : new ArrayList<>(mqttClients.keySet())) {
            closeMqttClient(code);
        }
    }

    private void closeMqttClient(String stationCode) {
        MqttClient client = mqttClients.remove(stationCode);
        if (client != null) {
            try {
                if (client.isConnected()) {
                    client.disconnectForcibly(500, 500);
                }
            } catch (MqttException ignored) {
                // 清理阶段忽略
            }
            try {
                client.close();
            } catch (MqttException ignored) {
                // 清理阶段忽略
            }
        }
    }

    private static double[] baselineFor(String stationCode) {
        if (stationCode == null) {
            return new double[]{7.2, 6.8, 12.0, 0.42, 18.3};
        }
        if (stationCode.contains("-DW-")) {
            return new double[]{7.1, 8.2, 2.5, 0.14, 16.2};
        }
        if (stationCode.contains("-LK-")) {
            return new double[]{7.6, 6.4, 18.0, 0.58, 20.5};
        }
        if (stationCode.contains("-RS-")) {
            return new double[]{7.4, 7.5, 8.0, 0.28, 17.6};
        }
        return new double[]{7.2, 6.8, 12.0, 0.42, 18.3};
    }

    private static double jitter(double base, double amplitude, int scale) {
        double raw = base + (ThreadLocalRandom.current().nextDouble() - 0.5) * 2.0 * amplitude;
        return round(Math.max(0.0, raw), scale);
    }

    private static double round(double value, int scale) {
        double factor = Math.pow(10, scale);
        return Math.round(value * factor) / factor;
    }
}
