package com.watermonitor.alert;

import com.watermonitor.common.event.AlertListener;
import com.watermonitor.common.exception.AlertNotFoundException;
import com.watermonitor.common.exception.AlertStateException;
import com.watermonitor.common.model.AlertLevel;
import com.watermonitor.common.model.AlertRecord;
import com.watermonitor.common.model.AlertStatus;
import com.watermonitor.common.model.DisposalRecord;
import com.watermonitor.common.model.JudgeResult;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.query.AlertQuery;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * {@link AlarmEngine} 的默认实现。
 *
 * <h2>处理流程</h2>
 * <pre>
 * handle(record, result)
 *   │
 *   ├─ 未超标 → 计数清零 → 返回空
 *   └─ 超标   → 计数 +1
 *                ├─ 1、2 条 → 一般告警
 *                └─ ≥3 条  → 严重告警 + 挂原告警
 *                │
 *                ├─ 入 alerts Map
 *                └─ 通知 AlertListener（C 持久化/刷新）
 * </pre>
 *
 * <h2>线程安全</h2>
 * <p>{@link #handle}、确认、处置、restore 都使用 {@code synchronized (this)}，
 * 保证“读计数 → 建告警 → 入集合”原子完成，避免连续第 3 条被并发拆成两条一般告警。
 * 课程项目并发量很小，这个粒度足够；如果以后要细化，可以按站点加锁。</p>
 *
 * <h2>快照</h2>
 * <p>告警里的 triggerRecord/judgeSnapshot 都是复制出来的，后续集成层回填
 * category/exceeded 不会改到历史告警。</p>
 *
 * <h2>持久化</h2>
 * <p>本类只操作内存。C 监听 {@link AlertListener}，在 onAlertCreated/onAlertUpdated
 * 里调用 PersistenceService；本类不 import C。</p>
 */
public final class AlarmEngineImpl implements AlarmEngine {

    private static final DateTimeFormatter ID_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final ConsecutiveExceedCounter counter;
    private final Function<String, String> stationNameResolver;

    /** alertId -> 告警；ConcurrentHashMap 支持查询时不加锁。 */
    private final Map<String, AlertRecord> alerts = new ConcurrentHashMap<>();

    /** 每站最新处理过的采集时间，避免乱序历史补传打乱实时连续超标计数。 */
    private final Map<String, LocalDateTime> lastProcessedTimeByStation = new HashMap<>();

    /** 每站当前连续超标链的最后一条告警 ID（正常数据到达时清除），保障第 2/3/4… 条不断链。 */
    private final Map<String, String> activeChainTailByStation = new HashMap<>();

    /** 监听器列表用 CopyOnWriteArrayList，遍历时增删安全。 */
    private final List<AlertListener> listeners = new CopyOnWriteArrayList<>();

    public AlarmEngineImpl(ConsecutiveExceedCounter counter) {
        this(counter, code -> code);
    }

    /**
     * @param counter             连续超标计数器
     * @param stationNameResolver 站点编号 → 名称；取不到返回编号即可
     */
    public AlarmEngineImpl(ConsecutiveExceedCounter counter,
                           Function<String, String> stationNameResolver) {
        this.counter = Objects.requireNonNull(counter, "counter 不能为空");
        this.stationNameResolver = stationNameResolver == null ? code -> code : stationNameResolver;
    }

    @Override
    public List<AlertRecord> handle(WaterQualityRecord record, JudgeResult result) {
        if (record == null || result == null) {
            throw new IllegalArgumentException("record/result 不能为空");
        }

        String stationCode = record.getStationCode();
        LocalDateTime collectTime = record.getCollectTime();
        synchronized (this) {
            LocalDateTime lastTime = lastProcessedTimeByStation.get(stationCode);
            boolean outOfOrderHistory = collectTime != null
                    && lastTime != null
                    && collectTime.isBefore(lastTime);

            // 历史补传乱序数据：不破坏当前实时连续计数；若其本身超标，仅生成单条独立一般告警
            if (outOfOrderHistory) {
                if (!result.isExceeded()) {
                    return List.of();
                }
                AlertRecord alert = createAlert(record, result, 1);
                alert.setLevel(AlertLevel.GENERAL);
                alert.setRootAlertId(alert.getAlertId());
                alerts.put(alert.getAlertId(), alert);
                notifyCreated(alert);
                return List.of(alert);
            }

            if (collectTime != null) {
                lastProcessedTimeByStation.put(stationCode, collectTime);
            }

            // 1. 未超标：计数清零，断开当前升级链，不生成告警
            if (!result.isExceeded()) {
                counter.onResult(stationCode, false);
                activeChainTailByStation.remove(stationCode);
                return List.of();
            }

            // 2. 超标：计数 +1
            int count = counter.onResult(stationCode, true);

            // 3. 建告警（快照已复制）
            AlertRecord alert = createAlert(record, result, count);

            // 4. 连续 3 条及以上升级为严重；从第 2 条起沿当前连续链挂接，形成完整升级链
            alert.setLevel(count >= 3 ? AlertLevel.SEVERE : AlertLevel.GENERAL);
            alert.setRootAlertId(alert.getAlertId());
            if (count >= 2) {
                AlertRecord parent = findChainParent(stationCode);
                if (parent != null) {
                    alert.setParentAlertId(parent.getAlertId());
                    alert.setRootAlertId(parent.getRootAlertId() == null
                            ? parent.getAlertId() : parent.getRootAlertId());
                }
            }

            // 5. 入集合 + 更新链尾 + 通知 C
            alerts.put(alert.getAlertId(), alert);
            activeChainTailByStation.put(stationCode, alert.getAlertId());
            notifyCreated(alert);
            return List.of(alert);
        }
    }

    @Override
    public void confirm(String alertId, String operator) {
        synchronized (this) {
            AlertRecord alert = requireAlert(alertId);
            AlertStatus current = normalizeStatus(alert.getStatus());
            if (!current.canTransitTo(AlertStatus.CONFIRMED)) {
                throw new AlertStateException(alertId, current, AlertStatus.CONFIRMED);
            }

            alert.setStatus(AlertStatus.CONFIRMED);
            alert.setConfirmedBy(operator == null || operator.isBlank() ? "未知" : operator);
            alert.setConfirmTime(LocalDateTime.now());
            notifyUpdated(alert);
        }
    }

    @Override
    public void dispose(String alertId, DisposalRecord disposal) {
        if (disposal == null) {
            throw new IllegalArgumentException("处置记录不能为空");
        }
        synchronized (this) {
            AlertRecord alert = requireAlert(alertId);
            AlertStatus current = normalizeStatus(alert.getStatus());
            if (!current.canTransitTo(AlertStatus.DISPOSED)) {
                throw new AlertStateException(alertId, current, AlertStatus.DISPOSED);
            }

            // 以告警 ID 为准，防止界面传错；时间缺失时补当前时间
            disposal.setAlertId(alertId);
            if (disposal.getDisposalTime() == null) {
                disposal.setDisposalTime(LocalDateTime.now());
            }
            alert.setDisposal(disposal);
            alert.setStatus(AlertStatus.DISPOSED);
            notifyUpdated(alert);
        }
    }

    @Override
    public Optional<AlertRecord> findById(String alertId) {
        return Optional.ofNullable(alerts.get(alertId));
    }

    @Override
    public List<AlertRecord> query(AlertQuery query) {
        if (query == null) {
            return List.of();
        }
        return alerts.values().stream()
                .filter(alert -> matches(alert, query))
                .sorted(byTriggerTimeDesc())
                .toList();
    }

    @Override
    public List<AlertRecord> findActiveByStation(String stationCode) {
        return alerts.values().stream()
                .filter(alert -> Objects.equals(stationCode, alert.getStationCode()))
                .filter(AlertRecord::isActive)
                .sorted(byTriggerTimeDesc())
                .toList();
    }

    @Override
    public void addListener(AlertListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    /**
     * 启动时从文件恢复告警与处置记录（无历史监测记录时按未闭环最新告警恢复计数）。
     *
     * @param restoredAlerts 已加载的告警；可为空
     * @param disposals      已加载的处置记录；可为空
     */
    public void restore(Collection<AlertRecord> restoredAlerts,
                        Collection<DisposalRecord> disposals) {
        restore(restoredAlerts, disposals, null);
    }

    /**
     * 启动时从文件恢复告警、处置记录与连续超标计数。
     *
     * <p>优先依据 {@code restoredRecords} 按采集时间升序计算每站尾部真实连续超标数，
     * 避免“超标后已恢复正常，但旧告警未处置导致重启后误续计”的问题。</p>
     *
     * @param restoredAlerts  已加载的告警；可为空
     * @param disposals       已加载的处置记录；可为空
     * @param restoredRecords 已加载的监测记录；为空时退化为按最新未闭环告警推断
     */
    public void restore(Collection<AlertRecord> restoredAlerts,
                        Collection<DisposalRecord> disposals,
                        Collection<WaterQualityRecord> restoredRecords) {
        synchronized (this) {
            alerts.clear();
            lastProcessedTimeByStation.clear();
            activeChainTailByStation.clear();
            counter.resetAll();

            if (restoredAlerts != null) {
                for (AlertRecord alert : restoredAlerts) {
                    if (alert != null && alert.getAlertId() != null) {
                        alerts.put(alert.getAlertId(), alert);
                    }
                }
            }

            if (disposals != null) {
                Map<String, DisposalRecord> byAlertId = new HashMap<>();
                for (DisposalRecord disposal : disposals) {
                    if (disposal != null && disposal.getAlertId() != null) {
                        byAlertId.put(disposal.getAlertId(), disposal);
                    }
                }
                for (AlertRecord alert : alerts.values()) {
                    if (alert.getDisposal() == null) {
                        alert.setDisposal(byAlertId.get(alert.getAlertId()));
                    }
                }
            }

            if (restoredRecords != null) {
                restoreCounterFromRecords(restoredRecords);
            } else {
                restoreCounterFromAlerts();
            }
        }
    }

    private void restoreCounterFromRecords(Collection<WaterQualityRecord> restoredRecords) {
        Map<String, List<WaterQualityRecord>> byStation = new HashMap<>();
        for (WaterQualityRecord record : restoredRecords) {
            if (record == null || record.getStationCode() == null) {
                continue;
            }
            byStation.computeIfAbsent(record.getStationCode(), key -> new ArrayList<>()).add(record);
        }

        Comparator<WaterQualityRecord> byTimeAsc = Comparator.comparing(
                WaterQualityRecord::getCollectTime,
                Comparator.nullsFirst(LocalDateTime::compareTo));

        for (Map.Entry<String, List<WaterQualityRecord>> entry : byStation.entrySet()) {
            String stationCode = entry.getKey();
            List<WaterQualityRecord> stationRecords = entry.getValue();
            stationRecords.sort(byTimeAsc);

            int trailingExceeds = 0;
            LocalDateTime latestTime = null;
            for (WaterQualityRecord record : stationRecords) {
                if (record.getCollectTime() != null) {
                    latestTime = record.getCollectTime();
                }
                if (Boolean.TRUE.equals(record.getExceeded())) {
                    trailingExceeds++;
                } else if (Boolean.FALSE.equals(record.getExceeded())) {
                    trailingExceeds = 0;
                }
            }
            if (latestTime != null) {
                lastProcessedTimeByStation.put(stationCode, latestTime);
            }
            if (trailingExceeds > 0) {
                for (int i = 0; i < trailingExceeds; i++) {
                    counter.onResult(stationCode, true);
                }
                AlertRecord latestAlert = findLatestAlert(stationCode);
                if (latestAlert != null) {
                    activeChainTailByStation.put(stationCode, latestAlert.getAlertId());
                }
            }
        }
    }

    private void restoreCounterFromAlerts() {
        Map<String, AlertRecord> latestActiveByStation = new HashMap<>();
        for (AlertRecord alert : alerts.values()) {
            if (alert.getStationCode() == null || !alert.isActive()
                    || alert.getConsecutiveCount() <= 0) {
                continue;
            }
            latestActiveByStation.merge(alert.getStationCode(), alert, (a, b) -> {
                LocalDateTime ta = a.getTriggerTime();
                LocalDateTime tb = b.getTriggerTime();
                if (ta == null) {
                    return b;
                }
                if (tb == null) {
                    return a;
                }
                return tb.isAfter(ta) ? b : a;
            });
        }
        latestActiveByStation.forEach((stationCode, latest) -> {
            for (int i = 0; i < latest.getConsecutiveCount(); i++) {
                counter.onResult(stationCode, true);
            }
            activeChainTailByStation.put(stationCode, latest.getAlertId());
            if (latest.getTriggerTime() != null) {
                lastProcessedTimeByStation.put(stationCode, latest.getTriggerTime());
            }
        });
    }

    // ---------------------------------------------------------------------
    // 内部方法
    // ---------------------------------------------------------------------

    private AlertRecord createAlert(WaterQualityRecord record, JudgeResult result, int count) {
        AlertRecord alert = new AlertRecord();
        alert.setAlertId(nextAlertId(record.getCollectTime()));
        alert.setStationCode(record.getStationCode());
        alert.setStationName(resolveStationName(record.getStationCode()));
        alert.setTriggerTime(record.getCollectTime());
        alert.setConsecutiveCount(count);
        alert.setTriggerRecord(copyRecord(record));
        alert.setJudgeSnapshot(copyJudgeResult(result));
        alert.setExceedItems(new ArrayList<>(result.getExceedItems()));
        alert.setCreateTime(LocalDateTime.now());
        alert.setStatus(AlertStatus.PENDING_CONFIRM);
        return alert;
    }

    private AlertRecord findChainParent(String stationCode) {
        String tailId = activeChainTailByStation.get(stationCode);
        if (tailId != null) {
            AlertRecord tail = alerts.get(tailId);
            if (tail != null) {
                return tail;
            }
        }
        return findLatestAlert(stationCode);
    }

    private AlertRecord findLatestAlert(String stationCode) {
        return alerts.values().stream()
                .filter(alert -> Objects.equals(stationCode, alert.getStationCode()))
                .max(Comparator.comparing(AlertRecord::getTriggerTime,
                                Comparator.nullsFirst(LocalDateTime::compareTo))
                        .thenComparing(AlertRecord::getCreateTime,
                                Comparator.nullsFirst(LocalDateTime::compareTo)))
                .orElse(null);
    }

    private AlertRecord requireAlert(String alertId) {
        AlertRecord alert = alerts.get(alertId);
        if (alert == null) {
            throw new AlertNotFoundException(alertId);
        }
        return alert;
    }

    private AlertStatus normalizeStatus(AlertStatus status) {
        return status == null ? AlertStatus.PENDING_CONFIRM : status;
    }

    private boolean matches(AlertRecord alert, AlertQuery query) {
        if (query.getStationCode() != null
                && !query.getStationCode().equals(alert.getStationCode())) {
            return false;
        }
        if (query.getLevel() != null && query.getLevel() != alert.getLevel()) {
            return false;
        }
        if (query.getStatus() != null && query.getStatus() != alert.getStatus()) {
            return false;
        }
        LocalDateTime time = alert.getTriggerTime();
        if (query.getFrom() != null
                && (time == null || time.isBefore(query.getFrom()))) {
            return false;
        }
        if (query.getTo() != null
                && (time == null || time.isAfter(query.getTo()))) {
            return false;
        }
        return true;
    }

    private Comparator<AlertRecord> byTriggerTimeDesc() {
        // 最近的在前；时间缺失的排最后
        return Comparator.comparing(AlertRecord::getTriggerTime,
                Comparator.nullsLast(Comparator.reverseOrder()));
    }

    private String resolveStationName(String stationCode) {
        String name = stationNameResolver.apply(stationCode);
        return name == null || name.isBlank() ? stationCode : name;
    }

    private String nextAlertId(LocalDateTime triggerTime) {
        LocalDate date = triggerTime == null ? LocalDate.now() : triggerTime.toLocalDate();
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        return "ALT-" + ID_DATE.format(date) + "-" + suffix;
    }

    /** 复制原始记录 + 判定结果，作为告警快照，避免后续回填改到历史。 */
    private WaterQualityRecord copyRecord(WaterQualityRecord source) {
        WaterQualityRecord copy = new WaterQualityRecord();
        copy.setMsgId(source.getMsgId());
        copy.setStationCode(source.getStationCode());
        copy.setDeviceCode(source.getDeviceCode());
        copy.setCollectTime(source.getCollectTime());
        copy.setSource(source.getSource());
        copy.setPh(source.getPh());
        copy.setDissolvedOxygen(source.getDissolvedOxygen());
        copy.setTurbidity(source.getTurbidity());
        copy.setAmmoniaNitrogen(source.getAmmoniaNitrogen());
        copy.setWaterTemperature(source.getWaterTemperature());
        copy.setCategory(source.getCategory());
        copy.setExceeded(source.getExceeded());
        copy.setExceedItems(source.getExceedItems());
        copy.setScore(source.getScore());
        return copy;
    }

    /** 复制判定结论，exceedItems 用新列表，避免外部修改。 */
    private JudgeResult copyJudgeResult(JudgeResult source) {
        JudgeResult copy = new JudgeResult();
        copy.setStationCode(source.getStationCode());
        copy.setCollectTime(source.getCollectTime());
        copy.setJudgeMethod(source.getJudgeMethod());
        copy.setCategory(source.getCategory());
        copy.setExceeded(source.isExceeded());
        copy.setExceedItems(source.getExceedItems());
        copy.setScore(source.getScore());
        copy.setStandardName(source.getStandardName());
        copy.setEvaluationClass(source.getEvaluationClass());
        copy.setJudgeTime(source.getJudgeTime());
        return copy;
    }

    private void notifyCreated(AlertRecord alert) {
        for (AlertListener listener : listeners) {
            try {
                listener.onAlertCreated(alert);
            } catch (RuntimeException e) {
                // 界面监听器异常不能影响告警主流程，否则一条记录会把整条接入链路打断
                System.err.println("AlertListener.onAlertCreated 异常：" + e.getMessage());
            }
        }
    }

    private void notifyUpdated(AlertRecord alert) {
        for (AlertListener listener : listeners) {
            try {
                listener.onAlertUpdated(alert);
            } catch (RuntimeException e) {
                System.err.println("AlertListener.onAlertUpdated 异常：" + e.getMessage());
            }
        }
    }
}
