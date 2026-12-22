package com.watermonitor.judge.standard;

import com.watermonitor.common.exception.StandardNotConfiguredException;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.WaterBodyType;
import com.watermonitor.common.model.WaterQualityClass;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 标准配置服务的内存实现（成员 B2，任务书功能 7）。
 *
 * <p>按水体类型在内存中维护各套 {@link WaterQualityStandard}；负责保存前校验、
 * 保存后通知监听器（由 C 持久化/刷新界面）。持久化本身不在这里做——本类只做内存管理。</p>
 *
 * <p><b>校验规则（saveStandard 时）：</b></p>
 * <ul>
 *     <li>五项指标在 Ⅰ–劣Ⅴ 六个类别下都要配齐界限；</li>
 *     <li>pH 需上下界都有；溶解氧只需下界；其余指标只需上界。</li>
 * </ul>
 *
 * @since 1.0
 */
public class InMemoryStandardConfigService implements StandardConfigService {

    /** 内存存储：水体类型 → 对应标准。 */
    private final Map<WaterBodyType, WaterQualityStandard> standards = new EnumMap<>(WaterBodyType.class);

    /** 标准变化监听器列表（保存后逐个通知）。 */
    private final List<StandardChangeListener> listeners = new ArrayList<>();

    /** 取指定水体类型的标准；未配置抛标准未配置异常。 */
    @Override
    public WaterQualityStandard getStandard(WaterBodyType waterBodyType) {
        return findStandard(waterBodyType)
                .orElseThrow(() -> new StandardNotConfiguredException(waterBodyType));
    }

    /** 取指定水体类型的标准，未配置返回空 Optional。 */
    @Override
    public Optional<WaterQualityStandard> findStandard(WaterBodyType waterBodyType) {
        if (waterBodyType == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(standards.get(waterBodyType));
    }

    /** 保存/替换一套标准：先校验完整性，再存入，最后通知监听器。 */
    @Override
    public void saveStandard(WaterQualityStandard standard) {
        if (standard == null) {
            throw new IllegalArgumentException("标准不能为 null");
        }
        if (standard.getWaterBodyType() == null) {
            throw new IllegalArgumentException("标准必须指定水体类型");
        }
        validate(standard);                                             // 1) 完整性校验
        standards.put(standard.getWaterBodyType(), standard);           // 2) 按水体类型存入（覆盖旧的）
        for (StandardChangeListener listener : listeners) {             // 3) 通知监听器
            listener.onStandardChanged(standard);
        }
    }

    @Override
    public List<WaterQualityStandard> findAll() {
        return new ArrayList<>(standards.values());   // 返回拷贝，避免外部改动内部
    }

    @Override
    public boolean isConfigured(WaterBodyType waterBodyType) {
        return waterBodyType != null && standards.containsKey(waterBodyType);
    }

    @Override
    public void addListener(StandardChangeListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    /**
     * 校验一套标准是否完整：
     * 五项指标在六个类别下都要有界限；pH 上下界、溶解氧下界、其余上界。
     */
    private void validate(WaterQualityStandard standard) {
        for (WaterQualityClass waterQualityClass : WaterQualityClass.values()) {   // 遍历Ⅰ~劣Ⅴ
            for (Indicator indicator : Indicator.values()) {                       // 遍历五项指标
                IndicatorLimit limit = standard.getLimit(waterQualityClass, indicator);
                if (limit == null) {
                    throw new IllegalArgumentException(
                            "标准不完整：类别 " + waterQualityClass.getDisplayName()
                                    + " 缺少指标 " + indicator.getDisplayName());
                }
                // 按指标类型校验界限形态
                switch (indicator) {
                    case PH -> {
                        if (limit.getLowerBound() == null || limit.getUpperBound() == null) {
                            throw new IllegalArgumentException("pH 必须同时配置上下界");
                        }
                    }
                    case DISSOLVED_OXYGEN -> {
                        if (limit.getLowerBound() == null) {
                            throw new IllegalArgumentException("溶解氧必须配置下界");
                        }
                    }
                    default -> {
                        if (limit.getUpperBound() == null) {
                            throw new IllegalArgumentException(
                                    indicator.getDisplayName() + " 必须配置上界");
                        }
                    }
                }
            }
        }
    }
}
