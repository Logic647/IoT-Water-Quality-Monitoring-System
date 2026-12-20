package com.watermonitor.presentation.report;

import com.watermonitor.alert.AlarmEngine;
import com.watermonitor.alert.rank.RankingService;
import com.watermonitor.alert.rank.ScoreRankingComparator;
import com.watermonitor.common.model.AlertRecord;
import com.watermonitor.common.model.CategoryShare;
import com.watermonitor.common.model.DisposalRecord;
import com.watermonitor.common.model.ExceedFactorStatistic;
import com.watermonitor.common.model.ExceedItem;
import com.watermonitor.common.model.RankingItem;
import com.watermonitor.common.model.StationScore;
import com.watermonitor.common.model.StationStatistics;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.query.AlertQuery;
import com.watermonitor.common.query.RecordQuery;
import com.watermonitor.common.query.StatisticsQuery;
import com.watermonitor.presentation.query.RecordQueryService;
import com.watermonitor.presentation.statistics.StatisticsService;
import com.watermonitor.presentation.storage.StorageLayout;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * {@link MonthlyReportGenerator} 的默认实现：生成 Markdown 月报。
 *
 * <h2>月份边界</h2>
 * <p>左闭右开：{@code [本月1日00:00, 下月1日00:00)}。不要用“月末 23:59:59”，
 * 否则会漏掉 23:59:59.500 这种带毫秒的数据。</p>
 *
 * <h2>数据来源</h2>
 * <ul>
 *     <li>概况：{@link StatisticsService#stationStatistics};</li>
 *     <li>排名：{@link StatisticsService#stationScores} + {@link RankingService};</li>
 *     <li>类别/因子：{@link StatisticsService#categoryShares} /
 *         {@link StatisticsService#exceedFactorStatistics};</li>
 *     <li>告警：{@link AlarmEngine#query};</li>
 *     <li>典型异常：{@link RecordQueryService#query} 取超标前 10 条。</li>
 * </ul>
 */
public final class MonthlyReportGeneratorImpl implements MonthlyReportGenerator {

    private final StatisticsService statisticsService;
    private final RankingService rankingService;
    private final RecordQueryService recordQueryService;
    private final AlarmEngine alarmEngine;
    private final Function<String, String> stationNameResolver;

    public MonthlyReportGeneratorImpl(StatisticsService statisticsService,
                                      RankingService rankingService,
                                      RecordQueryService recordQueryService,
                                      AlarmEngine alarmEngine) {
        this(statisticsService, rankingService, recordQueryService, alarmEngine, code -> code);
    }

    public MonthlyReportGeneratorImpl(StatisticsService statisticsService,
                                      RankingService rankingService,
                                      RecordQueryService recordQueryService,
                                      AlarmEngine alarmEngine,
                                      Function<String, String> stationNameResolver) {
        this.statisticsService = Objects.requireNonNull(statisticsService);
        this.rankingService = Objects.requireNonNull(rankingService);
        this.recordQueryService = Objects.requireNonNull(recordQueryService);
        this.alarmEngine = Objects.requireNonNull(alarmEngine);
        this.stationNameResolver = stationNameResolver == null ? code -> code : stationNameResolver;
    }

    @Override
    public Path generate(int year, int month, Path outputDirectory) throws IOException {
        if (month < 1 || month > 12) {
            throw new IllegalArgumentException("月份必须在 1–12 之间：" + month);
        }
        if (outputDirectory == null) {
            throw new IllegalArgumentException("输出目录不能为空");
        }

        LocalDateTime from = LocalDate.of(year, month, 1).atStartOfDay();
        LocalDateTime to = from.plusMonths(1);
        // 底层查询条件为闭区间 [from, queryTo]，用下月 1 日 00:00 减 1 纳秒实现严格左闭右开 [from, to)
        LocalDateTime queryTo = to.minusNanos(1);
        StatisticsQuery statisticsQuery = new StatisticsQuery(null, from, queryTo);

        List<StationStatistics> statistics =
                statisticsService.stationStatistics(statisticsQuery);
        List<CategoryShare> categoryShares =
                statisticsService.categoryShares(statisticsQuery);
        List<ExceedFactorStatistic> factorStatistics =
                statisticsService.exceedFactorStatistics(statisticsQuery);
        List<StationScore> stationScores =
                statisticsService.stationScores(statisticsQuery);
        List<RankingItem> ranking = rankingService.rank(stationScores);

        AlertQuery alertQuery = new AlertQuery();
        alertQuery.setFrom(from);
        alertQuery.setTo(queryTo);
        List<AlertRecord> alerts = alarmEngine.query(alertQuery);

        RecordQuery recordQuery = new RecordQuery();
        recordQuery.setFrom(from);
        recordQuery.setTo(queryTo);
        recordQuery.setExceeded(true);
        recordQuery.setLimit(10);
        List<WaterQualityRecord> typicalRecords = recordQueryService.query(recordQuery);

        String markdown = buildReport(year, month, from, to, statistics, ranking,
                categoryShares, factorStatistics, alerts, typicalRecords);

        Files.createDirectories(outputDirectory);
        Path file = outputDirectory.resolve(String.format(Locale.ROOT,
                "monthly-report-%04d-%02d.md", year, month));
        Files.writeString(file, markdown, StandardCharsets.UTF_8);
        return file;
    }

    // ---------------------------------------------------------------------
    // 报告拼装
    // ---------------------------------------------------------------------

    private String buildReport(int year, int month,
                               LocalDateTime from, LocalDateTime to,
                               List<StationStatistics> statistics,
                               List<RankingItem> ranking,
                               List<CategoryShare> categoryShares,
                               List<ExceedFactorStatistic> factorStatistics,
                               List<AlertRecord> alerts,
                               List<WaterQualityRecord> typicalRecords) {
        StringBuilder md = new StringBuilder();
        md.append("# ").append(year).append(" 年 ").append(month).append(" 月 水质监测月报\n\n");
        md.append("> 统计区间：").append(time(from)).append(" 至 ")
                .append(time(to)).append("（不含）\n\n");

        int totalCount = statistics.stream()
                .mapToInt(StationStatistics::getTotalCount).sum();
        int exceedCount = statistics.stream()
                .mapToInt(StationStatistics::getExceedCount).sum();
        double exceedRate = StationStatistics.calculateExceedRate(totalCount, exceedCount);

        // 1. 概况
        md.append("## 1. 监测概况\n\n");
        md.append("- 站点数：").append(statistics.size()).append('\n');
        md.append("- 监测记录：").append(totalCount).append(" 条\n");
        md.append("- 超标记录：").append(exceedCount).append(" 条\n");
        md.append("- 超标率：").append(percent(exceedRate)).append("\n\n");
        if (totalCount == 0) {
            md.append("> 本月无监测数据。\n\n");
        }

        // 2. 排名
        md.append("## 2. 站点排名\n\n");
        md.append("> ").append(ScoreRankingComparator.RULE_DESCRIPTION).append("\n\n");
        if (ranking.isEmpty()) {
            md.append("本月无有效评分数据。\n\n");
        } else {
            md.append("| 名次 | 站点编号 | 站点名称 | 综合评分 | 水质类别 | 参与评分数 | 并列 |\n");
            md.append("|---:|---|---|---:|---|---:|---|\n");
            for (RankingItem item : ranking) {
                md.append("| ").append(item.getRank())
                        .append(" | ").append(safe(item.getStationCode()))
                        .append(" | ").append(safe(item.getStationName()))
                        .append(" | ").append(score(item.getScore()))
                        .append(" | ").append(item.getCategory() == null
                                ? "" : item.getCategory().getDisplayName())
                        .append(" | ").append(item.getSampleCount())
                        .append(" | ").append(item.isTied() ? "是" : "否")
                        .append(" |\n");
            }
            md.append('\n');
        }

        // 3. 类别占比
        md.append("## 3. 水质类别占比\n\n");
        md.append("| 类别 | 记录数 | 占比 |\n");
        md.append("|---|---:|---:|\n");
        for (CategoryShare share : categoryShares) {
            md.append("| ").append(share.getCategory().getDisplayName())
                    .append(" | ").append(share.getCount())
                    .append(" | ").append(percent(share.getRatio()))
                    .append(" |\n");
        }
        md.append('\n');

        // 4. 超标因子
        md.append("## 4. 主要超标因子\n\n");
        md.append("| 指标 | 超标记录数 | 占超标记录 |\n");
        md.append("|---|---:|---:|\n");
        for (ExceedFactorStatistic factor : factorStatistics) {
            md.append("| ").append(factor.getIndicator().getDisplayName())
                    .append(" | ").append(factor.getCount())
                    .append(" | ").append(percent(factor.getRatio()))
                    .append(" |\n");
        }
        md.append('\n');

        // 5. 告警与处置
        md.append("## 5. 告警与处置\n\n");
        if (alerts.isEmpty()) {
            md.append("本月无告警。\n\n");
        } else {
            md.append("| 告警ID | 站点 | 触发时间 | 等级 | 状态 | 连续超标 | 处置结论 |\n");
            md.append("|---|---|---|---|---|---:|---|\n");
            for (AlertRecord alert : alerts) {
                DisposalRecord disposal = alert.getDisposal();
                md.append("| ").append(safe(alert.getAlertId()))
                        .append(" | ").append(safe(alert.getStationName()))
                        .append(" | ").append(time(alert.getTriggerTime()))
                        .append(" | ").append(alert.getLevel() == null
                                ? "" : alert.getLevel().getDisplayName())
                        .append(" | ").append(alert.getStatus() == null
                                ? "" : alert.getStatus().getDisplayName())
                        .append(" | ").append(alert.getConsecutiveCount())
                        .append(" | ").append(disposal == null
                                ? "" : safe(disposal.getConclusion()))
                        .append(" |\n");
            }
            md.append('\n');
        }

        // 6. 典型异常记录
        md.append("## 6. 典型异常记录（前 10 条超标）\n\n");
        if (typicalRecords.isEmpty()) {
            md.append("本月无超标记录。\n\n");
        } else {
            md.append("| 站点 | 采集时间 | 类别 | 超标因子 |\n");
            md.append("|---|---|---|---|\n");
            for (WaterQualityRecord record : typicalRecords) {
                md.append("| ").append(safe(resolveStationName(record.getStationCode())))
                        .append(" | ").append(time(record.getCollectTime()))
                        .append(" | ").append(record.getCategory() == null
                                ? "" : record.getCategory().getDisplayName())
                        .append(" | ").append(exceedFactors(record))
                        .append(" |\n");
            }
            md.append('\n');
        }

        md.append("---\n\n");
        md.append("> 本报告由系统自动生成，统计口径见《接口契约》§7.2。\n");
        return md.toString();
    }

    private String exceedFactors(WaterQualityRecord record) {
        if (record.getExceedItems().isEmpty()) {
            return "";
        }
        return record.getExceedItems().stream()
                .map(ExceedItem::getIndicator)
                .filter(Objects::nonNull)
                .map(indicator -> indicator.getDisplayName())
                .distinct()
                .collect(Collectors.joining("、"));
    }

    private String resolveStationName(String stationCode) {
        if (stationCode == null) {
            return "";
        }
        String name = stationNameResolver.apply(stationCode);
        return name == null || name.isBlank() ? stationCode : name;
    }

    private String safe(String value) {
        return value == null ? "" : value
                .replace("|", "\\|")
                .replace("\r", " ")
                .replace("\n", " ");
    }

    private String time(LocalDateTime value) {
        return value == null ? "" : StorageLayout.DATE_TIME_FORMATTER.format(value);
    }

    private String percent(double ratio) {
        return String.format(Locale.ROOT, "%.2f%%", ratio * 100.0);
    }

    private String score(Double value) {
        return value == null ? "无有效评分" : String.format(Locale.ROOT, "%.2f", value);
    }
}
