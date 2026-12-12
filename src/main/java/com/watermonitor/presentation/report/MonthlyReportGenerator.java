package com.watermonitor.presentation.report;

import java.io.IOException;
import java.nio.file.Path;

/**
 * 水质监测月报生成器（成员 C，任务书功能 12）。
 *
 * <h2>输出形式</h2>
 * <p>默认生成 Markdown 文件 {@code monthly-report-yyyy-MM.md}，UTF-8 编码。
 * Markdown 便于直接提交到课程仓库，也方便答辩时展示；如需 Word/PDF，
 * 可在实现里替换为 POI 或先导出 Markdown 再转换。</p>
 *
 * <h2>月份范围</h2>
 * <p>使用左闭右开区间，避免月底 23:59:59.999 漏数据：</p>
 * <pre>
 * from = 2026-11-01 00:00:00
 * to   = 2026-12-01 00:00:00   （不含）
 * </pre>
 * <p>实现代码：</p>
 * <pre>{@code
 * LocalDateTime from = LocalDate.of(year, month, 1).atStartOfDay();
 * LocalDateTime to = from.plusMonths(1);
 * StatisticsQuery query = new StatisticsQuery(null, from, to);
 * }</pre>
 *
 * <h2>月报至少包含</h2>
 * <table border="1">
 *     <caption>章节与数据来源</caption>
 *     <tr><th>章节</th><th>数据来源</th></tr>
 *     <tr><td>1. 监测概况（站点数、记录数、超标数/率）</td><td>{@code StatisticsService.stationStatistics}</td></tr>
 *     <tr><td>2. 站点排名</td><td>{@code StatisticsService.stationScores} + B3 {@code RankingService}</td></tr>
 *     <tr><td>3. 水质类别占比</td><td>{@code StatisticsService.categoryShares}</td></tr>
 *     <tr><td>4. 主要超标因子</td><td>{@code StatisticsService.exceedFactorStatistics}</td></tr>
 *     <tr><td>5. 告警与处置汇总</td><td>{@code AlarmEngine.query}（时间范围同月）</td></tr>
 *     <tr><td>6. 典型异常记录</td><td>{@code RecordQueryService.query}（exceeded=true，取前 N 条）</td></tr>
 * </table>
 *
 * <h2>无数据处理</h2>
 * <p>本月没有记录时仍要生成文件，正文写“本月无监测数据”，不要抛异常或返回 null；
 * 这样定时任务不会因为空月份中断。</p>
 *
 * <h2>推荐实现步骤</h2>
 * <ol>
 *     <li>校验 month 在 1–12，创建输出目录；</li>
 *     <li>构造本月的 {@code StatisticsQuery}（左闭右开）；</li>
 *     <li>依次取统计、评分、排名、告警、异常记录；</li>
 *     <li>用 {@code StringBuilder} 按章节拼 Markdown；</li>
 *     <li>写文件并返回路径；IO 异常原样抛出，由界面提示。</li>
 * </ol>
 *
 * @since 1.0
 */
public interface MonthlyReportGenerator {

    /**
     * 生成指定月份的月报文件。
     *
     * @param year            年份，如 2026
     * @param month           月份 1–12
     * @param outputDirectory 输出目录；不存在时自动创建
     * @return 实际生成的文件路径
     * @throws IllegalArgumentException 月份不在 1–12
     * @throws IOException              磁盘写入失败
     */
    Path generate(int year, int month, Path outputDirectory) throws IOException;
}
