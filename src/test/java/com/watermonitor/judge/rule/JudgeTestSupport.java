package com.watermonitor.judge.rule;

import com.watermonitor.common.model.DataSource;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.JudgeMethod;
import com.watermonitor.common.model.JudgeResult;
import com.watermonitor.common.model.WaterQualityClass;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.judge.standard.DefaultStandards;
import com.watermonitor.judge.standard.IndicatorLimit;
import com.watermonitor.judge.standard.WaterQualityStandard;

import java.time.LocalDateTime;

/**
 * B2 判定测试的小工具：构造记录、构造标准（默认取 DefaultStandards）。
 */
public final class JudgeTestSupport {

    private JudgeTestSupport() {
    }

    /** 用"其余指标都在 Ⅰ类 内"的基线值构造一条记录，只改指定的指标。 */
    public static WaterQualityRecord record(double ph, double doVal, double turbidity,
                                     double ammonia, double temp) {
        return new WaterQualityRecord("S001", "D001",
                LocalDateTime.of(2026, 1, 1, 10, 0, 0), DataSource.DEVICE,
                ph, doVal, turbidity, ammonia, temp);
    }

    /** 一条"很干净"的 Ⅰ类 记录：所有指标都远在 Ⅰ类 界限内。 */
    public static WaterQualityRecord cleanRecord() {
        // pH 7, 溶解氧 9（>7.5）, 浊度 1（<5）, 氨氮 0.05（<0.15）, 水温 20
        return record(7.0, 9.0, 1.0, 0.05, 20.0);
    }

    /** 默认河道标准（评价类别 Ⅲ类）。 */
    public static WaterQualityStandard standard() {
        return DefaultStandards.forBodyType(com.watermonitor.common.model.WaterBodyType.RIVER);
    }

    /** 该指标在标准评价类别(Ⅲ)下的界限。 */
    public static IndicatorLimit evaluationLimit(WaterQualityStandard s, Indicator i) {
        return s.evaluationLimit(i);
    }

    /** 用指定指标在评价类别下的界限，返回"刚好超标一点点"的值（上界指标）。 */
    public static double justOverUpper(WaterQualityStandard s, Indicator i) {
        return s.evaluationLimit(i).getUpperBound() * 1.01;
    }

    /** 用指定指标在评价类别下的界限，返回"刚好达标"的值（上界指标）。 */
    public static double atUpper(WaterQualityStandard s, Indicator i) {
        return s.evaluationLimit(i).getUpperBound();
    }

    /** 找结果里某指标的超标项；没有返回 null。 */
    public static com.watermonitor.common.model.ExceedItem find(JudgeResult r, Indicator i) {
        return r.getExceedItems().stream().filter(e -> e.getIndicator() == i).findFirst().orElse(null);
    }

    /** 是否包含某指标。 */
    public static boolean has(JudgeResult r, Indicator i) {
        return find(r, i) != null;
    }

    /** 断言辅助：判定方式。 */
    public static JudgeMethod single() {
        return JudgeMethod.SINGLE_FACTOR;
    }

    /** 断言辅助：综合评分。 */
    public static JudgeMethod weighted() {
        return JudgeMethod.WEIGHTED_SCORE;
    }

    /** 断言辅助：类别。 */
    public static WaterQualityClass cls() {
        return WaterQualityClass.III;
    }
}
