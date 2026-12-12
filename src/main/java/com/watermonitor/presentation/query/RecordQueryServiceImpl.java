package com.watermonitor.presentation.query;

import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.query.RecordQuery;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * {@link RecordQueryService} 的默认实现：在内存记录列表上过滤。
 *
 * <h2>为什么用内存列表</h2>
 * <p>课程项目数据量不大，启动时 {@code PersistenceService.loadAll()} 把 records.jsonl
 * 读进内存，运行中 {@code ProcessedRecordListener} 追加到同一个列表。查询只读内存，
 * 避免每次点查询都扫一遍文件。</p>
 *
 * <h2>线程安全</h2>
 * <p>记录列表可能被 MQTT 回调线程追加、被 EDT 查询。所有访问都用
 * {@code synchronized (records)} 拷贝快照，查询在快照上做，避免
 * {@link java.util.ConcurrentModificationException}。</p>
 *
 * <h2>排序</h2>
 * <p>采集时间倒序（最近在前），时间相同按站点编号升序，保证分页稳定。</p>
 */
public final class RecordQueryServiceImpl implements RecordQueryService {

    private final List<WaterQualityRecord> records;

    /**
     * @param records 共享的记录列表；C 的其他组件也往这个列表追加新记录
     */
    public RecordQueryServiceImpl(List<WaterQualityRecord> records) {
        this.records = Objects.requireNonNull(records, "records 不能为空");
    }

    /** 实时接入时追加一条记录；null 忽略。 */
    public void addRecord(WaterQualityRecord record) {
        if (record != null) {
            synchronized (records) {
                records.add(record);
            }
        }
    }

    /** 启动时恢复历史记录；会先清空当前内存列表。 */
    public void restore(List<WaterQualityRecord> restored) {
        synchronized (records) {
            records.clear();
            if (restored != null) {
                records.addAll(restored);
            }
        }
    }

    @Override
    public List<WaterQualityRecord> query(RecordQuery query) {
        RecordQuery effective = query == null ? new RecordQuery() : query;

        List<WaterQualityRecord> sorted = snapshot().stream()
                .filter(record -> matches(record, effective))
                .sorted(byCollectTimeDesc())
                .toList();

        int offset = Math.max(0, effective.getOffset());
        if (offset >= sorted.size()) {
            return List.of();
        }
        int end = effective.getLimit() == null
                ? sorted.size()
                : Math.min(sorted.size(), offset + Math.max(0, effective.getLimit()));
        return new ArrayList<>(sorted.subList(offset, end));
    }

    @Override
    public Optional<WaterQualityRecord> findByKey(String stationCode, LocalDateTime collectTime) {
        return snapshot().stream()
                .filter(record -> Objects.equals(stationCode, record.getStationCode()))
                .filter(record -> Objects.equals(collectTime, record.getCollectTime()))
                .findFirst();
    }

    @Override
    public long count(RecordQuery query) {
        RecordQuery effective = query == null ? new RecordQuery() : query;
        return snapshot().stream()
                .filter(record -> matches(record, effective))
                .count();
    }

    // ---------------------------------------------------------------------
    // 内部方法
    // ---------------------------------------------------------------------

    private List<WaterQualityRecord> snapshot() {
        synchronized (records) {
            return new ArrayList<>(records);
        }
    }

    private boolean matches(WaterQualityRecord record, RecordQuery query) {
        if (query.getStationCode() != null
                && !query.getStationCode().equals(record.getStationCode())) {
            return false;
        }

        LocalDateTime collectTime = record.getCollectTime();
        if (query.getFrom() != null
                && (collectTime == null || collectTime.isBefore(query.getFrom()))) {
            return false;
        }
        if (query.getTo() != null
                && (collectTime == null || collectTime.isAfter(query.getTo()))) {
            return false;
        }

        if (query.getCategory() != null && query.getCategory() != record.getCategory()) {
            return false;
        }

        // 注意：exceeded 可能是 null（未判定），必须用 equals 而不是 == true
        if (query.getExceeded() != null
                && !query.getExceeded().equals(record.getExceeded())) {
            return false;
        }
        return true;
    }

    private Comparator<WaterQualityRecord> byCollectTimeDesc() {
        return Comparator.comparing(WaterQualityRecord::getCollectTime,
                        Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(WaterQualityRecord::getStationCode,
                        Comparator.nullsLast(Comparator.naturalOrder()));
    }
}
