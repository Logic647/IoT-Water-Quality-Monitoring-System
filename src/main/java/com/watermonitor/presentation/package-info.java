/**
 * 成员 C：展示与存储（界面 + 查询 + 统计 + 可视化 + 持久化 + 导出）。
 *
 * <h2>包内结构</h2>
 * <table border="1">
 *     <caption>C 的模块划分</caption>
 *     <tr><th>子包</th><th>职责</th><th>关键类</th></tr>
 *     <tr><td>{@code presentation.query}</td><td>记录组合查询</td><td>RecordQueryService</td></tr>
 *     <tr><td>{@code presentation.statistics}</td><td>站点统计、类别占比、超标因子、评分</td><td>StatisticsService</td></tr>
 *     <tr><td>{@code presentation.storage}</td><td>六类数据本地文件读写</td><td>PersistenceService、StorageLayout</td></tr>
 *     <tr><td>{@code presentation.export}</td><td>CSV 导出</td><td>CsvExporter</td></tr>
 *     <tr><td>{@code presentation.report}</td><td>月度报告</td><td>MonthlyReportGenerator</td></tr>
 * </table>
 *
 * <h2>数据怎么进来</h2>
 * <pre>
 * A DataIngestService
 *        │ ProcessedRecord（已判定 + 新告警）
 *        ▼
 * C 内存仓库 ──> 记录表 / 趋势图 / 统计 / CSV / 月报
 *        │
 *        └──> PersistenceService 追加 records.jsonl、alerts.json
 *
 * B3 AlarmEngine ──AlertListener──> C 告警列表 + 处置面板
 * </pre>
 *
 * <h2>推荐实现顺序</h2>
 * <ol>
 *     <li>先写 {@code StorageLayout} 对应的文件读写（PersistenceService），用固定样例跑通
 *         “存进去 → 读出来”；</li>
 *     <li>再写 {@code RecordQueryService}，用内存列表过滤，界面表格先能显示；</li>
 *     <li>然后写 {@code StatisticsService}，先表格后图表；</li>
 *     <li>最后接 CSV 和月报，复用查询/统计结果。</li>
 * </ol>
 *
 * <h2>Swing 线程规则</h2>
 * <p>MQTT 回调线程和定时任务不是 EDT。任何刷新表格/图表/按钮状态的代码都要
 * {@code SwingUtilities.invokeLater(...)}；持久化等耗时 IO 放到后台线程或单线程队列，
 * 不要阻塞 EDT。</p>
 *
 * <h2>必测用例</h2>
 * <ul>
 *     <li>空数据启动：六个文件都不存在，界面不报错；</li>
 *     <li>写入后重启：站点、设备、记录、标准、告警、处置全部恢复；</li>
 *     <li>查询组合条件：站点 + 时间 + 类别 + 是否超标，无匹配提示；</li>
 *     <li>统计口径：未判定记录不计入类别占比；</li>
 *     <li>CSV：中文用 Excel 打开不乱码，含逗号/引号的字段不串列；</li>
 *     <li>月报：空月份也能生成，月份边界不漏 1 号 00:00 的数据。</li>
 * </ul>
 *
 * @since 1.0
 */
package com.watermonitor.presentation;
