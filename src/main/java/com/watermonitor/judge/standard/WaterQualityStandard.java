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

    private WaterBodyType waterBodyType;            // 水体类型（河道/湖泊/水库/饮用水源地）
    private String standardName;                    // 标准名称

    /** 超标评价类别，默认 Ⅲ类。 */
    private WaterQualityClass evaluationClass = WaterQualityClass.III;

    // 两层 Map：先按水质类别，再按指标，找到对应的界限对象
    private Map<WaterQualityClass, Map<Indicator, IndicatorLimit>> classLimits =
            new EnumMap<>(WaterQualityClass.class);

    /** 无参构造：供反序列化用。 */
    public WaterQualityStandard() {
    }

    /** 构造：指定水体类型和标准名称。 */
    public WaterQualityStandard(WaterBodyType waterBodyType, String standardName) {
        this.waterBodyType = waterBodyType;   // 水体类型
        this.standardName = standardName;     // 标准名称
    }

    /** 取某类别下某指标的界限；未配置返回 {@code null}。 */
    public IndicatorLimit getLimit(WaterQualityClass waterQualityClass, Indicator indicator) {
        Map<Indicator, IndicatorLimit> limits = classLimits.get(waterQualityClass); // 先取该类别的指标表
        return limits == null ? null : limits.get(indicator);                       // 再取该指标，没有返回 null
    }

    /** 设置某类别下某指标的界限（该类别不存在会自动创建）。 */
    public void setLimit(WaterQualityClass waterQualityClass, Indicator indicator,
                         IndicatorLimit limit) {
        classLimits.computeIfAbsent(waterQualityClass, key -> new EnumMap<>(Indicator.class)) // 无则新建该类别表
                .put(indicator, limit);                                                      // 存入该指标的界限
    }

    /** 取某类别全部指标界限；不会返回 {@code null}。 */
    public Map<Indicator, IndicatorLimit> limitsOf(WaterQualityClass waterQualityClass) {
        return classLimits.computeIfAbsent(waterQualityClass,
                key -> new EnumMap<>(Indicator.class)); // 没有就建空表返回，保证不为 null
    }

    /** 评价类别下某指标的界限，用于计算超标因子。 */
    public IndicatorLimit evaluationLimit(Indicator indicator) {
        return getLimit(evaluationClass, indicator); // 用"评价类别"去查该指标界限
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
        if (classLimits == null) {                                  // 传空 → 用空表，避免后续空指针
            this.classLimits = new EnumMap<>(WaterQualityClass.class);
            return;
        }
        // 深拷贝一份，避免外部修改影响内部（防御性拷贝）
        Map<WaterQualityClass, Map<Indicator, IndicatorLimit>> copy =
                new EnumMap<>(WaterQualityClass.class);
        classLimits.forEach((waterQualityClass, limits) ->
                copy.put(waterQualityClass, limits == null
                        ? new EnumMap<>(Indicator.class)          // 某类别界限为空 → 建空表
                        : new EnumMap<>(limits)));                // 否则拷贝一份
        this.classLimits = copy;
    }
}
