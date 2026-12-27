package com.watermonitor.sim;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * 水质模拟发数调度引擎（支持多站独立线程、6 种场景切换、自定义/异常报文注入、发包审计）。
 */
public final class SimEngine {

    private static final int MAX_LOG_SIZE = 200;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final SimConfig config;
    private final PacketGenerator generator = new PacketGenerator();
    private final PacketPublisher publisher;

    private final Map<String, SimStation> stations = new ConcurrentHashMap<>();
    private final Map<String, ScheduledFuture<?>> futures = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> stepByDevice = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> sentByStation = new ConcurrentHashMap<>();
    private final Deque<PacketLogEntry> logs = new ArrayDeque<>();
    private final List<Consumer<PacketLogEntry>> logListeners = new CopyOnWriteArrayList<>();

    private final AtomicLong totalSent = new AtomicLong();
    private final AtomicLong totalFailed = new AtomicLong();
    private final AtomicLong seqGen = new AtomicLong();

    private ScheduledExecutorService scheduler;
    private volatile boolean running;

    public SimEngine(SimConfig config) {
        this.config = Objects.requireNonNull(config, "config 不能为空");
        this.publisher = new PacketPublisher(config);
    }

    public SimConfig getConfig() {
        return config;
    }

    public void loadDefaultStations() {
        int interval = config.getDefaultIntervalSeconds();
        // 示例：清河河道1号站配置两台采样设备，演示一个站点多台设备
        upsertStation(new SimStation("ST-RV-001", "清河河道1号站",
                List.of("DEV-RV-001-01", "DEV-RV-001-02"), "河道", interval, SimScenario.NORMAL));
        upsertStation(new SimStation("ST-LK-002", "太湖生态2号站", "DEV-LK-002-01", "湖泊", interval, SimScenario.NORMAL));
        upsertStation(new SimStation("ST-RS-003", "云山水库3号站", "DEV-RS-003-01", "水库", interval, SimScenario.NORMAL));
        upsertStation(new SimStation("ST-DW-001", "锡南水源地1号站", "DEV-DW-001-01", "饮用水源地", interval, SimScenario.NORMAL));
    }

    public synchronized void start() {
        if (running) {
            return;
        }
        int poolSize = Math.max(2, Math.min(8, stations.size() + 1));
        scheduler = Executors.newScheduledThreadPool(poolSize, r -> {
            Thread t = new Thread(r, "water-sim-worker");
            t.setDaemon(true);
            return t;
        });
        running = true;
        for (SimStation s : stations.values()) {
            scheduleStation(s);
        }
    }

    public synchronized void stop() {
        running = false;
        futures.values().forEach(f -> f.cancel(false));
        futures.clear();
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
        publisher.closeAll();
    }

    public boolean isRunning() {
        return running;
    }

    public synchronized void upsertStation(SimStation station) {
        Objects.requireNonNull(station, "station 不能为空");
        if (station.getStationCode() == null || station.getStationCode().isBlank()) {
            throw new IllegalArgumentException("stationCode 不能为空");
        }
        SimStation copy = station.copy();
        stations.put(copy.getStationCode(), copy);
        sentByStation.putIfAbsent(copy.getStationCode(), new AtomicLong(0));
        if (running) {
            rescheduleStation(copy);
        }
    }

    public synchronized void removeStation(String stationCode) {
        if (stationCode == null) {
            return;
        }
        stations.remove(stationCode);
        resetSteps(stationCode);
        sentByStation.remove(stationCode);
        ScheduledFuture<?> old = futures.remove(stationCode);
        if (old != null) {
            old.cancel(false);
        }
    }

    /**
     * 统一设置所有模拟站点的上报间隔（秒，1–3600），同时更新新建站点的默认周期；
     * 定时发数运行中会立即按新周期重新调度各站点。
     *
     * @return 生效后的间隔秒数
     */
    public synchronized int setReportIntervalSeconds(int intervalSeconds) {
        if (intervalSeconds < 1 || intervalSeconds > 3600) {
            throw new IllegalArgumentException("上报间隔需在 1–3600 秒之间");
        }
        config.setDefaultIntervalSeconds(intervalSeconds);
        for (SimStation s : stations.values()) {
            s.setReportIntervalSeconds(intervalSeconds);
            if (running) {
                rescheduleStation(s);
            }
        }
        return intervalSeconds;
    }

