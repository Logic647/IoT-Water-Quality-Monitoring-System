package com.watermonitor.judge.rule;

import com.watermonitor.common.model.ExceedItem;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.JudgeResult;
import com.watermonitor.common.model.WaterQualityClass;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.judge.standard.WaterQualityStandard;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * B2 边界用例：单因子判定法（SingleFactorRule）。
 *
 * <p>覆盖：pH 上下边界、溶解氧临界、单因子超标、多因子超标、干净记录、类别最差支配。</p>
 */
class SingleFactorRuleTest {

    private final SingleFactorRule rule = new SingleFactorRule();

    @Test
    void cleanRecordIsClassOneAndNotExceeded() {
        WaterQualityRecord r = JudgeTestSupport.cleanRecord();   // pH7, DO9, 浊度1, 氨氮0.05, 水温20
        JudgeResult result = rule.judge(r, JudgeTestSupport.standard());

        assertEquals(WaterQualityClass.I, result.getCategory());
        assertFalse(result.isExceeded());
        assertTrue(result.getExceedItems().isEmpty());
        assertEquals(WaterQualityClass.III, result.getEvaluationClass());
    }

    @Test
    void phAtUpperBoundIsTreatedAsPassing() {
        // 评价类别 Ⅲ 的 pH 界限 6~9，等于 9 算达标
        WaterQualityRecord r = JudgeTestSupport.cleanRecord();
        r.setPh(9.0);
        JudgeResult result = rule.judge(r, JudgeTestSupport.standard());
        assertFalse(JudgeTestSupport.has(result, Indicator.PH));
        assertFalse(result.isExceeded());
    }

    @Test
    void phJustAboveUpperBoundIsExceeded() {
        WaterQualityRecord r = JudgeTestSupport.cleanRecord();
        r.setPh(9.5);
        JudgeResult result = rule.judge(r, JudgeTestSupport.standard());

        assertTrue(result.isExceeded());
        ExceedItem item = JudgeTestSupport.find(result, Indicator.PH);
        assertNotNull(item);
        assertEquals(9.0, item.getLimitValue(), 1e-9);     // 被突破的是上界
        assertEquals(9.5, item.getActualValue(), 1e-9);
        assertEquals((9.5 - 9.0) / 9.0, item.getExceedMultiple(), 1e-9);
    }

    @Test
    void phJustBelowLowerBoundIsExceeded() {
        WaterQualityRecord r = JudgeTestSupport.cleanRecord();
        r.setPh(5.0);
        JudgeResult result = rule.judge(r, JudgeTestSupport.standard());

        assertTrue(result.isExceeded());
        ExceedItem item = JudgeTestSupport.find(result, Indicator.PH);
        assertNotNull(item);
        assertEquals(6.0, item.getLimitValue(), 1e-9);     // 被突破的是下界
        assertEquals((6.0 - 5.0) / 6.0, item.getExceedMultiple(), 1e-9);
    }

    @Test
    void dissolvedOxygenAtBoundaryPasses() {
        // Ⅲ 类溶解氧下界 5.0，等于 5.0 算达标
        WaterQualityRecord r = JudgeTestSupport.cleanRecord();
        r.setDissolvedOxygen(5.0);
        JudgeResult result = rule.judge(r, JudgeTestSupport.standard());
        assertFalse(JudgeTestSupport.has(result, Indicator.DISSOLVED_OXYGEN));
    }

    @Test
    void dissolvedOxygenBelowBoundaryIsExceeded() {
        WaterQualityRecord r = JudgeTestSupport.cleanRecord();
        r.setDissolvedOxygen(4.0);
        JudgeResult result = rule.judge(r, JudgeTestSupport.standard());

        assertTrue(result.isExceeded());
        ExceedItem item = JudgeTestSupport.find(result, Indicator.DISSOLVED_OXYGEN);
        assertNotNull(item);
        assertEquals(5.0, item.getLimitValue(), 1e-9);     // 下界被突破
        assertEquals((5.0 - 4.0) / 5.0, item.getExceedMultiple(), 1e-9);
    }

