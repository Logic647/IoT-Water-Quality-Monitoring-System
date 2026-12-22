package com.watermonitor.judge.standard;

import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.WaterBodyType;
import com.watermonitor.common.model.WaterQualityClass;

import java.util.ArrayList;
import java.util.List;

/**
 * 默认标准配置表（成员 B2，任务书功能 7「标准配置模块」）。
 *
 * <p>为四种水体类型各提供一套 Ⅰ类–劣Ⅴ类 的五项指标界限，供
 * {@link InMemoryStandardConfigService} 做初始装载（「静态配置表」）。</p>
 *
 * <p><b>数值依据</b>：按《地表水环境质量标准》GB 3838-2002 的常用限值整理：
 * pH 6–9（全部类别同值）、溶解氧（只判下界：Ⅰ类≥7.5 … Ⅴ类≥2.0）、
 * 氨氮（Ⅰ类≤0.15 … Ⅴ类≤2.0）、浊度（近似值，仅作教学用）、水温（不设污染界限）。
 * 所有类别界限均配齐，满足 {@code InMemoryStandardConfigService.validate}；
 * pH 有上下界、溶解氧有下界、其余（浊度/氨氮/水温）有上界。</p>
 *
 * <p>边界值约定：判断用闭区间语义，{@code value == 界限} 算达标（见 {@link IndicatorLimit#isExceeded}）。</p>
 *
 * @since 1.0
 */
public final class DefaultStandards {

    /** 工具类：禁止实例化。 */
    private DefaultStandards() {
    }

    /** 返回一套指定水体类型的默认标准（新建对象，可安全修改后再交给服务保存）。 */
    public static WaterQualityStandard forBodyType(WaterBodyType type) {
        if (type == null) {
            throw new IllegalArgumentException("水体类型不能为 null");
        }
        WaterQualityStandard standard = new WaterQualityStandard(type,
                type.getDisplayName() + "水质标准（默认）");
        standard.setEvaluationClass(WaterQualityClass.III);
        applyGb3838(standard);
        return standard;
    }

    /** 返回全部四种水体类型的默认标准。 */
    public static List<WaterQualityStandard> all() {
        List<WaterQualityStandard> list = new ArrayList<>();
        for (WaterBodyType type : WaterBodyType.values()) {
            list.add(forBodyType(type));
        }
        return list;
    }

    /** 把一套 GB 3838-2002 的常用限值写入标准。 */
    private static void applyGb3838(WaterQualityStandard s) {
        // pH：所有类别 6–9（上下界都有）
        for (WaterQualityClass c : WaterQualityClass.values()) {
            s.setLimit(c, Indicator.PH, IndicatorLimit.range(6.0, 9.0));
        }
        // 溶解氧：只判下界（mg/L）
        s.setLimit(WaterQualityClass.I, Indicator.DISSOLVED_OXYGEN, IndicatorLimit.lower(7.5));
        s.setLimit(WaterQualityClass.II, Indicator.DISSOLVED_OXYGEN, IndicatorLimit.lower(6.0));
        s.setLimit(WaterQualityClass.III, Indicator.DISSOLVED_OXYGEN, IndicatorLimit.lower(5.0));
        s.setLimit(WaterQualityClass.IV, Indicator.DISSOLVED_OXYGEN, IndicatorLimit.lower(3.0));
        s.setLimit(WaterQualityClass.V, Indicator.DISSOLVED_OXYGEN, IndicatorLimit.lower(2.0));
        s.setLimit(WaterQualityClass.INFERIOR_V, Indicator.DISSOLVED_OXYGEN, IndicatorLimit.lower(0.0));
        // 氨氮：只判上界（mg/L）
        s.setLimit(WaterQualityClass.I, Indicator.AMMONIA_NITROGEN, IndicatorLimit.upper(0.15));
        s.setLimit(WaterQualityClass.II, Indicator.AMMONIA_NITROGEN, IndicatorLimit.upper(0.5));
        s.setLimit(WaterQualityClass.III, Indicator.AMMONIA_NITROGEN, IndicatorLimit.upper(1.0));
        s.setLimit(WaterQualityClass.IV, Indicator.AMMONIA_NITROGEN, IndicatorLimit.upper(1.5));
        s.setLimit(WaterQualityClass.V, Indicator.AMMONIA_NITROGEN, IndicatorLimit.upper(2.0));
        s.setLimit(WaterQualityClass.INFERIOR_V, Indicator.AMMONIA_NITROGEN, IndicatorLimit.upper(50.0));
        // 浊度：教学近似值，只判上界（NTU）
        s.setLimit(WaterQualityClass.I, Indicator.TURBIDITY, IndicatorLimit.upper(5.0));
        s.setLimit(WaterQualityClass.II, Indicator.TURBIDITY, IndicatorLimit.upper(15.0));
        s.setLimit(WaterQualityClass.III, Indicator.TURBIDITY, IndicatorLimit.upper(30.0));
        s.setLimit(WaterQualityClass.IV, Indicator.TURBIDITY, IndicatorLimit.upper(100.0));
        s.setLimit(WaterQualityClass.V, Indicator.TURBIDITY, IndicatorLimit.upper(500.0));
        s.setLimit(WaterQualityClass.INFERIOR_V, Indicator.TURBIDITY, IndicatorLimit.upper(1000.0));
        // 水温：不设污染界限，各取物理量程上限 60 ℃（只判上界，基本不会超标）
        for (WaterQualityClass c : WaterQualityClass.values()) {
            s.setLimit(c, Indicator.WATER_TEMPERATURE, IndicatorLimit.upper(60.0));
        }
    }

    /** 创建并装载四种水体类型的默认标准到给定服务中（便捷入口）。 */
    public static void loadInto(StandardConfigService service) {
        for (WaterQualityStandard standard : all()) {
            service.saveStandard(standard);
        }
    }
}