    public synchronized void setScenario(String stationCode, SimScenario scenario) {
        Objects.requireNonNull(scenario, "scenario 不能为空");
        if ("ALL".equalsIgnoreCase(stationCode)) {
            for (SimStation s : stations.values()) {
                s.setScenario(scenario);
            }
            stepByDevice.clear();
            return;
        }
        SimStation s = stations.get(stationCode);
        if (s == null) {
            throw new IllegalArgumentException("未找到模拟站点：" + stationCode);
        }
        s.setScenario(scenario);
        resetSteps(stationCode);
    }

    /**
     * 向站点的首台设备发送一条报文（兼容单条触发/测试）。
     */
    public PacketLogEntry publishOnce(String stationCode) {
        SimStation s = stations.get(stationCode);
        if (s == null) {
            throw new IllegalArgumentException("未找到模拟站点：" + stationCode);
        }
        return emitForDevice(s, s.getDeviceCode(), true);
    }

    /**
     * 向站点的全部设备各发送一条报文（“发 1 轮”按钮/接口使用）。
     */
    public List<PacketLogEntry> publishStationRound(String stationCode) {
        SimStation s = stations.get(stationCode);
        if (s == null) {
            throw new IllegalArgumentException("未找到模拟站点：" + stationCode);
        }
        return emitForStation(s, true);
    }

    public List<PacketLogEntry> publishAllOnce() {
        List<PacketLogEntry> out = new ArrayList<>();
        for (SimStation s : listStations()) {
            if (s.isEnabled() && s.getScenario() != SimScenario.STOP_REPORTING) {
                out.addAll(emitForStation(s, true));
            }
        }
        return out;
    }

    public PacketLogEntry publishCustom(String stationCode,
                                        String deviceCode,
                                        String source,
                                        double ph,
                                        double dissolvedOxygen,
                                        double turbidity,
                                        double ammoniaNitrogen,
                                        double waterTemperature) {
        SimStation existing = stations.get(stationCode);
        String resolvedDev = (deviceCode == null || deviceCode.isBlank())
                ? (existing != null ? existing.getDeviceCode() : "DEV-" + stationCode)
                : deviceCode.trim();
        PacketGenerator.GeneratedPacket packet = generator.generateCustom(
                stationCode, resolvedDev, source, ph, dissolvedOxygen, turbidity, ammoniaNitrogen, waterTemperature);
        return deliverAndLog(stationCode, resolvedDev, packet);
    }

    public PacketLogEntry publishPreset(String presetCode, String stationCode) {
        return publishPreset(presetCode, stationCode, null);
    }

    public PacketLogEntry publishPreset(String presetCode, String stationCode, String deviceCode) {
        SimStation target = stations.get(stationCode);
        if (target == null) {
            target = listStations().stream().findFirst()
                    .orElse(new SimStation("ST-RV-001", "默认站", "DEV-RV-001-01", "河道", 10, SimScenario.NORMAL));
        }
        String resolvedDev = (deviceCode == null || deviceCode.isBlank())
                ? target.getDeviceCode()
                : deviceCode.trim();
        PacketGenerator.GeneratedPacket packet = generator.generatePreset(presetCode, target, resolvedDev);
        return deliverAndLog(target.getStationCode(), resolvedDev, packet);
    }

    public List<SimStation> listStations() {
        return stations.values().stream()
                .map(SimStation::copy)
                .sorted(Comparator.comparing(SimStation::getStationCode))
                .toList();
    }

    public Map<String, Long> stationSentCounts() {
        Map<String, Long> out = new LinkedHashMap<>();
        for (SimStation s : listStations()) {
            AtomicLong cnt = sentByStation.get(s.getStationCode());
            out.put(s.getStationCode(), cnt == null ? 0L : cnt.get());
        }
        return out;
    }

