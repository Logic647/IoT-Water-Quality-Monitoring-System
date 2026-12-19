package com.watermonitor.ingest.simulate;

import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 感知层仿真模拟器实现（成员 A），代替真实硬件。
 *
 * <p>每个站点一个独立调度任务，按各自上报周期向 {@code water/{stationCode}/quality}
 * 发布 JSON。场景可单独设置，覆盖“连续超标 / 离线 / 非法报文”等公共联调入口。</p>
 *
 * <p>输出两条通道：</p>
 * <ol>
 *     <li>{@link PublishListener}：供界面展示“最近发送报文”与联调排查；</li>
 *     <li>可选 MQTT 发布：调用 {@link #setBroker} 后把报文发布到 EMQX。</li>
 * </ol>
 *
 * <p>{@code STOP_REPORTING} 场景下调度任务继续运行但不发任何数据，用于验证在线状态的
 * 离线判定（超过 2 个上报周期未收到数据）。</p>
 *
 * @since 1.0
 */
public class SensorSimulatorImpl implements SensorSimulator {

    private static final Logger LOGGER = Logger.getLogger(SensorSimulatorImpl.class.getName());

    private final Map<String, SimulationStationConfig> stations = new ConcurrentHashMap<>();
    private final Map<String, ScheduledFuture<?>> tasks = new ConcurrentHashMap<>();
    private final List<PublishListener> listeners = new CopyOnWriteArrayList<>();
    private final MessageGenerator generator;

    private volatile ScheduledExecutorService scheduler;
    private volatile MqttClient publisher;
    private volatile boolean running;

    public SensorSimulatorImpl() {
        this(new MessageGenerator());
    }

    public SensorSimulatorImpl(MessageGenerator generator) {
        this.generator = generator == null ? new MessageGenerator() : generator;
    }

    /**
     * 配置 EMQX 发布通道（可选）。未配置时模拟器仅通过 {@link PublishListener} 输出，
     * 便于离线开发与单测；配置后把每条报文发布到 broker 的对应主题。
     *
     * @throws MqttException 连接 broker 失败
     */
    public synchronized void setBroker(String brokerUrl, String username, String password)
            throws MqttException {
        MqttClient client = new MqttClient(brokerUrl,
                "sim-pub-" + UUID.randomUUID().toString().substring(0, 8));
        MqttConnectOptions options = new MqttConnectOptions();
        options.setCleanSession(true);
        options.setAutomaticReconnect(true);
        options.setConnectionTimeout(10);
        options.setKeepAliveInterval(60);
        if (username != null && !username.isBlank()) {
            options.setUserName(username);
            options.setPassword(password == null ? new char[0] : password.toCharArray());
        }
        client.connect(options);
        this.publisher = client;
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        scheduler = Executors.newScheduledThreadPool(
                Math.max(1, stations.size()), runnable -> {
                    Thread thread = new Thread(runnable, "simulator-worker");
                    thread.setDaemon(true);
                    return thread;
                });
        for (SimulationStationConfig config : stations.values()) {
            schedule(config);
        }
    }

    @Override
    public synchronized void stop() {
        running = false;
        for (ScheduledFuture<?> task : tasks.values()) {
            task.cancel(false);
        }
        tasks.clear();
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public void addStation(SimulationStationConfig config) {
        if (config == null || config.getStationCode() == null) {
            throw new IllegalArgumentException("站点配置不能为空且必须包含站点编号");
        }
        stations.put(config.getStationCode(), config);
        if (running) {
            cancelTask(config.getStationCode());
            schedule(config);
        }
    }

    @Override
    public void removeStation(String stationCode) {
        stations.remove(stationCode);
        cancelTask(stationCode);
    }

    @Override
    public void setScenario(String stationCode, SimulationScenario scenario) {
        SimulationStationConfig config = stations.get(stationCode);
        if (config == null) {
            throw new IllegalArgumentException("站点不存在：" + stationCode);
        }
        config.setScenario(scenario);
    }

    @Override
    public void setGlobalScenario(SimulationScenario scenario) {
        for (SimulationStationConfig config : stations.values()) {
            config.setScenario(scenario);
        }
    }

    @Override
    public void publishOnce(String stationCode) {
        SimulationStationConfig config = stations.get(stationCode);
        if (config == null) {
            throw new IllegalArgumentException("站点不存在：" + stationCode);
        }
        publish(config);
    }

    @Override
    public List<SimulationStationConfig> listStations() {
        List<SimulationStationConfig> result = new ArrayList<>(stations.values());
        result.sort((left, right) -> String.CASE_INSENSITIVE_ORDER
                .compare(left.getStationCode(), right.getStationCode()));
        return result;
    }

    @Override
    public void addPublishListener(PublishListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    private void schedule(SimulationStationConfig config) {
        if (scheduler == null) {
            return;
        }
        long interval = Math.max(1, config.getReportIntervalSeconds());
        ScheduledFuture<?> task = scheduler.scheduleAtFixedRate(
                () -> publish(config), 0, interval, TimeUnit.SECONDS);
        tasks.put(config.getStationCode(), task);
    }

    private void cancelTask(String stationCode) {
        ScheduledFuture<?> task = tasks.remove(stationCode);
        if (task != null) {
            task.cancel(false);
        }
    }

    private void publish(SimulationStationConfig config) {
        if (!running) {
            return;
        }
        if (config.getScenario() == SimulationScenario.STOP_REPORTING) {
            return;
        }
        String topic = "water/" + config.getStationCode() + "/quality";
        String payload = generator.generate(config);
        LocalDateTime now = LocalDateTime.now();

        for (PublishListener listener : listeners) {
            try {
                listener.onPublished(topic, payload, now);
            } catch (RuntimeException ex) {
                LOGGER.log(Level.WARNING, "PublishListener 回调异常", ex);
            }
        }

        MqttClient client = publisher;
        if (client != null && client.isConnected()) {
            try {
                client.publish(topic, payload.getBytes(StandardCharsets.UTF_8), 1, false);
            } catch (MqttException ex) {
                LOGGER.log(Level.WARNING, "模拟器发布 MQTT 报文失败 topic=" + topic, ex);
            }
        }
    }
}
