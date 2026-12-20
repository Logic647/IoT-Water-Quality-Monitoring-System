package com.watermonitor.alert.rank;

import com.watermonitor.common.model.RankingItem;
import com.watermonitor.common.model.StationScore;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * {@link RankingService} 的默认实现：竞赛排名（1、2、2、4）。
 *
 * <p>实现步骤：</p>
 * <ol>
 *     <li>复制集合并过滤 null，避免修改调用方数据；</li>
 *     <li>用 {@link ScoreRankingComparator#INSTANCE} 排序；</li>
 *     <li>遍历排序结果，分数与上一行相同则沿用上一名次并标记 tied；</li>
 *     <li>分数为 null 的站点按展示顺序连续给名次，tied=false。</li>
 * </ol>
 *
 * <p>名次只由 score 决定；样本数和站点编号只影响同分时的展示顺序。</p>
 */
public final class RankingServiceImpl implements RankingService {

    @Override
    public List<RankingItem> rank(Collection<StationScore> scores) {
        if (scores == null || scores.isEmpty()) {
            return List.of();
        }

        List<StationScore> sorted = new ArrayList<>();
        for (StationScore score : scores) {
            if (score != null) {
                sorted.add(score);
            }
        }
        sorted.sort(ScoreRankingComparator.INSTANCE);

        List<RankingItem> result = new ArrayList<>(sorted.size());
        int lastRank = 0;
        Double lastScore = null;

        for (int i = 0; i < sorted.size(); i++) {
            StationScore score = sorted.get(i);
            boolean sameAsPrev = score.getScore() != null
                    && lastScore != null
                    && Double.compare(score.getScore(), lastScore) == 0;
            int rank = sameAsPrev ? lastRank : i + 1;

            // 同分整组都标记 tied=true，避免并列第一行显示“否”、第二行显示“是”
            boolean sameAsNext = score.getScore() != null
                    && i + 1 < sorted.size()
                    && sorted.get(i + 1).getScore() != null
                    && Double.compare(score.getScore(), sorted.get(i + 1).getScore()) == 0;
            boolean tied = sameAsPrev || sameAsNext;

            result.add(new RankingItem(
                    rank,
                    score.getStationCode(),
                    score.getStationName(),
                    score.getScore(),
                    score.getCategory(),
                    score.getSampleCount(),
                    tied));

            lastRank = rank;
            lastScore = score.getScore();
        }
        return result;
    }
}
