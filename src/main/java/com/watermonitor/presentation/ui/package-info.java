/**
 * C 的 Swing 界面层。
 *
 * <h2>三区布局</h2>
 * <pre>
 * ┌──────────┬──────────────────────────────┬──────────────────────┐
 * │ 站点列表 │ 查询条件                     │ 趋势曲线             │
 * │ 在线状态 │ 监测记录表                   │ 类别饼图             │
 * │          │                              │ 统计排名 / 告警处置  │
 * └──────────┴──────────────────────────────┴──────────────────────┘
 * </pre>
 *
 * <h2>类与职责</h2>
 * <table border="1">
 *     <caption>UI 类</caption>
 *     <tr><th>类</th><th>职责</th></tr>
 *     <tr><td>MainFrame</td><td>三区布局、菜单、事件接线、刷新调度</td></tr>
 *     <tr><td>StationListPanel</td><td>左侧站点列表 + 在线状态，离线置顶</td></tr>
 *     <tr><td>QueryPanel</td><td>站点/时间/类别/是否超标组合查询</td></tr>
 *     <tr><td>RecordTableModel</td><td>中部记录表模型</td></tr>
 *     <tr><td>TrendChartPanel</td><td>单指标趋势曲线，超标点红色</td></tr>
 *     <tr><td>CategoryPiePanel</td><td>类别占比饼图 + 图例</td></tr>
 *     <tr><td>StatisticsPanel</td><td>站点统计表 + B3 排名表</td></tr>
 *     <tr><td>AlertPanel</td><td>告警列表、确认、处置</td></tr>
 *     <tr><td>ManualEntryDialog</td><td>手动录入，走统一解析管道</td></tr>
 *     <tr><td>DisposalDialog</td><td>处置人/措施/结论登记</td></tr>
 * </table>
 *
 * <h2>依赖</h2>
 * <p>{@code MainFrame} 只依赖 {@code B3CModule}、{@code OnlineMonitor}、
 * {@code StationArchiveService}、{@code DataIngestService} 四个接口/门面；
 * 后三个允许为 {@code null}，界面会降级显示。</p>
 *
 * <h2>Swing 线程</h2>
 * <p>服务回调可能在 MQTT 线程/定时任务线程，所有刷新都通过
 * {@link javax.swing.SwingUtilities#invokeLater} 切回 EDT。</p>
 *
 * @since 1.0
 */
package com.watermonitor.presentation.ui;
