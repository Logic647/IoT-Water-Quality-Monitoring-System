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
import java.util.List;

/**
 * 单因子判定策略实现（成员 B2）。
 *
 * <p><b>规则：</b></p>
 * <ol>
 *     <li>对每一项指标，从Ⅰ类到劣Ⅴ类逐级比对该类界限，找到"实测值首次落在界限内达标"的类别；
 *         若连最差的劣Ⅴ类都不达标，则该指标类别记为劣Ⅴ。</li>
 *     <li>取五项指标类别里<b>最差</b>的那个，作为整条记录的水质类别（单因子法"最差支配"）。</li>
 *     <li>记录类别劣于标准评价类别（默认Ⅲ类）即视为超标。</li>
 *     <li>超标因子 = 所有劣于评价类别的指标，逐项给出实测值、被突破的界限值、超出倍数。</li>
 *     <li>综合评分照常计算（供排名），但单因子法不拿它决定类别。</li>
 * </ol>
 *
 * <p>本实现为纯函数：不修改入参与标准配置，不产生副作用。</p>
 *
 * @since 1.0
 */
public class SingleFactorRule implements WaterJudgeRule {

    /** 综合评分权重：五项指标均等，各占 1/5。 */
    private static final double WEIGHT_PER_INDICATOR = 1.0 / Indicator.values().length;

    @Override
    public JudgeMethod method() {
        return JudgeMethod.SINGLE_FACTOR;   // 本策略对应"单因子"方式
    }

    @Override
    public JudgeResult judge(WaterQualityRecord record, WaterQualityStandard standard) {
        // 1) 找出五项指标中最差的水质类别（初始设为最好的Ⅰ类，逐项往下压）
        WaterQualityClass worstCategory = WaterQualityClass.I;
        for (Indicator indicator : Indicator.values()) {
            WaterQualityClass c = categoryOf(record.valueOf(indicator), indicator, standard);
            if (c.isWorseThan(worstCategory)) {   // 比当前最差还差 → 更新最差
                worstCategory = c;
            }
        }

        // 2) 评价类别：标准里配置的"是否超标"对照类别（默认Ⅲ类）
        WaterQualityClass evaluationClass = standard.getEvaluationClass();
        if (evaluationClass == null) {
            evaluationClass = WaterQualityClass.III;   // 兜底，防止标准未设置
        }

        // 3) 是否超标：记录类别劣于评价类别即超标
        boolean exceeded = worstCategory.isWorseThan(evaluationClass);

        // 4) 逐项收集"劣于评价类别"的超标因子明细
        List<ExceedItem> exceedItems = new ArrayList<>();
        for (Indicator indicator : Indicator.values()) {
            WaterQualityClass c = categoryOf(record.valueOf(indicator), indicator, standard);
            if (c.isWorseThan(evaluationClass)) {       // 该指标劣于评价类别，算超标因子
                double actual = record.valueOf(indicator);
                IndicatorLimit limit = standard.evaluationLimit(indicator); // 评价类别下该指标界限
                if (limit == null) {
                    continue;   // 评价类别下没配该指标界限，跳过（防御）
                }
                double limitValue = limit.violatedLimit(actual);        // 被突破那一侧的界限值
                if (Double.isNaN(limitValue)) {
                    limitValue = boundForDisplay(limit, actual);        // 未突破时取就近界限，仅为展示
                }
                double multiple = limit.exceedMultiple(actual);         // 超出倍数
                exceedItems.add(new ExceedItem(indicator, actual, limitValue, multiple, evaluationClass));
            }
        }

        // 5) 综合评分（0~100）：单因子法不用于定类别，但仍需填充供排名/统计
        double score = computeScore(record, standard);

        // 6) 组装判定结果（构造内部会记录 judgeTime）
        return new JudgeResult(
                record.getStationCode(),
                record.getCollectTime(),
                method(),
                worstCategory,
                exceeded,
                exceedItems,
                score,
                standard.getStandardName(),
                evaluationClass);
    }

    /**
     * 判断单个指标在给定标准下属于哪一水质类别。
     * 从Ⅰ类向劣Ⅴ类逐级检查，返回"首次达标"的类别；若全部不达标返回劣Ⅴ类。
     */
    private WaterQualityClass categoryOf(double value, Indicator indicator, WaterQualityStandard standard) {
        for (WaterQualityClass c : WaterQualityClass.values()) {   // 按Ⅰ→劣Ⅴ顺序枚举
            IndicatorLimit limit = standard.getLimit(c, indicator); // 该类下该指标界限
            if (limit == null) {
                continue;   // 该类没配该指标界限，跳过
            }
            if (!limit.isExceeded(value)) {   // 在该类界限内达标
                return c;                     // 返回首次达标的类别
            }
        }
        return WaterQualityClass.INFERIOR_V;  // 连最差类都不达标 → 劣Ⅴ类
    }

    /** 未突破界限时，取就近一侧的界限值仅用于展示（不会出现在超标列表里）。 */
    private double boundForDisplay(IndicatorLimit limit, double value) {
        Double upper = limit.getUpperBound();
        Double lower = limit.getLowerBound();
        if (upper != null && lower != null) {
            return Math.abs(value - lower) <= Math.abs(value - upper) ? lower : upper; // 取更近的一侧
        }
        if (upper != null) {
            return upper;
        }
        if (lower != null) {
            return lower;
        }
        return value;   // 理论上不会到这一步
    }

    /**
     * 计算综合评分（0~100，越高越好）。
     *
     * <p>算法：对每项指标，看它相对"评价类别界限"的达标程度——
     * 达标按 100 计，超标则按超出比例扣分（扣到最低 0），再按等权求和。</p>
     */
    private double computeScore(WaterQualityRecord record, WaterQualityStandard standard) {
        double sum = 0.0;
        int counted = 0;
        for (Indicator indicator : Indicator.values()) {
            IndicatorLimit limit = standard.evaluationLimit(indicator);   // 评价类别界限
            double value = record.valueOf(indicator);
            double part;
            if (limit == null) {
                part = 100.0;              // 没配界限 → 不扣分
            } else if (!limit.isExceeded(value)) {
                part = 100.0;              // 达标 → 满分
            } else {
                double multiple = limit.exceedMultiple(value);        // 超出倍数（≥0）
                part = Math.max(0.0, 100.0 - multiple * 100.0);       // 超出越多扣越多，最低 0
            }
            sum += part * WEIGHT_PER_INDICATOR;   // 等权累加
            counted++;
        }
        return counted == 0 ? 0.0 : sum;   // 返回加权总分
    }
}
