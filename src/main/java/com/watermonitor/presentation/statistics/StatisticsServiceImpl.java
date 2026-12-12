package com.watermonitor.presentation.statistics;

import com.watermonitor.common.model.CategoryShare;
import com.watermonitor.common.model.ExceedFactorStatistic;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.IndicatorStatistic;
import com.watermonitor.common.model.StationScore;
import com.watermonitor.common.model.StationStatistics;
import com.watermonitor.common.model.WaterQualityClass;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.query.RecordQuery;
import com.watermonitor.common.query.StatisticsQuery;
import com.watermonitor.presentation.query.RecordQueryService;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * {@link StatisticsService} 的默认实现。
 *
 * <h2>实现方式</h2>
 * <p>先把 {@link StatisticsQuery} 转成 {@link RecordQuery}，复用 C 的查询服务拿到范围内记录，
 * 再在内存里分组聚合。这样“查询条件”和“统计条件”只有一套语义，不会出现
 * 查询页面能筛出来、统计页面漏数据的情况。</p>
 *
 * <h2>口径提醒</h2>
 * <ul>
 *     <li>监测次数 = 全部记录；超标次数 = {@code exceeded == TRUE}；</li>
 *     <li>类别占比分母 = {@code category != null} 的记录；</li>
 *     <li>超标因子分母 = 超标记录；同一记录同一因子只计一次；</li>
 *     <li>评分 = 非空 score 的平均；sampleCount = 非空 score 的条数。</li>
 * </ul>
 *
 * <p>详细算例见 {@link StatisticsService} 接口注释。</p>
 */
public final class StatisticsServiceImpl implements StatisticsService {

    private final RecordQueryService queryService;
    private final Function<String, String> stationNameResolver;

    public StatisticsServiceImpl(RecordQueryService queryService) {
        this(queryService, code -> code);
    }

    /**
     * @param queryService        记录查询服务
     * @param stationNameResolver 站点编号 → 名称；取不到用编号
     */
    public StatisticsServiceImpl(RecordQueryService queryService,
                                 Function<String, String> stationNameResolver) {
        this.queryService = Objects.requireNonNull(queryService, "queryService 不能为空");
        this.stationNameResolver = stationNameResolver == null ? code -> code : stationNameResolver;
    }

    @Override
    public List<StationStatistics> stationStatistics(StatisticsQuery query) {
        Map<String, List<WaterQualityRecord>> byStation = groupByStation(load(query));
        List<StationStatistics> result = new ArrayList<>(byStation.size());

        for (Map.Entry<String, List<WaterQualityRecord>> entry : byStation.entrySet()) {
            String stationCode = entry.getKey();
            List<WaterQualityRecord> stationRecords = entry.getValue();

            int totalCount = stationRecords.size();
            int exceedCount = (int) stationRecords.stream()
                    .filter(record -> Boolean.TRUE.equals(record.getExceeded()))
                    .count();

            StationStatistics statistics = new StationStatistics(
                    stationCode,
                    resolveStationName(stationCode),
                    totalCount,
                    exceedCount,
                    StationStatistics.calculateExceedRate(totalCount, exceedCount));

            Map<Indicator, IndicatorStatistic> indicatorStatistics =
                    new EnumMap<>(Indicator.class);
            for (Indicator indicator : Indicator.values()) {
                indicatorStatistics.put(indicator, calculateIndicator(stationRecords, indicator));
            }
            statistics.setIndicatorStatistics(indicatorStatistics);
            result.add(statistics);
        }
        return result;
    }

    @Override
    public List<CategoryShare> categoryShares(StatisticsQuery query) {
        List<WaterQualityRecord> judged = load(query).stream()
                .filter(record -> record.getCategory() != null)
                .toList();
        int total = judged.size();

        Map<WaterQualityClass, Long> counts = judged.stream()
                .collect(Collectors.groupingBy(
                        WaterQualityRecord::getCategory, Collectors.counting()));

        List<CategoryShare> result = new ArrayList<>(WaterQualityClass.values().length);
        for (WaterQualityClass category : WaterQualityClass.values()) {
            int count = counts.getOrDefault(category, 0L).intValue();
            double ratio = total == 0 ? 0.0 : (double) count / total;
            result.add(new CategoryShare(category, count, ratio));
        }
        return result;
    }

