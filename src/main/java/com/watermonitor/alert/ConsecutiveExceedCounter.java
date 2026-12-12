package com.watermonitor.alert;

/**
 * 连续超标计数器（成员 B3）。
 *
 * <h2>它解决什么问题</h2>
 * <p>任务书要求“同一站点连续三条数据超标升级为严重告警”。这个接口只负责
 * <b>数到几</b>，不负责建告警、不负责判定，职责单一，方便单独写单元测试。</p>
 *
 * <h2>推荐实现</h2>
 * <p>内部用 {@code ConcurrentHashMap<String, Integer>}：</p>
 * <pre>{@code
 * private final Map<String, Integer> counts = new ConcurrentHashMap<>();
 *
 * public int onResult(String stationCode, boolean exceeded) {
 *     if (!exceeded) {
 *         counts.put(stationCode, 0);          // 正常数据清零，不是 remove
 *         return 0;
 *     }
 *     return counts.merge(stationCode, 1, Integer::sum);
 * }
 * }</pre>
 * <p>用 {@code merge} 保证并发下不会丢计数；MQTT 回调和手动录入可能同时到达。</p>
 *
 * <h2>示例</h2>
 * <pre>
 * 输入：超标、超标、超标、正常、超标
 * 返回：  1     2     3     0     1
 * </pre>
 * <p>第 3 条返回 3，{@link AlarmEngine} 据此生成严重告警。</p>
 *
 * <h2>注意</h2>
 * <ul>
 *     <li>正常数据要置 0 而不是删除 key，这样 {@link #currentCount} 能区分
 *         “从没上报过”和“刚恢复”；</li>
 *     <li>计数只按站点，不按设备；同一站点多台设备也共享连续超标语义；</li>
 *     <li>应用重启后计数从 0 开始，历史告警不受影响；如需跨重启保持，由 C 持久化后回填。</li>
 * </ul>
 *
 * @since 1.0
 */
public interface ConsecutiveExceedCounter {

    /**
     * 记录一条判定结果并返回该站点最新的连续超标条数。
     *
     * <p><b>副作用：</b>超标时计数 +1；未超标时计数置 0。</p>
     *
     * @param stationCode 站点编号
     * @param exceeded    本条是否超标；取 {@code JudgeResult.isExceeded()}，不要用“离线”判断
     * @return 最新连续超标条数；未超标返回 0
     */
    int onResult(String stationCode, boolean exceeded);

    /** 查询当前连续超标条数；未登记过的站点返回 0，不产生副作用。 */
    int currentCount(String stationCode);

    /** 把指定站点计数清零；用于删除站点或人工纠错。 */
    void reset(String stationCode);

    /** 清空全部站点计数；用于测试或系统重置。 */
    void resetAll();
}
