package com.watermonitor.presentation.statistics;

import com.watermonitor.common.model.CategoryShare;
import com.watermonitor.common.model.ExceedFactorStatistic;
import com.watermonitor.common.model.StationScore;
import com.watermonitor.common.model.StationStatistics;
import com.watermonitor.common.query.StatisticsQuery;

import java.util.List;

/**
 * 统计服务（成员 C，任务书功能 10）。
 *
 * <p><b>统计口径（冻结）：</b></p>
 * <ul>
 *     <li>监测次数：查询范围内全部记录条数；</li>
 *     <li>超标次数：{@code exceeded == TRUE} 的记录条数；</li>
 *     <li>超标率：超标次数 / 监测次数，0 条时为 0；</li>
 *     <li>指标均值/最大值：仅统计有值的记录；</li>
 *     <li>类别占比：分母为已判定（category 非空）的记录；</li>
 *     <li>超标因子占比：分母为超标记录条数，同一记录同一因子只计一次；</li>
 *     <li>综合评分：已判定记录的 score 平均值，无有效评分的站点为 null。</li>
 * </ul>
 *
 * @since 1.0
 */
public interface StatisticsService {

    List<StationStatistics> stationStatistics(StatisticsQuery query);

    List<CategoryShare> categoryShares(StatisticsQuery query);

    List<ExceedFactorStatistic> exceedFactorStatistics(StatisticsQuery query);

    /** 供 B3 的 {@code RankingService} 排序，C 不自行决定名次。 */
    List<StationScore> stationScores(StatisticsQuery query);
}
