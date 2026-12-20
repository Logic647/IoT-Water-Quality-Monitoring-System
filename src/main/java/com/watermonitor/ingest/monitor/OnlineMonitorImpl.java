package com.watermonitor.ingest.monitor;

import com.watermonitor.common.event.OnlineStatusListener;
import com.watermonitor.common.model.StationOnlineStatus;
import com.watermonitor.common.model.WaterQualityRecord;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * {@link OnlineMonitor} 默认实现（任务书功能 4）。
 *
 * <p>记录各站点最后上报时间，默认每 5 秒扫描一次：超过 {@code 2 × reportIntervalSeconds}
 * 未收到新数据标记离线并在 {@link #listStatuses()} 中置顶；恢复上报后自动回正并广播事件。</p>
 */
public final class OnlineMonitorImpl implements OnlineMonitor {

    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Shanghai");

    private final Map<String, StationOnlineStatus> statuses = new ConcurrentHashMap<>();
    private final List<OnlineStatusListener> listeners = new CopyOnWriteArrayList<>();
    private final long scanIntervalSeconds;

    private volatile Clock clock = Clock.system(DEFAULT_ZONE);
    private ScheduledExecutorService scheduler;
    private ScheduledFuture<?> scanTask;

    public OnlineMonitorImpl() {
        this(5L);
    }

    public OnlineMonitorImpl(long scanIntervalSeconds) {
        this.scanIntervalSeconds = Math.max(1L, scanIntervalSeconds);
    }

    /** 注入时钟，便于离线超时与恢复的确定性单元测试。 */
    public void setClock(Clock clock) {
        this.clock = clock == null ? Clock.system(DEFAULT_ZONE) : clock;
    }

    @Override
    public synchronized void start() {
        if (scheduler != null && !scheduler.isShutdown()) {
            return;
        }
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "station-online-monitor");
            t.setDaemon(true);
            return t;
        });
        scanTask = scheduler.scheduleAtFixedRate(
                this::safeRefresh, scanIntervalSeconds, scanIntervalSeconds, TimeUnit.SECONDS);
    }

    @Override
    public synchronized void stop() {
        if (scanTask != null) {
            scanTask.cancel(false);
            scanTask = null;
        }
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
    }

    @Override
    public void registerStation(String stationCode, String stationName, int reportIntervalSeconds) {
        if (stationCode == null || stationCode.isBlank()) {
            return;
        }
        int interval = Math.max(1, reportIntervalSeconds);
        String displayName = (stationName == null || stationName.isBlank()) ? stationCode : stationName;

        statuses.compute(stationCode, (code, existing) -> {
            if (existing == null) {
                StationOnlineStatus created = new StationOnlineStatus(code, displayName, null, interval, false);
                created.setStatusChangedAt(LocalDateTime.now(clock));
                return created;
            }
            existing.setStationName(displayName);
            existing.setReportIntervalSeconds(interval);
            return existing;
        });
    }

    @Override
    public void unregisterStation(String stationCode) {
        if (stationCode != null) {
            statuses.remove(stationCode);
        }
    }

    @Override
    public void onRecord(WaterQualityRecord record) {
        if (record == null || record.getStationCode() == null || record.getStationCode().isBlank()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime reportTime = record.getCollectTime() == null ? now : record.getCollectTime();
        String code = record.getStationCode();

        StationOnlineStatus changedSnapshot = null;
        synchronized (this) {
            StationOnlineStatus status = statuses.computeIfAbsent(code,
                    key -> new StationOnlineStatus(key, key, null, 60, false));
            if (status.getLastReportTime() == null || !reportTime.isBefore(status.getLastReportTime())) {
                status.setLastReportTime(reportTime);
            }
            boolean shouldBeOnline = !status.shouldBeOffline(now);
            if (status.isOnline() != shouldBeOnline) {
                status.setOnline(shouldBeOnline);
                status.setStatusChangedAt(now);
                changedSnapshot = copy(status);
            }
        }
        if (changedSnapshot != null) {
            notifyListeners(changedSnapshot);
        }
    }

    @Override
    public void refresh() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<StationOnlineStatus> changed = new ArrayList<>();
        synchronized (this) {
            for (StationOnlineStatus status : statuses.values()) {
                boolean shouldBeOnline = !status.shouldBeOffline(now);
                if (status.isOnline() != shouldBeOnline) {
                    status.setOnline(shouldBeOnline);
                    status.setStatusChangedAt(now);
                    changed.add(copy(status));
                }
            }
        }
        for (StationOnlineStatus snapshot : changed) {
            notifyListeners(snapshot);
        }
    }

    @Override
    public Optional<StationOnlineStatus> getStatus(String stationCode) {
        if (stationCode == null) {
            return Optional.empty();
        }
        synchronized (this) {
            StationOnlineStatus status = statuses.get(stationCode);
            return status == null ? Optional.empty() : Optional.of(copy(status));
        }
    }

    @Override
    public List<StationOnlineStatus> listStatuses() {
        List<StationOnlineStatus> result;
        synchronized (this) {
            result = new ArrayList<>(statuses.size());
            for (StationOnlineStatus status : statuses.values()) {
                result.add(copy(status));
            }
        }
        // 离线站点在前，同状态按最后上报时间升序，再按站点编号升序（契约 §5.5）
        result.sort(Comparator.comparing(StationOnlineStatus::isOnline)
                .thenComparing(StationOnlineStatus::getLastReportTime,
                        Comparator.nullsFirst(LocalDateTime::compareTo))
                .thenComparing(StationOnlineStatus::getStationCode,
                        Comparator.nullsLast(String::compareTo)));
        return result;
    }

    @Override
    public void addListener(OnlineStatusListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    private void safeRefresh() {
        try {
            refresh();
        } catch (RuntimeException e) {
            System.err.println("OnlineMonitor 定时扫描异常：" + e.getMessage());
        }
    }

    private void notifyListeners(StationOnlineStatus status) {
        for (OnlineStatusListener listener : listeners) {
            try {
                listener.onStatusChanged(status);
            } catch (RuntimeException e) {
                System.err.println("OnlineStatusListener 异常：" + e.getMessage());
            }
        }
    }

    private static StationOnlineStatus copy(StationOnlineStatus src) {
        StationOnlineStatus c = new StationOnlineStatus(
                src.getStationCode(),
                src.getStationName(),
                src.getLastReportTime(),
                src.getReportIntervalSeconds(),
                src.isOnline());
        c.setStatusChangedAt(src.getStatusChangedAt());
        return c;
    }
}