    @Override
    public List<ExceedFactorStatistic> exceedFactorStatistics(StatisticsQuery query) {
        List<WaterQualityRecord> exceeded = load(query).stream()
                .filter(record -> Boolean.TRUE.equals(record.getExceeded()))
                .toList();
        int total = exceeded.size();

        List<ExceedFactorStatistic> result = new ArrayList<>(Indicator.values().length);
        for (Indicator indicator : Indicator.values()) {
            int count = (int) exceeded.stream()
                    .filter(record -> containsIndicator(record, indicator))
                    .count();
            double ratio = total == 0 ? 0.0 : (double) count / total;
            result.add(new ExceedFactorStatistic(indicator, count, ratio));
        }
        return result;
    }

    @Override
    public List<StationScore> stationScores(StatisticsQuery query) {
        Map<String, List<WaterQualityRecord>> byStation = groupByStation(load(query));
        List<StationScore> result = new ArrayList<>(byStation.size());

        for (Map.Entry<String, List<WaterQualityRecord>> entry : byStation.entrySet()) {
            String stationCode = entry.getKey();
            List<WaterQualityRecord> stationRecords = entry.getValue();

            List<Double> scores = stationRecords.stream()
                    .map(WaterQualityRecord::getScore)
                    .filter(Objects::nonNull)
                    .toList();

            Double averageScore = scores.isEmpty()
                    ? null
                    : scores.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);

            WaterQualityClass latestCategory = stationRecords.stream()
                    .filter(record -> record.getCategory() != null)
                    .max(Comparator.comparing(WaterQualityRecord::getCollectTime,
                            Comparator.nullsFirst(LocalDateTime::compareTo)))
                    .map(WaterQualityRecord::getCategory)
                    .orElse(null);

            result.add(new StationScore(
                    stationCode,
                    resolveStationName(stationCode),
                    averageScore,
                    latestCategory,
                    scores.size()));
        }
        return result;
    }

    // ---------------------------------------------------------------------
    // 内部方法
    // ---------------------------------------------------------------------

    /** 把统计条件转成记录查询条件，复用同一套过滤语义。 */
    private List<WaterQualityRecord> load(StatisticsQuery query) {
        StatisticsQuery effective = query == null ? new StatisticsQuery() : query;
        RecordQuery recordQuery = new RecordQuery();
        recordQuery.setStationCode(effective.getStationCode());
        recordQuery.setFrom(effective.getFrom());
        recordQuery.setTo(effective.getTo());
        return queryService.query(recordQuery);
    }

    private Map<String, List<WaterQualityRecord>> groupByStation(
            List<WaterQualityRecord> records) {
        return records.stream().collect(Collectors.groupingBy(
                this::stationKey,
                TreeMap::new,
                Collectors.toList()));
    }

    private String stationKey(WaterQualityRecord record) {
        return record.getStationCode() == null ? "" : record.getStationCode();
    }

    private String resolveStationName(String stationCode) {
        String name = stationNameResolver.apply(stationCode);
        return name == null || name.isBlank() ? stationCode : name;
    }

    private IndicatorStatistic calculateIndicator(List<WaterQualityRecord> records,
                                                  Indicator indicator) {
        int count = records.size();
        if (count == 0) {
            return new IndicatorStatistic(indicator, 0.0, 0.0, 0.0, 0);
        }

        double sum = 0.0;
        double max = -Double.MAX_VALUE;
        double min = Double.MAX_VALUE;
        for (WaterQualityRecord record : records) {
            double value = record.valueOf(indicator);
            sum += value;
            max = Math.max(max, value);
            min = Math.min(min, value);
        }
        return new IndicatorStatistic(indicator, sum / count, max, min, count);
    }

    private boolean containsIndicator(WaterQualityRecord record, Indicator indicator) {
        return record.getExceedItems().stream()
                .anyMatch(item -> item.getIndicator() == indicator);
    }
}
