package com.watermonitor.judge.standard;

import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.JudgeMethod;
import com.watermonitor.common.model.JudgeResult;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.judge.DefaultJudgeService;
import com.watermonitor.judge.JudgeService;

import java.util.Map;

/**
 * 【已废弃】早期占位的空壳实现，所有方法均返回 {@code null} / 空集合，不要使用。
 *
 * <p>真正的 {@link JudgeService} 实现是
 * {@link DefaultJudgeService}（com.watermonitor.judge.DefaultJudgeService）。
 * 本类保留仅为避免历史引用断裂，请勿实例化。</p>
 *
 * @deprecated 用 {@link DefaultJudgeService} 代替
 */
@Deprecated
public class JudgeServiceImpl implements JudgeService {
    @Override
    public JudgeResult judge(WaterQualityRecord record) {

        return null;
    }

    @Override
    public JudgeResult judge(WaterQualityRecord record, JudgeMethod method) {
        return null;
    }

    @Override
    public JudgeResult judge(WaterQualityRecord record, WaterQualityStandard standard, JudgeMethod method) {
        return null;
    }

    @Override
    public JudgeMethod getJudgeMethod() {
        return null;
    }

    @Override
    public void setJudgeMethod(JudgeMethod method) {

    }

    @Override
    public Map<Indicator, Double> getWeights() {
        return Map.of();
    }

    @Override
    public void setWeights(Map<Indicator, Double> weights) {

    }
}
