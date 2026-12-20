package com.watermonitor.alert.rank;

import com.watermonitor.common.model.StationScore;

import java.util.Comparator;

/**
 * 站点综合评分比较器（成员 B3，任务书功能 10）。
 *
 * <h2>它只做一件事</h2>
 * <p>把 {@link StationScore} 按“展示顺序”排好：评分高的在前，没评分的在后。
 * 它<b>不生成名次</b>，名次由 {@link RankingService} 生成。</p>
 *
 * <h2>排序规则（须在报告中说明）</h2>
 * <ol>
 *     <li>评分降序：{@code 92.5} 排在 {@code 80.0} 前；</li>
 *     <li>评分为 {@code null}（无有效数据）的站点排在最后；</li>
 *     <li>评分相同，样本数多者靠前（样本越多，平均分越可信）；</li>
 *     <li>仍相同，按站点编号升序，保证每次运行顺序稳定、可复现。</li>
 * </ol>
 *
 * <p><b>重要：</b>第 3、4 条只决定“同一分数的站点谁先展示”，
 * <b>不改变名次</b>。例如 A、B 都是 92.5 分，即使 B 因样本多排在 A 前，
 * 两人仍是并列第 1。名次只由 score 决定，见 {@link RankingService}。</p>
 *
 * <h2>示例</h2>
 * <pre>
 * 输入：A=92.5(5条), B=92.5(12条), C=80.0(3条), D=null(0条)
 * 排序：B, A, C, D
 * 名次：1, 1, 3, 4   （B/A 并列第 1，C 第 3，D 最后）
 * </pre>
 *
 * <h2>常见错误</h2>
 * <ul>
 *     <li>把“样本数”当成主排序键，导致低分多样本站点排到高分站点前面；</li>
 *     <li>忘记处理 {@code null} 分数，排序时抛 {@link NullPointerException}；</li>
 *     <li>在比较器里直接改 {@code StationScore} 的 rank 字段——比较器应无副作用。</li>
 * </ul>
 *
 * @since 1.0
 */
public final class ScoreRankingComparator implements Comparator<StationScore> {

    /** 无状态单例，可直接用于 {@code list.sort(ScoreRankingComparator.INSTANCE)}。 */
    public static final ScoreRankingComparator INSTANCE = new ScoreRankingComparator();

    /** 排序与并列规则说明（供界面、月报与接口统一展示，对应任务书功能 10）。 */
    public static final String RULE_DESCRIPTION =
            "排序规则：按综合评分降序排列，无有效评分的站点排最后；"
                    + "名次仅由评分决定，同分并列且后续名次跳号（1、2、2、4）；"
                    + "同分展示顺序按参与评分数降序、站点编号升序。";

    private ScoreRankingComparator() {
    }

    /**
     * 比较两个站点评分。
     *
     * @return 负数表示 {@code left} 应排在 {@code right} 前；0 表示展示顺序相同；
     *         正数表示 {@code left} 应排在后面
     */
    @Override
    public int compare(StationScore left, StationScore right) {
        // 同一对象 / null 元素：null 统一排最后，避免调用方 NPE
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

        // 无有效评分的站点排在有分站点之后
        if (leftScore == null && rightScore != null) {
            return 1;
        }
        if (leftScore != null && rightScore == null) {
            return -1;
        }
        if (leftScore != null) {
            // 降序：右值比左值大时返回正数，左值排后面
            int scoreCompare = Double.compare(rightScore, leftScore);
            if (scoreCompare != 0) {
                return scoreCompare;
            }
        }

        // 同分：样本多的先展示；仍相同按站点编号升序，保证稳定
        int sampleCompare = Integer.compare(right.getSampleCount(), left.getSampleCount());
        if (sampleCompare != 0) {
            return sampleCompare;
        }
        return Comparator.nullsLast(String::compareTo)
                .compare(left.getStationCode(), right.getStationCode());
    }
}
