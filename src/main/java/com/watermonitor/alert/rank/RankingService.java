package com.watermonitor.alert.rank;

import com.watermonitor.common.model.RankingItem;
import com.watermonitor.common.model.StationScore;

import java.util.Collection;
import java.util.List;

/**
 * 站点排名服务（成员 B3，任务书功能 10）。
 *
 * <h2>输入与输出</h2>
 * <p>输入 C 的 {@code StatisticsService.stationScores(query)} 产出的
 * {@link StationScore} 列表；输出 {@link RankingItem} 列表。C 只负责算分，
 * 名次规则由 B3 负责，这样报告里“排名算法”归属清晰。</p>
 *
 * <h2>名次规则：竞赛排名</h2>
 * <p>只按 {@code score} 决定名次：分数相同即并列，后续名次跳号。</p>
 * <pre>
 * 分数： 95, 90, 90, 80, null
 * 名次：  1,  2,  2,  4,  5
 * </pre>
 * <p>{@link ScoreRankingComparator} 里的“样本数、站点编号”只用于同分站点的
 * 展示顺序，<b>不影响名次</b>。评分为 {@code null} 的站点排在最后，
 * 按展示顺序依次给名次，{@code tied = false}，界面可显示“无有效评分”。</p>
 *
 * <h2>推荐实现</h2>
 * <pre>{@code
 * List<StationScore> sorted = new ArrayList<>(scores);
 * sorted.removeIf(Objects::isNull);
 * sorted.sort(ScoreRankingComparator.INSTANCE);
 *
 * List<RankingItem> result = new ArrayList<>();
 * int lastRank = 0;
 * Double lastScore = null;
 *
 * for (int i = 0; i < sorted.size(); i++) {
 *     StationScore score = sorted.get(i);
 *     boolean tied = score.getScore() != null
 *             && lastScore != null
 *             && Double.compare(score.getScore(), lastScore) == 0;
 *     int rank = tied ? lastRank : i + 1;
 *     result.add(new RankingItem(rank, score.getStationCode(), score.getStationName(),
 *             score.getScore(), score.getCategory(), score.getSampleCount(), tied));
 *     lastRank = rank;
 *     lastScore = score.getScore();
 * }
 * return result;
 * }</pre>
 *
 * <h2>边界情况</h2>
 * <ul>
 *     <li>{@code scores == null} 或空集合：返回空列表，不抛异常；</li>
 *     <li>集合里有 {@code null} 元素：跳过，不要让比较器抛 NPE；</li>
 *     <li>全部站点都没有评分：按样本数/站点编号展示，名次连续，不标记并列；</li>
 *     <li>不要修改传入集合；内部先复制再排序。</li>
 * </ul>
 *
 * @since 1.0
 */
public interface RankingService {

    /**
     * 生成站点排名。
     *
     * @param scores C 统计出的站点评分；可为空集合
     * @return 排名结果，按展示顺序排列；无数据时返回空列表
     */
    List<RankingItem> rank(Collection<StationScore> scores);
}
