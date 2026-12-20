package com.watermonitor.judge.standard;

import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.WaterBodyType;
import com.watermonitor.common.model.WaterQualityClass;

import java.util.EnumMap;
import java.util.Map;

/**
 * 一套水体类型对应的水质标准（成员 B2）。
 *
 * <p>结构：水体类型 → 每个类别（Ⅰ–劣Ⅴ）→ 每项指标的界限。
 * {@code evaluationClass} 是“是否超标”的对照类别，默认 Ⅲ类；饮用水源地等可按标准调整。</p>
 *
 * <p>标准只影响之后到达的数据；历史记录保留触发时的判定快照，不因配置修改而重算。</p>
 *
 * @since 1.0
 */
public class WaterQualityStandard {

    private WaterBodyType waterBodyType;
    private String standardName;

    /** 超标评价类别，默认 Ⅲ类。 */
    private WaterQualityClass evaluationClass = WaterQualityClass.III;

    private Map<WaterQualityClass, Map<Indicator, IndicatorLimit>> classLimits =
            new EnumMap<>(WaterQualityClass.class);

    public WaterQualityStandard() {
    }

    public WaterQualityStandard(WaterBodyType waterBodyType, String standardName) {
        this.waterBodyType = waterBodyType;
        this.standardName = standardName;
    }

    /** 取某类别下某指标的界限；未配置返回 {@code null}。 */
    public IndicatorLimit getLimit(WaterQualityClass waterQualityClass, Indicator indicator) {
        Map<Indicator, IndicatorLimit> limits = classLimits.get(waterQualityClass);
        return limits == null ? null : limits.get(indicator);
    }

    public void setLimit(WaterQualityClass waterQualityClass, Indicator indicator,
                         IndicatorLimit limit) {
        classLimits.computeIfAbsent(waterQualityClass, key -> new EnumMap<>(Indicator.class))
                .put(indicator, limit);
    }

    /** 取某类别全部指标界限；不会返回 {@code null}。 */
    public Map<Indicator, IndicatorLimit> limitsOf(WaterQualityClass waterQualityClass) {
        return classLimits.computeIfAbsent(waterQualityClass,
                key -> new EnumMap<>(Indicator.class));
    }

    /** 评价类别下某指标的界限，用于计算超标因子。 */
    public IndicatorLimit evaluationLimit(Indicator indicator) {
        return getLimit(evaluationClass, indicator);
    }

    public WaterBodyType getWaterBodyType() {
        return waterBodyType;
    }

    public void setWaterBodyType(WaterBodyType waterBodyType) {
        this.waterBodyType = waterBodyType;
    }

    public String getStandardName() {
        return standardName;
    }

    public void setStandardName(String standardName) {
        this.standardName = standardName;
    }

    public WaterQualityClass getEvaluationClass() {
        return evaluationClass;
    }

    public void setEvaluationClass(WaterQualityClass evaluationClass) {
        this.evaluationClass = evaluationClass;
    }

    public Map<WaterQualityClass, Map<Indicator, IndicatorLimit>> getClassLimits() {
        return classLimits;
    }

    public void setClassLimits(Map<WaterQualityClass, Map<Indicator, IndicatorLimit>> classLimits) {
        Map<WaterQualityClass, Map<Indicator, IndicatorLimit>> copy =
                new EnumMap<>(WaterQualityClass.class);
        if (classLimits != null) {
            classLimits.forEach((waterQualityClass, limits) -> {
                if (waterQualityClass == null) {
                    return;
                }
                EnumMap<Indicator, IndicatorLimit> limitCopy = new EnumMap<>(Indicator.class);
                if (limits != null) {
                    limitCopy.putAll(limits);
                }
                copy.put(waterQualityClass, limitCopy);
            });
        }
        this.classLimits = copy;
    }
}