    public List<PacketLogEntry> listRecentLogs() {
        synchronized (logs) {
            return new ArrayList<>(logs);
        }
    }

    public void clearLogs() {
        synchronized (logs) {
            logs.clear();
        }
    }

    public long getTotalSent() {
        return totalSent.get();
    }

    public long getTotalFailed() {
        return totalFailed.get();
    }

    public void addLogListener(Consumer<PacketLogEntry> listener) {
        if (listener != null) {
            logListeners.add(listener);
        }
    }

    private void rescheduleStation(SimStation station) {
        ScheduledFuture<?> old = futures.remove(station.getStationCode());
        if (old != null) {
            old.cancel(false);
        }
        scheduleStation(station);
    }

    private void scheduleStation(SimStation station) {
        if (scheduler == null || scheduler.isShutdown()) {
            return;
        }
        long period = Math.max(1L, station.getReportIntervalSeconds());
        ScheduledFuture<?> f = scheduler.scheduleAtFixedRate(
                () -> {
                    try {
                        emitForStation(station, false);
                    } catch (RuntimeException e) {
                        System.err.println("[SimEngine] 定时发数异常 (" + station.getStationCode() + ")：" + e.getMessage());
                    }
                },
                1L, period, TimeUnit.SECONDS);
        futures.put(station.getStationCode(), f);
    }

    /**
     * 向站点下每台设备各发一条当前场景报文。
     */
    private List<PacketLogEntry> emitForStation(SimStation station, boolean force) {
        List<PacketLogEntry> out = new ArrayList<>();
        if (!station.isEnabled() && !force) {
            return out;
        }
        if (station.getScenario() == SimScenario.STOP_REPORTING && !force) {
            return out;
        }
        for (String deviceCode : station.getDeviceCodes()) {
            PacketLogEntry entry = emitForDevice(station, deviceCode, force);
            if (entry != null) {
                out.add(entry);
            }
        }
        return out;
    }

    private PacketLogEntry emitForDevice(SimStation station, String deviceCode, boolean force) {
        if (!station.isEnabled() && !force) {
            return null;
        }
        if (station.getScenario() == SimScenario.STOP_REPORTING && !force) {
            return null;
        }
        int step = nextStep(station.getStationCode(), deviceCode);
        PacketGenerator.GeneratedPacket packet =
                generator.generateForScenario(station, deviceCode, station.getScenario(), step);
        return deliverAndLog(station.getStationCode(), deviceCode, packet);
    }

    private int nextStep(String stationCode, String deviceCode) {
        String key = stationCode + "|" + deviceCode;
        return stepByDevice.computeIfAbsent(key, k -> new AtomicInteger(0)).getAndIncrement();
    }

    private void resetSteps(String stationCode) {
        String prefix = stationCode + "|";
        stepByDevice.keySet().removeIf(key -> key.startsWith(prefix));
    }

    private PacketLogEntry deliverAndLog(String stationCode,
                                         String deviceCode,
                                         PacketGenerator.GeneratedPacket packet) {
        PacketPublisher.DeliveryResult result = publisher.publish(stationCode, packet.topic(), packet.payload());
        totalSent.incrementAndGet();
        if (!result.delivered()) {
            totalFailed.incrementAndGet();
        }
        sentByStation.computeIfAbsent(stationCode, k -> new AtomicLong()).incrementAndGet();

        PacketLogEntry entry = new PacketLogEntry(
                seqGen.incrementAndGet(),
                TIME_FMT.format(LocalDateTime.now()),
                stationCode,
                deviceCode,
                packet.topic(),
                packet.tag(),
                result.transportLabel(),
                result.delivered(),
                result.statusMessage(),
                packet.payload());

        synchronized (logs) {
            logs.addFirst(entry);
            while (logs.size() > MAX_LOG_SIZE) {
                logs.removeLast();
            }
        }
        for (Consumer<PacketLogEntry> listener : logListeners) {
            try {
                listener.accept(entry);
            } catch (RuntimeException ignored) {
                // ignore
            }
        }
        return entry;
    }
}
