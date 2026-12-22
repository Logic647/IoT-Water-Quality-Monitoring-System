package com.watermonitor.judge.standard;

import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.JudgeMethod;
import com.watermonitor.common.model.JudgeResult;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.judge.JudgeService;

import java.util.Map;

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