    @Test
    void singleFactorExceededProducesOneExceedItem() {
        // 只把氨氮抬到 Ⅲ 类界限 1.0 以上
        WaterQualityRecord r = JudgeTestSupport.cleanRecord();
        r.setAmmoniaNitrogen(1.2);
        JudgeResult result = rule.judge(r, JudgeTestSupport.standard());

        assertTrue(result.isExceeded());
        assertEquals(1, result.getExceedItems().size());
        ExceedItem item = JudgeTestSupport.find(result, Indicator.AMMONIA_NITROGEN);
        assertNotNull(item);
        assertEquals(1.0, item.getLimitValue(), 1e-9);
        assertEquals(0.2, item.getExceedMultiple(), 1e-9);
        assertEquals(WaterQualityClass.III, item.getLimitClass());
    }

    @Test
    void multipleFactorsExceededAllReported() {
        WaterQualityRecord r = JudgeTestSupport.cleanRecord();
        r.setPh(10.0);                 // 上界超标
        r.setAmmoniaNitrogen(2.5);     // 上界超标
        r.setTurbidity(500.0);         // 上界超标
        JudgeResult result = rule.judge(r, JudgeTestSupport.standard());

        assertTrue(result.isExceeded());
        assertEquals(3, result.getExceedItems().size());
        assertTrue(JudgeTestSupport.has(result, Indicator.PH));
        assertTrue(JudgeTestSupport.has(result, Indicator.AMMONIA_NITROGEN));
        assertTrue(JudgeTestSupport.has(result, Indicator.TURBIDITY));
        assertFalse(JudgeTestSupport.has(result, Indicator.DISSOLVED_OXYGEN));
        assertFalse(JudgeTestSupport.has(result, Indicator.WATER_TEMPERATURE));
    }

    @Test
    void worstFactorDominatesTheCategory() {
        // pH 超出所有类别的 6~9 界限（pH 10）→ 没有类别达标 → 判 劣Ⅴ类
        WaterQualityRecord r = JudgeTestSupport.cleanRecord();
        r.setPh(10.0);
        JudgeResult result = rule.judge(r, JudgeTestSupport.standard());
        assertEquals(WaterQualityClass.INFERIOR_V, result.getCategory());
        assertTrue(result.isExceeded());
    }

    @Test
    void gradeBoundaryIsInclusive() {
        // 浊度 Ⅲ 类上界 30：==30 算达标(Ⅲ类)，>30 → Ⅳ 类
        WaterQualityRecord at = JudgeTestSupport.cleanRecord();
        at.setTurbidity(30.0);
        assertEquals(WaterQualityClass.III, rule.judge(at, JudgeTestSupport.standard()).getCategory());
        assertFalse(rule.judge(at, JudgeTestSupport.standard()).isExceeded());

        WaterQualityRecord over = JudgeTestSupport.cleanRecord();
        over.setTurbidity(30.1);
        JudgeResult r2 = rule.judge(over, JudgeTestSupport.standard());
        assertEquals(WaterQualityClass.IV, r2.getCategory());
        assertTrue(r2.isExceeded());
    }

    @Test
    void resultCarriesMethodScoreAndStandardName() {
        JudgeResult result = rule.judge(JudgeTestSupport.cleanRecord(), JudgeTestSupport.standard());
        assertEquals(com.watermonitor.common.model.JudgeMethod.SINGLE_FACTOR, result.getJudgeMethod());
        assertNotNull(result.getScore());
        assertTrue(result.getScore() >= 0.0 && result.getScore() <= 100.0);
        assertNotNull(result.getStandardName());
        assertNotNull(result.getJudgeTime());
    }

    @Test
    void judgeIsPureAndDoesNotMutateStandard() {
        WaterQualityStandard s = JudgeTestSupport.standard();
        double before = s.evaluationLimit(Indicator.PH).getUpperBound();
        rule.judge(JudgeTestSupport.cleanRecord(), s);
        assertEquals(before, s.evaluationLimit(Indicator.PH).getUpperBound(), 1e-9);
    }
}
