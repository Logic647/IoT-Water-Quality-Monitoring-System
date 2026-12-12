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
 * <h2>它负责什么</h2>
 * <p>输入一条已经由 B2 判定过的记录，根据“是否超标 + 该站点连续超标次数”决定：
 * 不生成告警 / 生成一般告警 / 升级为严重告警。它<b>不判定水质</b>，也<b>不写文件</b>。</p>
 *
 * <h2>与别人的接口</h2>
 * <ul>
 *     <li>消费 B2 的 {@link JudgeResult} 和原始 {@link WaterQualityRecord}；</li>
 *     <li>内部使用 {@link ConsecutiveExceedCounter} 维护每个站点的连续超标数；</li>
 *     <li>通过 {@link AlertListener} 通知 C 持久化与刷新界面；</li>
 *     <li>站点名称从 B1 档案取，取不到时退化为站点编号（不要因此阻断告警）。</li>
 * </ul>
 *
 * <h2>handle 的推荐流程</h2>
 * <pre>{@code
 * if (!result.isExceeded()) {
 *     counter.onResult(stationCode, false);   // 正常数据必须清零
 *     return List.of();
 * }
 *
 * int count = counter.onResult(stationCode, true);
 * AlertRecord alert = buildAlert(record, result, count);
 *
 * if (count >= 3) {
 *     alert.setLevel(AlertLevel.SEVERE);
 *     AlertRecord parent = findLatestActiveGeneral(stationCode);
 *     if (parent != null) {
 *         alert.setParentAlertId(parent.getAlertId());
 *         alert.setRootAlertId(parent.getRootAlertId() == null
 *                 ? parent.getAlertId() : parent.getRootAlertId());
 *     }
 * }
 *
 * alertStore.add(alert);
 * listeners.forEach(listener -> listener.onAlertCreated(alert));
 * return List.of(alert);
 * }</pre>
 *
 * <h2>升级链示例</h2>
 * <pre>
 * 第 1 条超标  -> 一般告警 A1（链根，parent = null, root = A1）
 * 第 2 条超标  -> 一般告警 A2（建议 parent = A1, root = A1）
 * 第 3 条超标  -> 严重告警 A3（parent = A2, root = A1, consecutiveCount = 3）
 * 第 4 条正常  -> 计数清零，不生成告警
 * </pre>
 * <p>契约只强制“严重告警指回最近一条未闭环的一般告警”。建议一般告警也互相挂
 * {@code parentAlertId}，这样报告里可以画出完整升级链。</p>
 *
 * <h2>快照要求</h2>
 * <p>{@code triggerRecord} 和 {@code judgeSnapshot} 必须是触发时的<b>副本</b>，
 * 不能直接引用后续还会被修改的对象。否则界面回填判定结果、或后续数据变化时，
 * 历史告警会“跟着变”，复核就失去意义。</p>
 *
 * <h2>线程安全</h2>
 * <p>MQTT 回调线程和手动录入可能同时调用 {@link #handle}。计数器与告警集合必须线程安全；
 * 对“读计数 → 建告警 → 入集合”这段建议按站点加锁，避免连续第 3 条被并发拆成两条一般告警。</p>
 *
 * <h2>持久化</h2>
 * <p>本接口不写文件。C 监听 {@link AlertListener}，在
 * {@link AlertListener#onAlertCreated} / {@link AlertListener#onAlertUpdated}
 * 中调用 {@code PersistenceService.appendAlert/updateAlert}。</p>
 *
 * <h2>常见错误</h2>
 * <ul>
 *     <li>正常数据忘记调用 {@code counter.onResult(code, false)}，计数永远不清零；</li>
 *     <li>第 3 条既生成一般告警又生成严重告警，导致重复告警；</li>
 *     <li>快照直接引用原对象，后续回填把历史告警改掉；</li>
 *     <li>{@link #confirm} 不校验状态，把已处置告警改回已确认；</li>
 *     <li>把“离线”当成“超标”——在线状态由 A 管，告警只看 {@code result.isExceeded()}。</li>
 * </ul>
 *
 * @since 1.0
 */
public interface AlarmEngine {

    /**
     * 处理一条已判定记录，返回本条新产生的告警（可能为空）。
     *
     * <p><b>副作用：</b>更新该站点连续超标计数；把新告警加入内部集合；
     * 触发 {@link AlertListener#onAlertCreated}。未超标时必须同步清零计数。</p>
     *
     * <p><b>告警数量约定：</b></p>
     * <ul>
     *     <li>未超标：返回空列表；</li>
     *     <li>超标且连续数 1–2：返回 1 条一般告警；</li>
     *     <li>超标且连续数 ≥3：返回 1 条严重告警（不再额外返回一般告警）。</li>
     * </ul>
     *
     * @param record 已解析、已判定的记录；用于取站点、采集时间与指标快照
     * @param result B2 的判定结论；不得为 {@code null}
     * @return 本条新产生的告警；未超标返回空列表，不返回 {@code null}
     */
    List<AlertRecord> handle(WaterQualityRecord record, JudgeResult result);

    /**
     * 确认告警：待确认 → 已确认，记录确认人与时间。
     *
     * <p>实现步骤：按 ID 取告警（不存在抛 {@code AlertNotFoundException}）→
     * 判断 {@code current.canTransitTo(CONFIRMED)}（不允许抛 {@code AlertStateException}）→
     * 设置状态、确认人、确认时间 → 触发 {@link AlertListener#onAlertUpdated}。</p>
     *
     * @param alertId  告警 ID
     * @param operator 确认人；为空时应拒绝或记为“未知”
     * @throws com.watermonitor.common.exception.AlertNotFoundException 告警不存在
     * @throws com.watermonitor.common.exception.AlertStateException 状态不允许流转
     */
    void confirm(String alertId, String operator);

    /**
     * 处置告警：已确认 → 已处置，保存处置记录并挂到告警上。
     *
     * <p>实现步骤：按 ID 取告警 → 校验当前状态必须是 {@code CONFIRMED} →
     * 补全 {@code disposal.alertId}（应与参数一致）→ 设置状态、处置记录 →
     * 触发 {@link AlertListener#onAlertUpdated}，C 再持久化处置记录。</p>
     *
     * <p>不允许从“待确认”直接跳到“已处置”；任务书要求先确认再登记处置。</p>
     *
     * @param alertId  告警 ID
     * @param disposal 处置记录；处置人、措施、结论、时间应齐全
     * @throws com.watermonitor.common.exception.AlertNotFoundException 告警不存在
     * @throws com.watermonitor.common.exception.AlertStateException 状态不允许流转
     */
    void dispose(String alertId, DisposalRecord disposal);

    /** 按 ID 查告警；不存在返回 {@link Optional#empty()}。 */
    Optional<AlertRecord> findById(String alertId);

    /**
     * 组合查询告警。
     *
     * <p>所有非空条件按“与”过滤；时间按 {@code triggerTime} 闭区间；
     * 结果按触发时间倒序（最近的在前）。无匹配返回空列表。</p>
     */
    List<AlertRecord> query(AlertQuery query);

    /** 某站点未闭环的告警（待确认或已确认），按触发时间倒序。 */
    List<AlertRecord> findActiveByStation(String stationCode);

    /**
     * 注册告警变化监听器。
     *
     * <p>监听器可能在 MQTT 回调线程被调用，Swing 界面必须用
     * {@code SwingUtilities.invokeLater} 切回 EDT 再更新组件。</p>
     */
    void addListener(AlertListener listener);
}
