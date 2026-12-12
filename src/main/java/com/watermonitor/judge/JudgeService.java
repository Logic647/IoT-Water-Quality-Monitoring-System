package com.watermonitor.judge;

import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.JudgeMethod;
import com.watermonitor.common.model.JudgeResult;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.judge.standard.WaterQualityStandard;

import java.util.Map;

/**
 * 判定服务（成员 B2 对外唯一入口）。
 *
 * <p>负责：按站点水体类型选择标准 → 按当前判定方式选择策略 → 返回
 * {@link JudgeResult}。判定方式可切换，界面必须显示当前方式（任务书功能 7）。</p>
 *
 * @since 1.0
 */
public interface JudgeService {

    /**
     * 用当前判定方式判定。实现需通过 B1 档案取得站点水体类型，再取对应标准。
     *
     * @throws com.watermonitor.common.exception.StationNotFoundException 站点不存在
     * @throws com.watermonitor.common.exception.StandardNotConfiguredException 标准未配置
     */
    JudgeResult judge(WaterQualityRecord record);

    /** 临时指定判定方式，用于“同一批数据两种方式对比”的测试用例。 */
    JudgeResult judge(WaterQualityRecord record, JudgeMethod method);

    /** 完全指定标准与方式，纯函数式入口，便于单元测试。 */
    JudgeResult judge(WaterQualityRecord record, WaterQualityStandard standard, JudgeMethod method);

    JudgeMethod getJudgeMethod();

    /**
     * 切换判定方式，仅对之后到达的数据生效；历史记录结论保持不变。
     */
    void setJudgeMethod(JudgeMethod method);

    /** 综合评分权重，键为指标，值之和应为 1；两种判定方式下都用于计算排名分。 */
    Map<Indicator, Double> getWeights();

    void setWeights(Map<Indicator, Double> weights);
}
