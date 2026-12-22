package com.watermonitor.judge.rule;

import com.watermonitor.common.model.ExceedItem;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.JudgeMethod;
import com.watermonitor.common.model.JudgeResult;
import com.watermonitor.common.model.WaterQualityClass;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.judge.standard.IndicatorLimit;
import com.watermonitor.judge.standard.WaterQualityStandard;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 综合评分判定策略实现（成员 B2）。
 *
 * <p><b>规则（对应任务书方案(5)）：</b>按界限归一化各指标得分 → 加权求和得到综合评分
 * → 再把评分<b>映射</b>回水质类别。它与单因子法的本质区别：类别由"综合分数"决定，
 * 而不是由"最差单项"决定。</p>
 *
 * <p><b>算法步骤：</b></p>
 * <ol>
 *     <li>对每项指标，以"评价类别（默认Ⅲ类）的界限"为基准，算出一个 0~100 的单项分：
 *         达标按达标程度给分（越接近合格线分越低），超标按超出倍数扣分（扣到最低 0）。</li>
 *     <li>各项单项分按权重（五项默认等权，各 1/5）加权求和 = 综合评分 score（0~100）。</li>
 *     <li>把 score 按固定分档映射回水质类别（见 {@link #scoreToClass(double)}）。</li>
 *     <li>记录类别劣于评价类别即视为超标；超标因子按"指标劣于评价类别"逐项生成，
 *         与单因子法口径一致。</li>
 * </ol>
 *
 * <p>本实现为纯函数：不修改入参与标准配置，不产生副作用。</p>
 *
 * @since 1.0
 */
public class WeightedScoreRule implements WaterJudgeRule {

    /** 默认综合评分权重：五项指标均等，各占 1/5。 */
    private static final double WEIGHT_PER_INDICATOR = 1.0 / Indicator.values().length;

    /**
     * 当前综合评分权重（键 = 指标）。默认等权；可由 {@link #setWeights} 替换，
     * 由 {@code DefaultJudgeService.setWeights} 转调（修复"权重设了没被用"的缺陷）。
     */
    private Map<Indicator, Double> weights = defaultWeights();

    /** 默认权重：五项等权。 */
    private static Map<Indicator, Double> defaultWeights() {
        Map<Indicator, Double> map = new EnumMap<>(Indicator.class);
        for (Indicator indicator : Indicator.values()) {
            map.put(indicator, WEIGHT_PER_INDICATOR);
        }
        return map;
    }

    /**
     * 设置综合评分权重（键为指标，值之和为 1）。
     * 校验：非空、五项齐全、每项非负、和接近 1。
     */
    public void setWeights(Map<Indicator, Double> weights) {
        if (weights == null) {
            throw new IllegalArgumentException("权重不能为 null");
        }
        Map<Indicator, Double> copy = new EnumMap<>(Indicator.class);
        double sum = 0.0;
        for (Indicator indicator : Indicator.values()) {
            Double w = weights.get(indicator);
            if (w == null) {
                throw new IllegalArgumentException("缺少指标权重：" + indicator);
            }
            if (w < 0) {
                throw new IllegalArgumentException("权重不能为负：" + indicator + "=" + w);
            }
            copy.put(indicator, w);
            sum += w;
        }
        if (Math.abs(sum - 1.0) > 1e-6) {
            throw new IllegalArgumentException("权重之和必须为 1，当前为 " + sum);
        }
        this.weights = copy;
    }

    /** 当前权重的只读拷贝。 */
    public Map<Indicator, Double> getWeights() {
        return new EnumMap<>(weights);
    }

    @Override
    public JudgeMethod method() {
        return JudgeMethod.WEIGHTED_SCORE;   // 本策略对应"综合评分"方式
    }

    @Override
    public JudgeResult judge(WaterQualityRecord record, WaterQualityStandard standard) {
        // 1) 评价类别：标准里配置的对照类别（默认Ⅲ类），用于判超标和算单项分
        WaterQualityClass evaluationClass = standard.getEvaluationClass();
        if (evaluationClass == null) {
            evaluationClass = WaterQualityClass.III;   // 兜底
        }

        // 2) 逐项算单项分，并按当前权重累加得到综合评分
        double sum = 0.0;
        double weightSum = 0.0;
        for (Indicator indicator : Indicator.values()) {
            double value = record.valueOf(indicator);
            IndicatorLimit limit = standard.evaluationLimit(indicator);   // 评价类别下该指标界限
            double part;
            if (limit == null) {
                part = 100.0;                       // 未配界限 → 不扣分，记满分
            } else if (!limit.isExceeded(value)) {
                part = 100.0;                       // 达标 → 满分
            } else {
                double multiple = limit.exceedMultiple(value);   // 超出倍数（≥0）
                part = Math.max(0.0, 100.0 - multiple * 100.0);  // 超出越多扣越多，最低 0
            }
            double w = weights.getOrDefault(indicator, WEIGHT_PER_INDICATOR);   // 当前权重
            sum += part * w;             // 按权重累加
            weightSum += w;
        }
        double score = weightSum == 0.0 ? 0.0 : sum;    // 综合评分（0~100）

        // 3) 综合评分 → 映射回水质类别（这是综合评分法与单因子法的核心区别）
        WaterQualityClass category = scoreToClass(score);

        // 4) 是否超标：映射出的类别劣于评价类别
        boolean exceeded = category.isWorseThan(evaluationClass);

        // 5) 超标因子：所有劣于评价类别的指标，逐项生成明细（与单因子法口径一致）
        List<ExceedItem> exceedItems = new ArrayList<>();
        for (Indicator indicator : Indicator.values()) {
            double value = record.valueOf(indicator);
            IndicatorLimit limit = standard.evaluationLimit(indicator);
            if (limit == null || !limit.isExceeded(value)) {
                continue;   // 没配界限或达标，不算超标因子
            }
            double limitValue = limit.violatedLimit(value);     // 被突破那一侧的界限值
            if (Double.isNaN(limitValue)) {
                continue;   // 理论上不会发生（isExceeded 为真必有突破侧）
            }
            double multiple = limit.exceedMultiple(value);      // 超出倍数
            exceedItems.add(new ExceedItem(indicator, value, limitValue, multiple, evaluationClass));
        }

        // 6) 组装判定结果
        return new JudgeResult(
                record.getStationCode(),
                record.getCollectTime(),
                method(),
                category,
                exceeded,
                exceedItems,
                score,
                standard.getStandardName(),
                evaluationClass);
    }

    /**
     * 把综合评分（0~100）映射为水质类别。
     *
     * <p>分档规则（越高越好，与ⅰ~劣Ⅴ对应），可在报告中说明：</p>
     * <ul>
     *     <li>score ≥ 90 → Ⅰ类；≥ 75 → Ⅱ类；≥ 60 → Ⅲ类；≥ 40 → Ⅳ类；≥ 20 → Ⅴ类；否则劣Ⅴ类</li>
     * </ul>
     * <p>说明：这里的阈值是该方式自身的"评分→类别"映射口径，与各指标的界限表相互独立；
     * 若要与真实标准严格对齐，可在报告或标准里补充说明该分档依据。</p>
     */
    private WaterQualityClass scoreToClass(double score) {
        if (score >= 90.0) {
            return WaterQualityClass.I;
        }
        if (score >= 75.0) {
            return WaterQualityClass.II;
        }
        if (score >= 60.0) {
            return WaterQualityClass.III;
        }
        if (score >= 40.0) {
            return WaterQualityClass.IV;
        }
        if (score >= 20.0) {
            return WaterQualityClass.V;
        }
        return WaterQualityClass.INFERIOR_V;
    }
}
