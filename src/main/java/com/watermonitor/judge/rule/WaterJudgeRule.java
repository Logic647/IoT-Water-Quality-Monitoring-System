package com.watermonitor.judge.rule;

import com.watermonitor.common.model.JudgeMethod;
import com.watermonitor.common.model.JudgeResult;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.judge.standard.WaterQualityStandard;

/**
 * 水质判定策略（成员 B2，策略模式）。
 *
 * <p>两种实现：</p>
 * <ul>
 *     <li>{@code SingleFactorRule}：取所有指标中最差类别作为记录类别，超标因子为
 *         劣于评价类别的全部指标；</li>
 *     <li>{@code WeightedScoreRule}：按界限归一化各指标得分，加权求和后映射类别，
 *         同样输出超标因子列表。</li>
 * </ul>
 *
 * <p>实现必须是纯函数式：输入记录 + 标准，输出结论，不修改标准配置、不产生副作用。
 * 两种实现都必须填充 {@code JudgeResult.score}（综合评分供排名使用）；
 * 单因子实现可复用综合评分的归一化与加权逻辑，只是不用分数决定类别。</p>
 *
 * @since 1.0
 */
public interface WaterJudgeRule {

    JudgeMethod method();

    /**
     * 判定一条记录。
     *
     * @param record   已通过解析校验的记录
     * @param standard 该站点水体类型对应的标准
     * @return 判定结论；不得返回 {@code null}
     */
    JudgeResult judge(WaterQualityRecord record, WaterQualityStandard standard);
}
