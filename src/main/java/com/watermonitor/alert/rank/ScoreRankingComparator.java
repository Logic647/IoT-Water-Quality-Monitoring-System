package com.watermonitor.alert.rank;

import com.watermonitor.common.model.StationScore;

import java.util.Comparator;

/**
 * 站点综合评分比较器（成员 B3，任务书功能 10）。
 *
 * <p><b>排序规则（须在报告中说明）：</b></p>
 * <ol>
 *     <li>综合评分降序，分高者靠前；</li>
 *     <li>评分为 {@code null}（无有效数据）的站点排在最后；</li>
 *     <li>评分相同，样本数多者靠前；</li>
 *     <li>仍相同，按站点编号升序，保证结果稳定可复现。</li>
 * </ol>
 *
 * @since 1.0
 */
public final class ScoreRankingComparator implements Comparator<StationScore> {

    public static final ScoreRankingComparator INSTANCE = new ScoreRankingComparator();

    private ScoreRankingComparator() {
    }

    @Override
    public int compare(StationScore left, StationScore right) {
        if (left == right) {
            return 0;
        }
        if (left == null) {
            return 1;
        }
        if (right == null) {
            return -1;
        }

        Double leftScore = left.getScore();
        Double rightScore = right.getScore();
        if (leftScore == null && rightScore != null) {
            return 1;
        }
        if (leftScore != null && rightScore == null) {
            return -1;
        }
        if (leftScore != null) {
            int scoreCompare = Double.compare(rightScore, leftScore);
            if (scoreCompare != 0) {
                return scoreCompare;
            }
        }

        int sampleCompare = Integer.compare(right.getSampleCount(), left.getSampleCount());
        if (sampleCompare != 0) {
            return sampleCompare;
        }
        return Comparator.nullsLast(String::compareTo)
                .compare(left.getStationCode(), right.getStationCode());
    }
}
