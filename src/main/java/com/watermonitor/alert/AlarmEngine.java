package com.watermonitor.alert;

import com.watermonitor.common.event.AlertListener;
import com.watermonitor.common.model.AlertRecord;
import com.watermonitor.common.model.DisposalRecord;
import com.watermonitor.common.model.JudgeResult;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.query.AlertQuery;

import java.util.List;
import java.util.Optional;

/**
 * 告警引擎（成员 B3，任务书功能 9）。
 *
 * <p>规则：</p>
 * <ul>
 *     <li>单条超标生成一般告警；</li>
 *     <li>同一站点连续 3 条超标，第 3 条升级为严重告警，并通过
 *         {@code parentAlertId/rootAlertId} 保留原告警关联；</li>
 *     <li>正常数据清零连续计数，不生成告警；</li>
 *     <li>告警状态只能按“待确认 → 已确认 → 已处置”流转。</li>
 * </ul>
 *
 * <p>B3 不直接写文件；C 通过 {@link AlertListener} 接收变化并持久化。</p>
 *
 * @since 1.0
 */
public interface AlarmEngine {

    /**
     * 处理一条已判定记录，返回本条新产生的告警（可能为空）。
     *
     * <p>未超标时必须同步清零该站点连续计数。</p>
     */
    List<AlertRecord> handle(WaterQualityRecord record, JudgeResult result);

    /**
     * 确认告警：待确认 → 已确认，记录确认人与时间。
     *
     * @throws com.watermonitor.common.exception.AlertNotFoundException 告警不存在
     * @throws com.watermonitor.common.exception.AlertStateException 状态不允许流转
     */
    void confirm(String alertId, String operator);

    /**
     * 处置告警：已确认 → 已处置，保存处置记录并挂到告警上。
     *
     * @throws com.watermonitor.common.exception.AlertNotFoundException 告警不存在
     * @throws com.watermonitor.common.exception.AlertStateException 状态不允许流转
     */
    void dispose(String alertId, DisposalRecord disposal);

    Optional<AlertRecord> findById(String alertId);

    List<AlertRecord> query(AlertQuery query);

    /** 某站点未闭环的告警（待确认或已确认）。 */
    List<AlertRecord> findActiveByStation(String stationCode);

    void addListener(AlertListener listener);
}
