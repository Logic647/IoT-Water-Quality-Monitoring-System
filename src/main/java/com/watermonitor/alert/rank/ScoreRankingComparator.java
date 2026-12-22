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

    // 单例：全程序共用一个比较器实例，省内存
    public static final ScoreRankingComparator INSTANCE = new ScoreRankingComparator();

    /** 私有构造：禁止外部 new，只能通过 INSTANCE 使用。 */
    private ScoreRankingComparator() {
    }

    /**
     * 比较两个站点评分，返回负数表示 left 排前面，正数表示 left 排后面，0 表示并列。
     * 规则：评分高的靠前 → 无评分(null)最后 → 样本多的靠前 → 站点编号升序。
     */
    @Override
    public int compare(StationScore left, StationScore right) {
        if (left == right) {        // 同一个对象 → 相等
            return 0;
        }
        if (left == null) {         // left 为空 → 排后面
            return 1;
        }
        if (right == null) {        // right 为空 → left 排前面
            return -1;
        }

        Double leftScore = left.getScore();    // 左站点评分
        Double rightScore = right.getScore();  // 右站点评分
        if (leftScore == null && rightScore != null) { // 左无评分 → 左排后
            return 1;
        }
        if (leftScore != null && rightScore == null) { // 右无评分 → 左排前
            return -1;
        }
        if (leftScore != null) {                            // 两边都有评分
            int scoreCompare = Double.compare(rightScore, leftScore); // 注意参数顺序=降序
            if (scoreCompare != 0) {
                return scoreCompare;                        // 分不同 → 按分数定序
            }
        }

        int sampleCompare = Integer.compare(right.getSampleCount(), left.getSampleCount()); // 样本多者靠前
        if (sampleCompare != 0) {
            return sampleCompare;
        }
        // 仍相同 → 按站点编号升序（null 排最后），保证排序稳定可复现
        return Comparator.nullsLast(String::compareTo)
                .compare(left.getStationCode(), right.getStationCode());
    }
}
