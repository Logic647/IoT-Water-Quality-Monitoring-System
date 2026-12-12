/**
 * 成员 B3：告警与排名。
 *
 * <h2>包内类</h2>
 * <table border="1">
 *     <caption>B3 职责划分</caption>
 *     <tr><th>类型</th><th>职责</th><th>你不做什么</th></tr>
 *     <tr>
 *         <td>{@link com.watermonitor.alert.ConsecutiveExceedCounter}</td>
 *         <td>按站点数“连续超标了几条”</td>
 *         <td>不建告警、不判定水质</td>
 *     </tr>
 *     <tr>
 *         <td>{@link com.watermonitor.alert.AlarmEngine}</td>
 *         <td>根据判定结果和连续计数生成/升级/确认/处置告警</td>
 *         <td>不写文件、不计算水质类别</td>
 *     </tr>
 *     <tr>
 *         <td>{@link com.watermonitor.alert.rank.ScoreRankingComparator}</td>
 *         <td>决定同分站点的展示顺序</td>
 *         <td>不生成名次</td>
 *     </tr>
 *     <tr>
 *         <td>{@link com.watermonitor.alert.rank.RankingService}</td>
 *         <td>按竞赛排名生成名次</td>
 *         <td>不计算评分（C 负责）</td>
 *     </tr>
 * </table>
 *
 * <h2>数据从哪来、到哪去</h2>
 * <pre>
 * B2 JudgeResult ──> AlarmEngine.handle ──> List&lt;AlertRecord&gt;
 *                          │                        │
 *                          ▼                        ▼
 *              ConsecutiveExceedCounter      AlertListener
 *                                               │
 *                                               ▼
 *                                        C 持久化/界面
 *
 * C StationScore ──> RankingService.rank ──> List&lt;RankingItem&gt; ──> C 界面
 * </pre>
 *
 * <h2>推荐实现顺序</h2>
 * <ol>
 *     <li>先写 {@code ConsecutiveExceedCounterImpl}：一个 Map + 单元测试，5 分钟能跑通；</li>
 *     <li>再写 {@code AlarmEngineImpl.handle}：先用桩 JudgeResult 跑“超/超/超/正常”；</li>
 *     <li>补 confirm/dispose 状态机：重点测非法流转；</li>
 *     <li>最后写排名：比较器已有骨架，RankingService 只需竞赛排名循环。</li>
 * </ol>
 *
 * <h2>联调入口</h2>
 * <p>集成层在 {@code RecordProcessor} 中按“B2 判定 → B3 handle”顺序调用；
 * C 通过 {@link com.watermonitor.common.event.AlertListener} 接收新告警与状态变化。</p>
 *
 * <h2>必测用例</h2>
 * <ul>
 *     <li>连续 3 条超标：第 1、2 条一般，第 3 条严重，parent/root 链正确；</li>
 *     <li>连续 3 条后恢复正常：计数清零，再超标重新从 1 开始；</li>
 *     <li>待确认告警直接 dispose：抛 {@code AlertStateException}；</li>
 *     <li>已处置告警再次 confirm/dispose：抛 {@code AlertStateException}；</li>
 *     <li>两个站点交替超标：计数互不影响；</li>
 *     <li>排名同分、null 分、空集合：名次与并列标记符合约定。</li>
 * </ul>
 *
 * @since 1.0
 */
package com.watermonitor.alert;
