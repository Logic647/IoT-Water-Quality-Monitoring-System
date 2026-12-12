package com.watermonitor.presentation.storage;

import com.watermonitor.common.model.AlertRecord;
import com.watermonitor.common.model.DisposalRecord;
import com.watermonitor.common.model.SamplingDevice;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.model.WaterStation;
import com.watermonitor.judge.standard.WaterQualityStandard;

import java.nio.file.Path;
import java.util.List;

/**
 * 本地文件持久化服务（成员 C，任务书功能 12）。
 *
 * <p>启动时 {@link #loadAll()} 加载全部业务数据；档案/标准/告警变化时按类型保存。
 * 监测记录使用 JSON Lines 追加写入，避免每次全量重写。</p>
 *
 * <p>实现要求：所有写操作线程安全；JSON 使用 Jackson，时间格式按
 * {@link StorageLayout#DATE_TIME_FORMATTER}；未知字段忽略，保证旧文件可被新版本读取。</p>
 *
 * @since 1.0
 */
public interface PersistenceService {

    /** 启动时一次性加载全部数据；文件不存在时返回空快照而不是抛异常。 */
    SystemSnapshot loadAll();

    /** 全量保存（首次初始化、数据修复、报告归档时使用）。 */
    void saveAll(SystemSnapshot snapshot);

    List<WaterStation> loadStations();

    void saveStations(List<WaterStation> stations);

    List<SamplingDevice> loadDevices();

    void saveDevices(List<SamplingDevice> devices);

    List<WaterQualityRecord> loadRecords();

    void saveRecords(List<WaterQualityRecord> records);

    /** 追加一条监测记录（JSON Lines），供实时接入使用。 */
    void appendRecord(WaterQualityRecord record);

    List<WaterQualityStandard> loadStandards();

    void saveStandards(List<WaterQualityStandard> standards);

    List<AlertRecord> loadAlerts();

    void saveAlerts(List<AlertRecord> alerts);

    /** 新告警追加；实现可重写整个 alerts.json。 */
    void appendAlert(AlertRecord alert);

    /** 告警状态/处置信息变化后更新。 */
    void updateAlert(AlertRecord alert);

    List<DisposalRecord> loadDisposals();

    void saveDisposals(List<DisposalRecord> disposals);

    /** 把缓冲区刷盘；未实现缓冲时可为空操作。 */
    void flush();

    Path getDataDirectory();
}
