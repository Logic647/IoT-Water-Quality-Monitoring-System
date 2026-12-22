package com.watermonitor.judge.rule;

import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.JudgeResult;
import com.watermonitor.common.model.WaterQualityClass;
import com.watermonitor.common.model.WaterQualityRecord;

import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * B2 边界用例：综合评分判定法（WeightedScoreRule）。
 *
 * <p>覆盖：干净记录满分、分档映射、权重生效、权重校验、与单因子法的结论差异。</p>
 */
class WeightedScoreRuleTest {

    private final WeightedScoreRule rule = new WeightedScoreRule();

    @Test
    void cleanRecordScoresHundredAndIsClassOne() {
        JudgeResult result = rule.judge(JudgeTestSupport.cleanRecord(), JudgeTestSupport.standard());
        assertEquals(100.0, result.getScore(), 1e-9);
        assertEquals(WaterQualityClass.I, result.getCategory());
        assertFalse(result.isExceeded());
    }

    @Test
    void scoreFallsWhenOverLimit() {
        WaterQualityRecord r = JudgeTestSupport.cleanRecord();
        r.setAmmoniaNitrogen(1.5);   // Ⅲ类上界 1.0 → 超出 0.5 倍 → 该项 50 分
        JudgeResult result = rule.judge(r, JudgeTestSupport.standard());
        // 权重等权 1/5：100*4/5 + 50*1/5 = 90 → Ⅰ类
        assertEquals(90.0, result.getScore(), 1e-9);
        assertFalse(result.isExceeded());
    }

    @Test
    void scoreMapsToCategory() {
        // pH12 / DO0 / 浊度1000 / 氨氮50 / 水温20 → score 33.33 → 20≤s<40 → Ⅴ类
        WaterQualityRecord r = JudgeTestSupport.cleanRecord();
        r.setPh(12.0);
        r.setDissolvedOxygen(0.0);
        r.setTurbidity(1000.0);
        r.setAmmoniaNitrogen(50.0);
        JudgeResult result = rule.judge(r, JudgeTestSupport.standard());
        assertEquals(33.3333333, result.getScore(), 1e-4);
        assertEquals(WaterQualityClass.V, result.getCategory());
        assertTrue(result.isExceeded());
    }

    @Test
    void scoreZeroOrBelowTwentyIsInferiorClass() {
        // 把水温也拉到超标 + 其它都爆表 → score < 20 → 劣Ⅴ
        WaterQualityRecord r = JudgeTestSupport.cleanRecord();
        r.setPh(12.0);
        r.setDissolvedOxygen(0.0);
        r.setTurbidity(100000.0);
        r.setAmmoniaNitrogen(100.0);
        r.setWaterTemperature(200.0);   // 温度界限 60 → multiple 2.33 → 该项 0 分
        JudgeResult result = rule.judge(r, JudgeTestSupport.standard());
        assertTrue(result.getScore() < 20.0, "score was " + result.getScore());
        assertEquals(WaterQualityClass.INFERIOR_V, result.getCategory());
        assertTrue(result.isExceeded());
    }

    @Test
    void weightsAffectScore() {
        WaterQualityRecord r = JudgeTestSupport.cleanRecord();
        r.setAmmoniaNitrogen(1.5);   // 该项 50 分

        Map<Indicator, Double> w = new EnumMap<>(Indicator.class);
        w.put(Indicator.PH, 0.0);
        w.put(Indicator.DISSOLVED_OXYGEN, 0.0);
        w.put(Indicator.TURBIDITY, 0.0);
        w.put(Indicator.AMMONIA_NITROGEN, 1.0);   // 全给氨氮
        w.put(Indicator.WATER_TEMPERATURE, 0.0);

        WeightedScoreRule weighted = new WeightedScoreRule();
        weighted.setWeights(w);
        JudgeResult result = weighted.judge(r, JudgeTestSupport.standard());
        assertEquals(50.0, result.getScore(), 1e-9);   // 只有氨氮计分
    }

    @Test
    void weightsMustSumToOne() {
        WeightedScoreRule r = new WeightedScoreRule();
        Map<Indicator, Double> bad = new EnumMap<>(Indicator.class);
        for (Indicator i : Indicator.values()) {
            bad.put(i, 1.0);   // 和为 5
        }
        assertThrows(IllegalArgumentException.class, () -> r.setWeights(bad));
    }

    @Test
    void weightsMustCoverAllIndicators() {
        WeightedScoreRule r = new WeightedScoreRule();
        Map<Indicator, Double> partial = new EnumMap<>(Indicator.class);
        partial.put(Indicator.PH, 1.0);
        assertThrows(IllegalArgumentException.class, () -> r.setWeights(partial));
    }

    @Test
    void defaultWeightsAreEqual() {
        Map<Indicator, Double> w = new WeightedScoreRule().getWeights();
        for (Indicator i : Indicator.values()) {
            assertEquals(1.0 / Indicator.values().length, w.get(i), 1e-9);
        }
    }

    @Test
    void weightedAndSingleFactorCanDiffer() {
        // 单因子：最差类别 → 超标；综合评分：加权后可能仍达标
        WaterQualityRecord r = JudgeTestSupport.cleanRecord();
        r.setAmmoniaNitrogen(1.5);   // 单因子 → Ⅳ类，超标

        JudgeResult single = new SingleFactorRule().judge(r, JudgeTestSupport.standard());
        JudgeResult weighted = rule.judge(r, JudgeTestSupport.standard());

        assertTrue(single.isExceeded());
        assertFalse(weighted.isExceeded());   // 综合评分 90 → Ⅰ类，不超标
    }
}
