package com.watermonitor.ingest.monitor;

import com.watermonitor.common.event.OnlineStatusListener;
import com.watermonitor.common.model.StationOnlineStatus;
import com.watermonitor.common.model.WaterQualityRecord;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 站点在线状态管理实现（成员 A）。
 *
 * <p>记录每个站点最后一次收到数据的时间；超过 2 个上报周期未收到数据判离线。
 * 离线站点在 {@link #listStatuses()} 中置顶，收到新数据后自动回正（任务书功能 4）。</p>
 *
 * <p>“最后上报时间”取<b>收到数据的时刻</b>而非报文体中的采集时间，避免补传/时钟偏移
 * 干扰在线判定。</p>
 *
 * @since 1.0
 */
public class OnlineMonitorImpl implements OnlineMonitor {

    /** 在线扫描间隔（秒），对应《报文格式规范》§6。 */
    private static final long SCAN_INTERVAL_SECONDS = 5;

    private final Map<String, StationOnlineStatus> statuses = new ConcurrentHashMap<>();
    private final List<OnlineStatusListener> listeners = new CopyOnWriteArrayList<>();
    private volatile Clock clock = Clock.systemDefaultZone();
    private volatile ScheduledExecutorService scheduler;
    private volatile boolean running;

    public OnlineMonitorImpl() {
    }

    /** 注入时钟，便于单测离线阈值。 */
    public void setClock(Clock clock) {
        this.clock = clock == null ? Clock.systemDefaultZone() : clock;
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "online-monitor");
            thread.setDaemon(true);
            return thread;
        });
        scheduler.scheduleAtFixedRate(this::refresh, SCAN_INTERVAL_SECONDS,
                SCAN_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    @Override
    public synchronized void stop() {
        running = false;
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
    }

    @Override
    public void registerStation(String stationCode, String stationName, int reportIntervalSeconds) {
        statuses.compute(stationCode, (code, existing) -> {
            StationOnlineStatus status = existing == null ? new StationOnlineStatus() : existing;
            status.setStationCode(code);
            status.setStationName(stationName);
            status.setReportIntervalSeconds(reportIntervalSeconds);
            return status;
        });
    }

    @Override
    public void unregisterStation(String stationCode) {
        statuses.remove(stationCode);
    }

    @Override
    public void onRecord(WaterQualityRecord record) {
        if (record == null || record.getStationCode() == null) {
            return;
        }
        StationOnlineStatus status = statuses.computeIfAbsent(record.getStationCode(),
                code -> new StationOnlineStatus(code, null, null, 60, false));
        boolean wasOnline;
        synchronized (status) {
            wasOnline = status.isOnline();
            status.setLastReportTime(LocalDateTime.now(clock));
            status.setOnline(true);
            if (!wasOnline) {
                status.setStatusChangedAt(LocalDateTime.now(clock));
            }
        }
        if (!wasOnline) {
            notifyListeners(status);
        }
    }

    @Override
    public void refresh() {
        LocalDateTime now = LocalDateTime.now(clock);
        for (StationOnlineStatus status : statuses.values()) {
            boolean transitioned;
            synchronized (status) {
                boolean shouldBeOnline = !status.shouldBeOffline(now);
                transitioned = status.isOnline() != shouldBeOnline;
                if (transitioned) {
                    status.setOnline(shouldBeOnline);
                    status.setStatusChangedAt(now);
                }
            }
            if (transitioned) {
                notifyListeners(status);
            }
        }
    }

    @Override
    public Optional<StationOnlineStatus> getStatus(String stationCode) {
        return Optional.ofNullable(statuses.get(stationCode));
    }

    @Override
    public List<StationOnlineStatus> listStatuses() {
        List<StationOnlineStatus> result = new ArrayList<>(statuses.values());
        result.sort(Comparator
                .comparing(StationOnlineStatus::isOnline)
                .thenComparing(status -> status.getLastReportTime() == null
                        ? LocalDateTime.MIN : status.getLastReportTime()));
        return result;
    }

    @Override
    public void addListener(OnlineStatusListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    private void notifyListeners(StationOnlineStatus status) {
        for (OnlineStatusListener listener : listeners) {
            listener.onStatusChanged(status);
        }
    }
}
